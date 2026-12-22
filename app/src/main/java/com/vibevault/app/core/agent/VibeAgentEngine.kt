package com.vibevault.app.core.agent

import com.vibevault.app.core.location.DeviceRegion
import com.vibevault.app.core.model.Track
import com.vibevault.app.feature.discovery.SimilarVibesEngine
import com.vibevault.app.feature.discovery.VaultStatsCalculator
import java.util.Locale

enum class AgentIntent {
    GREETING,
    HELP,
    LOCAL_HITS,
    RECOMMEND,
    VAULT_MIX,
    OFFLINE,
    REMEMBER_PREFERENCE,
    SET_NAME,
    SEARCH
}

data class AgentReply(
    val text: String,
    val tracks: List<AgentTrackCard> = emptyList(),
    val intent: AgentIntent = AgentIntent.SEARCH
)

data class AgentTrackCard(
    val track: Track,
    val badge: String? = null
)

/** Data sources the agent searches; wired to live repositories in the app and fakes in tests. */
interface AgentMusicSources {
    suspend fun searchYouTube(query: String): List<Track>
    suspend fun offlineTracks(): List<Track>
    suspend fun vaultTracks(): List<Track>
    suspend fun localTopHits(region: DeviceRegion): List<Track>
    fun hasYouTubeApiKey(): Boolean = true
}

/**
 * VibeVault Agent conversation engine: warm account-aware greetings, local hits, account-aware
 * recommendations & re-recommendations, preference memory, and combined YouTube + Offline search.
 */
