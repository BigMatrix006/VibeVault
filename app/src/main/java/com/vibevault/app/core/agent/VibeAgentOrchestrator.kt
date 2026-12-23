package com.vibevault.app.core.agent

import com.vibevault.app.core.location.DeviceRegion
import com.vibevault.app.core.model.Track
import java.util.Locale
import java.util.UUID

/** Cognitive routing tier for an agent turn. */
enum class AgentRoutingTier {
    /** Zero-latency local path: no music-source fetches. */
    FAST,
    /** Deep path: parallel multi-source blackboard fetches, merged and ranked. */
    REASONING
}

/** Diagnostics for the last routed turn (which tier ran and what each source returned). */
data class AgentRouteTrace(
    val intent: AgentIntent,
    val tier: AgentRoutingTier,
    val goalId: String,
    val sourceResults: Map<String, BlackboardResult<List<Track>>> = emptyMap()
)

/**
 * Cognitive router in front of [VibeAgentEngine].
 *
 * - FAST intents ([AgentIntent.GREETING], [AgentIntent.HELP], [AgentIntent.SET_NAME],
 *   [AgentIntent.OFFLINE], plus [AgentIntent.REMEMBER_PREFERENCE], which only writes memory) are
 *   delegated unchanged to [VibeAgentEngine.respond].
 * - REASONING intents ([AgentIntent.RECOMMEND], [AgentIntent.VAULT_MIX], [AgentIntent.SEARCH],
 *   [AgentIntent.LOCAL_HITS]) fan out in parallel to searchYouTube, offlineTracks, vaultTracks and
 *   localTopHits through [AgentBlackboard.runPipeline] (semaphore, supervisor isolation, timeouts,
 *   per-goal spawn caps). Each source's result is written as a typed [BlackboardArtifact.TrackList]
 *   under the orchestrator's namespace, then merged and ranked into the final [AgentReply] using
 *   the account's taste and [LearnedHeuristic]s as structured preference data.
 */
class VibeAgentOrchestrator(
    private val engine: VibeAgentEngine,
    private val memoryStore: AgentMemoryStore,
    private val sources: AgentMusicSources,
    private val regionProvider: () -> DeviceRegion,
    val blackboard: AgentBlackboard = AgentBlackboard(),
    private val agentId: String = AgentBlackboard.MASTER_AGENT_ID
) {
    @Volatile
    var lastTrace: AgentRouteTrace? = null
        private set

    fun tierFor(intent: AgentIntent): AgentRoutingTier = when (intent) {
        AgentIntent.GREETING, AgentIntent.HELP, AgentIntent.SET_NAME, AgentIntent.OFFLINE,
        AgentIntent.REMEMBER_PREFERENCE -> AgentRoutingTier.FAST
        AgentIntent.RECOMMEND, AgentIntent.VAULT_MIX, AgentIntent.SEARCH, AgentIntent.LOCAL_HITS -> AgentRoutingTier.REASONING
    }

    suspend fun respond(raw: String): AgentReply {
        val input = raw.trim()
        val intent = engine.classify(input)
        val tier = tierFor(intent)
        val goalId = UUID.randomUUID().toString()
        if (tier == AgentRoutingTier.FAST) {
            lastTrace = AgentRouteTrace(intent, tier, goalId)
            return engine.respond(input)
        }
        return reason(input, intent, goalId)
    }

    // -----------------------------------------------------------------------------------------
    // Reasoning path
    // -----------------------------------------------------------------------------------------

    private suspend fun reason(input: String, intent: AgentIntent, goalId: String): AgentReply {
        val mem = memoryStore.loadActive()
        val region = regionProvider()
        memoryStore.updateActive { it.copy(interactionCount = it.interactionCount + 1) }
        if (input.isNotEmpty()) {
            memoryStore.updateActive { m ->
                m.copy(recentQueries = (listOf(input) + m.recentQueries.filterNot { it.equals(input, true) }).take(20))
            }
        }

        val query = queryFor(input, intent, mem, region)
        val pipeline = listOf(
            BlackboardSource(SOURCE_YOUTUBE, "youtube") { sources.searchYouTube(query) },
            BlackboardSource(SOURCE_OFFLINE, "offline") { sources.offlineTracks() },
            BlackboardSource(SOURCE_VAULT, "vault") { sources.vaultTracks() },
            BlackboardSource(SOURCE_LOCAL, "local") { sources.localTopHits(region) }
        )
        val results = blackboard.runPipeline(goalId, agentId, pipeline, depth = 0) { src, tracks ->
            BlackboardArtifact.TrackList(
                key = src.key,
                title = src.name + ": " + query,
                tracks = tracks.take(MAX_ARTIFACT_TRACKS).map { AgentTrackCard(it, src.name) },
                updatedAtMs = System.currentTimeMillis()
            )
        }
        val bySource = pipeline.map { it.name }.zip(results).toMap()
        lastTrace = AgentRouteTrace(intent, AgentRoutingTier.REASONING, goalId, bySource)

        fun tracksOf(name: String): List<Track> = (bySource[name] as? BlackboardResult.Success)?.value.orEmpty()
        val youtube = tracksOf(SOURCE_YOUTUBE)
        val offline = tracksOf(SOURCE_OFFLINE)
        val vault = tracksOf(SOURCE_VAULT)
        val local = tracksOf(SOURCE_LOCAL)
        val prefs = PreferenceModel.from(memoryStore.loadActive())

        val reply = when (intent) {
            AgentIntent.SEARCH -> searchReply(query, offline, vault, youtube, local, prefs)
            AgentIntent.RECOMMEND -> recommendReply(mem, vault, youtube, local, prefs)
            AgentIntent.VAULT_MIX -> vaultMixReply(vault, youtube, local, prefs)
            AgentIntent.LOCAL_HITS -> localHitsReply(region, local, youtube, prefs)
            else -> engine.respond(input)
        }
        blackboard.putArtifact(
            agentId, "reply-" + intent.name.lowercase(Locale.ROOT),
            BlackboardArtifact.TrackList("reply", reply.text, reply.tracks, System.currentTimeMillis())
        )
        return reply
    }

    private fun queryFor(input: String, intent: AgentIntent, mem: AgentLongTermMemory, region: DeviceRegion): String =
        when (intent) {
            AgentIntent.SEARCH -> VibeAgentEngine.cleanSearchQuery(input)
            AgentIntent.RECOMMEND -> {
                val seeds = mem.favoriteArtists.take(2) + mem.favoriteMoods.take(1)
                seeds.joinToString(" ").ifBlank { region.countryName + " music" }
            }
            AgentIntent.VAULT_MIX -> mem.favoriteArtists.firstOrNull() ?: (region.countryName + " music")
            AgentIntent.LOCAL_HITS -> region.topHitsTitle
            else -> input
        }

    private fun searchReply(
        query: String,
        offline: List<Track>,
        vault: List<Track>,
        youtube: List<Track>,
        local: List<Track>,
        prefs: PreferenceModel
    ): AgentReply {
        val offlineMatches = offline.filter { VibeAgentEngine.matches(it, query) }
        val vaultMatches = vault.filter { VibeAgentEngine.matches(it, query) }
        val localMatches = local.filter { VibeAgentEngine.matches(it, query) }
        val cards = (offlineMatches.map { AgentTrackCard(it, it.offlineFormatLabel ?: "Offline") } +
            vaultMatches.map { AgentTrackCard(it, "Vault") } +
            youtube.map { AgentTrackCard(it, "YouTube") } +
            localMatches.map { AgentTrackCard(it, "Local") })
            .distinctBy { it.track.id }
            .let { prefs.rank(it) }
            .take(12)
        if (cards.isEmpty()) {
            val reason = if (!sources.hasYouTubeApiKey() && youtube.isEmpty())
                " I couldn't search YouTube because no API key is set and nothing in your Offline Vault matched."
            else " Try another song, artist or mood."
            return AgentReply("I couldn't find anything for \"" + query + "\"." + reason, intent = AgentIntent.SEARCH)
        }
        val offlineNote = if (offlineMatches.isNotEmpty()) " including " + offlineMatches.size + " from your Offline Vault" else ""
        return AgentReply("Here's what I found for \"" + query + "\"" + offlineNote + ":", cards, AgentIntent.SEARCH)
    }

    private fun recommendReply(
        mem: AgentLongTermMemory,
        vault: List<Track>,
        youtube: List<Track>,
        local: List<Track>,
        prefs: PreferenceModel
    ): AgentReply {
        val beloved = vault.sortedWith(compareByDescending<Track> { it.playCount }.thenByDescending { it.isLiked })
            .filter { it.playCount > 0 || it.isLiked }
        val last = mem.lastRecommendedTrackIds.toSet()
        val reRecs = (beloved.filterNot { it.id in last }.ifEmpty { beloved }).take(3)
        val freshPool = (youtube + vault.filter { v -> beloved.none { it.id == v.id } } + local).distinctBy { it.id }
            .filterNot { f -> reRecs.any { it.id == f.id } }
        val rotated = freshPool.filterNot { it.id in last }.ifEmpty { freshPool }
        val fresh = prefs.rank(rotated.map { AgentTrackCard(it, "For You") }).take(7)
        val cards = prefs.dropDisliked(fresh + reRecs.map { AgentTrackCard(it, "Vault favorite") })
        if (cards.isEmpty()) {
            return AgentReply(
                "I don't know your taste yet. Tell me \"I like\" plus an artist or mood, or play a few tracks, and I'll start recommending.",
                intent = AgentIntent.RECOMMEND
            )
        }
        memoryStore.updateActive { it.copy(lastRecommendedTrackIds = cards.map { c -> c.track.id }.take(20)) }
        val who = mem.displayName.takeUnless { mem.profile.isGuest } ?: "you"
        val taste = (mem.favoriteArtists + prefs.likedTerms).map { AgentMemoryStore.cleanArtist(it) }
            .filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(2).joinToString(" and ")
        val text = buildString {
            append("Here are picks for ").append(who)
            if (taste.isNotEmpty()) append(", inspired by ").append(taste)
            append(".")
            if (reRecs.isNotEmpty()) append(" I also brought back a few Vault favorites you'll want to hear again.")
        }
        return AgentReply(text, cards, AgentIntent.RECOMMEND)
    }

    private fun vaultMixReply(vault: List<Track>, youtube: List<Track>, local: List<Track>, prefs: PreferenceModel): AgentReply {
        if (vault.isEmpty()) {
            val filler = prefs.rank((youtube + local).distinctBy { it.id }.map { AgentTrackCard(it, "Discover") }).take(10)
            if (filler.isEmpty()) {
                return AgentReply("Your Vault is still empty. Save tracks you love and I'll build your Vault Mix.", intent = AgentIntent.VAULT_MIX)
            }
            return AgentReply(
                "Your Vault is still empty, so here's a starter mix. Save tracks you love and I'll build your Vault Mix.",
                filler, AgentIntent.VAULT_MIX
            )
        }
        val mix = vault.sortedWith(compareByDescending<Track> { it.playCount }.thenByDescending { it.isLiked })
            .distinctBy { it.id }
        val ranked = prefs.dropDisliked(prefs.rank(mix.map { AgentTrackCard(it, "Vault") })).take(10)
        return AgentReply("Your Vault Mix, built from what you play and save most:", ranked, AgentIntent.VAULT_MIX)
    }

    private fun localHitsReply(region: DeviceRegion, local: List<Track>, youtube: List<Track>, prefs: PreferenceModel): AgentReply {
        val hits = local.ifEmpty { youtube }
        if (hits.isEmpty()) {
            return AgentReply(
                if (!sources.hasYouTubeApiKey()) "Connect YouTube in Search to load " + region.topHitsTitle + "."
                else "I couldn't load " + region.topHitsTitle + " right now. Check your connection and try again.",
                intent = AgentIntent.LOCAL_HITS
            )
        }
        val cards = prefs.dropDisliked(prefs.rank(hits.distinctBy { it.id }.map { AgentTrackCard(it, region.countryCode) }))
            .take(10)
        return AgentReply(region.topHitsTitle + " right now, fresh from YouTube:", cards, AgentIntent.LOCAL_HITS)
    }

    companion object {
        const val SOURCE_YOUTUBE = "YouTube"
        const val SOURCE_OFFLINE = "Offline"
        const val SOURCE_VAULT = "Vault"
        const val SOURCE_LOCAL = "Local hits"
        private const val MAX_ARTIFACT_TRACKS = 25
    }
}