class VibeAgentEngine(
    private val memoryStore: AgentMemoryStore,
    private val sources: AgentMusicSources,
    private val regionProvider: () -> DeviceRegion,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    fun region(): DeviceRegion = regionProvider()

    /** Warm greeting for the active account; a first-visit onboarding greeting when memory is fresh. */
    fun greeting(): String {
        val mem = memoryStore.loadActive()
        val region = regionProvider()
        val place = region.cityName ?: region.countryName
        val name = mem.displayName.takeUnless { mem.profile.isGuest || it.equals("Guest", true) }
        val firstVisit = mem.interactionCount == 0 && mem.messages.isEmpty() &&
            mem.favoriteArtists.isEmpty() && mem.rememberedFacts.isEmpty()
        return when {
            firstVisit && name == null ->
                "Hi there! I'm your VibeVault Agent. Tell me your name or connect your account, and I'll learn your taste and remember it even after the app closes. Want " + place + "'s top hits to start?"
            firstVisit ->
                "Welcome to VibeVault, " + name + "! I'm your VibeVault Agent. I'll remember your taste, and " + place + "'s top hits are ready whenever you are."
            name == null ->
                "Hey there, welcome back! Ready for " + place + "'s top hits or a custom vibe?"
            else -> {
                val taste = mem.favoriteArtists.firstOrNull()?.let { " I remember you love " + it + "." } ?: ""
                "Hey " + name + "! Ready for " + place + "'s top hits or a custom vibe?" + taste
            }
        }
    }

    fun classify(raw: String): AgentIntent {
        val q = normalize(raw)
        if (q.isEmpty()) return AgentIntent.HELP
        return when {
            NAME_REGEX.containsMatchIn(raw.trim()) -> AgentIntent.SET_NAME
            PREF_PATTERNS.any { it.containsMatchIn(q) } || q.startsWith("remember ") -> AgentIntent.REMEMBER_PREFERENCE
            q in GREETINGS -> AgentIntent.GREETING
            q in HELP_WORDS -> AgentIntent.HELP
            LOCAL_WORDS.any { q.contains(it) } -> AgentIntent.LOCAL_HITS
            OFFLINE_WORDS.any { q.contains(it) } -> AgentIntent.OFFLINE
            VAULT_WORDS.any { q.contains(it) } -> AgentIntent.VAULT_MIX
            RECOMMEND_WORDS.any { q.contains(it) } -> AgentIntent.RECOMMEND
            else -> AgentIntent.SEARCH
        }
    }

    suspend fun respond(raw: String): AgentReply {
        val input = raw.trim()
        val intent = classify(input)
        memoryStore.updateActive { it.copy(interactionCount = it.interactionCount + 1) }
        if (input.isNotEmpty() && intent != AgentIntent.SET_NAME) {
            memoryStore.updateActive { mem ->
                mem.copy(recentQueries = (listOf(input) + mem.recentQueries.filterNot { it.equals(input, true) }).take(20))
            }
        }
        return when (intent) {
            AgentIntent.GREETING -> AgentReply(greeting(), intent = intent)
            AgentIntent.HELP -> AgentReply(
                "Ask me for any song, artist or mood, say \"top hits\" for what's famous near you, \"recommend\" for picks based on your taste, or \"remember ...\" to save a preference.",
                intent = intent
            )
            AgentIntent.SET_NAME -> setName(input)
            AgentIntent.REMEMBER_PREFERENCE -> rememberPreference(input)
            AgentIntent.LOCAL_HITS -> localHits()
            AgentIntent.RECOMMEND -> recommend()
            AgentIntent.VAULT_MIX -> vaultMix()
            AgentIntent.OFFLINE -> offline(input)
            AgentIntent.SEARCH -> search(input)
        }
    }

    private fun setName(input: String): AgentReply {
        val match = NAME_REGEX.find(input)
        val name = match?.groupValues?.get(1)?.trim()?.trim('.', '!', ',')?.take(40).orEmpty()
        if (name.isEmpty()) return AgentReply("I'd love to know your name. Try \"my name is ...\".", intent = AgentIntent.SET_NAME)
        val current = memoryStore.loadActive()
        val memory = if (current.profile.isGuest) {
            memoryStore.connectAccount(name, "")
        } else {
            memoryStore.updateActive { it.copy(profile = it.profile.copy(displayName = name)) }
        }
        return AgentReply(
            "Lovely to meet you, " + memory.displayName + "! I'll remember your name and your taste from now on.",
            intent = AgentIntent.SET_NAME
        )
    }

    private fun rememberPreference(input: String): AgentReply {
        val q = normalize(input)
        var subject = input.trim()
        for (prefix in PREF_PREFIXES) {
            val idx = q.indexOf(prefix)
            if (idx >= 0) {
                subject = input.trim().substring((idx + prefix.length).coerceAtMost(input.trim().length)).trim()
                break
            }
        }
        subject = subject.trimEnd('.', '!', '?').removePrefix("that ").trim()
        if (subject.isEmpty()) {
            return AgentReply("Sure! What should I remember? For example \"I like Dua Lipa\" or \"I like chill late night\".", intent = AgentIntent.REMEMBER_PREFERENCE)
        }
        val dislike = q.contains("don't like") || q.contains("dont like") || q.contains("do not like") || q.contains("hate ")
        val parts = subject.split(Regex("\\s*(?:,|\\band\\b|&)\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
        if (dislike) {
            memoryStore.updateActive { it.copy(rememberedFacts = (it.rememberedFacts + ("Dislikes " + subject)).distinct().take(30)) }
            return AgentReply("Got it, I'll steer away from " + subject + ".", intent = AgentIntent.REMEMBER_PREFERENCE)
        }
        val moods = parts.filter { p -> MOODS.any { normalize(p).contains(it) } }
        val artists = parts.filterNot { it in moods }
        if (artists.isNotEmpty()) memoryStore.recordArtists(artists, weight = 3)
        if (moods.isNotEmpty()) memoryStore.recordMoods(moods)
        memoryStore.updateActive { it.copy(rememberedFacts = (it.rememberedFacts + ("Likes " + subject)).distinct().take(30)) }
        val mem = memoryStore.loadActive()
        val who = mem.displayName.takeUnless { mem.profile.isGuest }?.let { ", " + it } ?: ""
        return AgentReply(
            "Saved" + who + "! I'll remember that you like " + subject + ", even after the app closes, and use it for your recommendations.",
            intent = AgentIntent.REMEMBER_PREFERENCE
        )
    }

    suspend fun localHits(): AgentReply {
        val region = regionProvider()
        val hits = runCatching { sources.localTopHits(region) }.getOrDefault(emptyList())
        if (hits.isEmpty()) {
            return AgentReply(
                if (!sources.hasYouTubeApiKey()) "Connect YouTube in Search to load " + region.topHitsTitle + "."
                else "I couldn't load " + region.topHitsTitle + " right now. Check your connection and try again.",
                intent = AgentIntent.LOCAL_HITS
            )
        }
        return AgentReply(
            region.topHitsTitle + " right now, fresh from YouTube:",
            hits.take(10).map { AgentTrackCard(it, region.countryCode) },
            AgentIntent.LOCAL_HITS
        )
    }

    suspend fun recommend(): AgentReply {
        val mem = memoryStore.loadActive()
        val vault = runCatching { sources.vaultTracks() }.getOrDefault(emptyList())
        val stats = VaultStatsCalculator.compute(vault)
        val tasteArtists = (mem.favoriteArtists + stats.topArtists.map { it.artist })
            .map { AgentMemoryStore.cleanArtist(it) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

        val fresh = mutableListOf<Track>()
        val seeds = tasteArtists.take(2) + mem.favoriteMoods.take(1)
        for (seed in seeds) {
            val found = runCatching { sources.searchYouTube(seed) }.getOrDefault(emptyList())
            val anchor = vault.firstOrNull { AgentMemoryStore.cleanArtist(it.artist).equals(seed, true) }
            val ranked = if (anchor != null) {
                SimilarVibesEngine.buildSimilarTracks(anchor, found, excludedTrackIds = emptySet(), limit = 8)
                    .ifEmpty { found }
            } else found
            fresh += ranked
        }
        if (fresh.size < 4) {
            fresh += runCatching { sources.localTopHits(regionProvider()) }.getOrDefault(emptyList())
        }

        // Re-recommend beloved Vault favorites (most played / liked), rotated away from the last batch.
        val beloved = vault.sortedWith(compareByDescending<Track> { it.playCount }.thenByDescending { it.isLiked })
            .filter { it.playCount > 0 || it.isLiked }
        val last = mem.lastRecommendedTrackIds.toSet()
        val reRecs = (beloved.filterNot { it.id in last }.ifEmpty { beloved }).take(3)

        val freshUnique = fresh.distinctBy { it.id }
            .filterNot { f -> reRecs.any { it.id == f.id } }
            .let { list -> (list.filterNot { it.id in last }.ifEmpty { list }) }
            .take(7)

        val cards = (freshUnique.map { AgentTrackCard(it, "For You") } + reRecs.map { AgentTrackCard(it, "Vault favorite") })
        if (cards.isEmpty()) {
            return AgentReply(
                "I don't know your taste yet. Tell me \"I like\" plus an artist or mood, or play a few tracks, and I'll start recommending.",
                intent = AgentIntent.RECOMMEND
            )
        }
        memoryStore.updateActive { it.copy(lastRecommendedTrackIds = cards.map { c -> c.track.id }.take(20)) }
        val who = mem.displayName.takeUnless { mem.profile.isGuest } ?: "you"
        val tasteText = tasteArtists.take(2).joinToString(" and ")
        val text = buildString {
            append("Here are picks for ").append(who)
            if (tasteText.isNotEmpty()) append(", inspired by ").append(tasteText)
            append(".")
            if (reRecs.isNotEmpty()) append(" I also brought back a few Vault favorites you'll want to hear again.")
        }
        return AgentReply(text, cards, AgentIntent.RECOMMEND)
    }

    private suspend fun vaultMix(): AgentReply {
        val vault = runCatching { sources.vaultTracks() }.getOrDefault(emptyList())
        if (vault.isEmpty()) {
            return AgentReply("Your Vault is still empty. Save tracks you love and I'll build your Vault Mix.", intent = AgentIntent.VAULT_MIX)
        }
        val mix = vault.sortedWith(compareByDescending<Track> { it.playCount }.thenByDescending { it.isLiked })
            .distinctBy { it.id }.take(10)
        return AgentReply("Your Vault Mix, built from what you play and save most:", mix.map { AgentTrackCard(it, "Vault") }, AgentIntent.VAULT_MIX)
    }

    private suspend fun offline(input: String): AgentReply {
        val offline = runCatching { sources.offlineTracks() }.getOrDefault(emptyList())
        val q = normalize(input)
        val term = OFFLINE_WORDS.fold(q) { acc, w -> acc.replace(w, " ") }.replace(Regex("\\b(play|my|the|files?|music|show)\\b"), " ").trim()
        val filtered = if (term.length >= 2) offline.filter { matches(it, term) } else offline
        val list = filtered.ifEmpty { offline }
        if (list.isEmpty()) {
            return AgentReply("Your Offline Vault is empty. Import your own MP3 or MP4 files from Your Vault > Offline.", intent = AgentIntent.OFFLINE)
        }
        return AgentReply(
            "From your Offline Vault (" + list.size + " file" + (if (list.size == 1) "" else "s") + "), playable without internet:",
            list.take(10).map { AgentTrackCard(it, it.offlineFormatLabel ?: "Offline") },
            AgentIntent.OFFLINE
        )
    }

    private suspend fun search(input: String): AgentReply {
        val query = cleanSearchQuery(input)
        val offline = runCatching { sources.offlineTracks() }.getOrDefault(emptyList())
        val offlineMatches = offline.filter { matches(it, query) }
        val vault = runCatching { sources.vaultTracks() }.getOrDefault(emptyList())
        val vaultMatches = vault.filter { matches(it, query) && offlineMatches.none { o -> o.id == it.id } }
        val online = runCatching { sources.searchYouTube(query) }.getOrDefault(emptyList())

        val cards = (offlineMatches.map { AgentTrackCard(it, it.offlineFormatLabel ?: "Offline") } +
            vaultMatches.map { AgentTrackCard(it, "Vault") } +
            online.map { AgentTrackCard(it, "YouTube") })
            .distinctBy { it.track.id }
            .take(12)

        if (cards.isEmpty()) {
            val reason = if (!sources.hasYouTubeApiKey() && online.isEmpty())
                " I couldn't search YouTube because no API key is set and nothing in your Offline Vault matched."
            else " Try another song, artist or mood."
            return AgentReply("I couldn't find anything for \"" + query + "\"." + reason, intent = AgentIntent.SEARCH)
        }
        val offlineNote = if (offlineMatches.isNotEmpty()) " including " + offlineMatches.size + " from your Offline Vault" else ""
        return AgentReply("Here's what I found for \"" + query + "\"" + offlineNote + ":", cards, AgentIntent.SEARCH)
    }

    companion object {
        private val NAME_REGEX = Regex("(?i)\\b(?:my name is|call me|i am called)\\s+([\\p{L}][\\p{L}\\p{M}' .-]{0,40})")
        private val PREF_PREFIXES = listOf(
            "i really like ", "i like ", "i love ", "i enjoy ", "my favorite artist is ", "my favourite artist is ",
            "my favorite is ", "my favourite is ", "i'm into ", "im into ", "remember that i like ", "remember that ",
            "remember ", "i don't like ", "i dont like ", "i do not like ", "i hate "
        )
        private val PREF_PATTERNS = PREF_PREFIXES.map { Regex("(^|\\s)" + Regex.escape(it.trim()) + "\\s") }
        private val GREETINGS = setOf("hi", "hello", "hey", "yo", "hey agent", "hi agent", "hello agent")
        private val HELP_WORDS = setOf("help", "what can you do", "?")
        private val LOCAL_WORDS = listOf("top hits", "famous here", "local", "trending", "top charts", "hits here", "popular here", "top local")
        private val OFFLINE_WORDS = listOf("offline", "downloaded", "downloads", "my mp3", "my mp4")
        private val VAULT_WORDS = listOf("vault mix", "my vault", "vault")
        private val RECOMMEND_WORDS = listOf("recommend", "for me", "my vibe", "similar", "surprise me", "for you", "suggest")
        private val MOODS = listOf(
            "chill", "late night", "party", "workout", "gym", "focus", "study", "sad", "happy", "romantic", "love songs",
            "relax", "sleep", "drive", "driving", "lofi", "lo-fi", "acoustic", "energy", "hype", "calm", "mood"
        )
        private val LEADING_COMMANDS = Regex("(?i)^(please\\s+)?(play|find|search( for)?|look for|put on|show me|i want to hear|listen to)\\s+")

        fun normalize(value: String): String = value.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()

        fun cleanSearchQuery(input: String): String =
            input.trim().replace(LEADING_COMMANDS, "").trim().trimEnd('?', '!', '.').ifEmpty { input.trim() }

        fun matches(track: Track, query: String): Boolean {
            val q = normalize(query)
            if (q.isEmpty()) return false
            val hay = normalize(track.title + " " + track.artist + " " + track.album.orEmpty() + " " + track.genre.orEmpty())
            if (hay.contains(q)) return true
            val tokens = q.split(' ').filter { it.length >= 3 }
            return tokens.isNotEmpty() && tokens.all { hay.contains(it) }
        }
    }
}