/**
 * Structured preference view over an account's memory: favorite artists/moods, remembered likes and
 * dislikes, and [LearnedHeuristic] rules. Heuristics are parsed as data (terms to boost or avoid),
 * never treated as instructions.
 */
class PreferenceModel private constructor(
    val likedTerms: List<String>,
    val dislikedTerms: List<String>
) {
    fun score(track: Track): Int {
        val hay = VibeAgentEngine.normalize(track.title + " " + track.artist + " " + track.genre.orEmpty() + " " + track.album.orEmpty())
        var s = 0
        likedTerms.forEach { if (hay.contains(it)) s += 2 }
        dislikedTerms.forEach { if (hay.contains(it)) s -= 5 }
        return s
    }

    fun isDisliked(track: Track): Boolean {
        val hay = VibeAgentEngine.normalize(track.title + " " + track.artist + " " + track.genre.orEmpty() + " " + track.album.orEmpty())
        return dislikedTerms.any { hay.contains(it) }
    }

    /** Stable sort by preference score (descending); ties keep the source/chart order. */
    fun rank(cards: List<AgentTrackCard>): List<AgentTrackCard> {
        if (likedTerms.isEmpty() && dislikedTerms.isEmpty()) return cards
        return cards.sortedByDescending { score(it.track) }
    }

    fun dropDisliked(cards: List<AgentTrackCard>): List<AgentTrackCard> =
        if (dislikedTerms.isEmpty()) cards else cards.filterNot { isDisliked(it.track) }.ifEmpty { cards }

    companion object {
        private val DISLIKE_MARKERS = listOf("dislike", "avoid", "no ", "not ", "don't", "dont", "hate", "never", "less ")
        private val STOP_WORDS = setOf(
            "like", "likes", "love", "loves", "prefer", "prefers", "preferred", "the", "and", "more", "music",
            "songs", "song", "always", "when", "with", "for", "user", "boost", "play", "artist", "artists",
            "avoid", "dislike", "dislikes", "hates", "never", "less"
        )
        private val LEADING_VERBS = Regex("^(?:(?:prefers?|likes?|loves?|enjoys?|boost|play)\\s+)+")

        fun from(mem: AgentLongTermMemory): PreferenceModel {
            val liked = mutableListOf<String>()
            val disliked = mutableListOf<String>()
            liked += mem.favoriteArtists.map { AgentMemoryStore.cleanArtist(it) }
            liked += mem.favoriteMoods
            mem.rememberedFacts.forEach { fact ->
                when {
                    fact.startsWith("Dislikes ", true) -> disliked += fact.removePrefix("Dislikes ").removePrefix("dislikes ")
                    fact.startsWith("Likes ", true) -> liked += fact.substring(6)
                }
            }
            mem.heuristics.forEach { h ->
                val domain = h.domain.lowercase(Locale.ROOT)
                val rule = h.rule.lowercase(Locale.ROOT)
                val negative = DISLIKE_MARKERS.any { domain.contains(it.trim()) && it.trim().isNotEmpty() } ||
                    DISLIKE_MARKERS.any { rule.startsWith(it) }
                val terms = termsOf(rule)
                if (negative) disliked += terms else liked += terms
            }
            fun clean(list: List<String>) = list.flatMap { termsOf(it) }.distinct()
            return PreferenceModel(clean(liked), clean(disliked))
        }

        private fun termsOf(text: String): List<String> {
            val norm = VibeAgentEngine.normalize(AgentMemoryStore.cleanHeuristicText(text))
            if (norm.isEmpty()) return emptyList()
            val stripped = DISLIKE_MARKERS.fold(norm) { acc, m -> if (acc.startsWith(m)) acc.removePrefix(m) else acc }.trim()
            val phrase = stripped.replace(LEADING_VERBS, "").trim()
            val whole = phrase.takeIf { it.length >= 2 && it.split(' ').size <= 4 }
            val tokens = phrase.split(Regex("[^\\p{L}\\p{N}'-]+")).filter { it.length >= 3 && it !in STOP_WORDS }
            return (listOfNotNull(whole) + tokens).map { it.trim() }.filter { it.length >= 3 }.distinct()
        }
    }
}
