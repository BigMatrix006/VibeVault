package com.vibevault.app.feature.discovery

import com.vibevault.app.core.model.SmartMix
import com.vibevault.app.core.model.Track
import java.text.Normalizer
import kotlin.math.abs

/**
 * Builds instant "Similar Vibes" recommendations from YouTube candidates while
 * excluding already-vaulted tracks and preserving artist diversity.
 */
object SimilarVibesEngine {

    private val COMBINING_MARKS = Regex("\\p{M}+")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}\\s]")
    private val WHITESPACE = Regex("\\s+")
    private val STOP_WORDS = setOf(
        "official", "video", "audio", "music", "lyric", "lyrics", "hd", "4k",
        "feat", "ft", "the", "and", "for", "with", "from", "you", "your"
    )

    /**
     * Ranks candidate tracks similar to [seedTrack], excluding [excludedTrackIds] (e.g. already-saved
     * Vault track IDs) and the seed track itself, then spaces artists for smooth listening.
     */
    fun buildSimilarTracks(
        seedTrack: Track,
        candidates: List<Track>,
        excludedTrackIds: Set<String> = emptySet(),
        limit: Int = 15
    ): List<Track> {
        if (limit <= 0 || candidates.isEmpty()) return emptyList()

        val blockedIds = HashSet<String>(excludedTrackIds.size + 1).apply {
            addAll(excludedTrackIds)
            add(seedTrack.id)
        }
        val seedArtist = normalize(seedTrack.artist)
        val seedGenre = normalize(seedTrack.genre.orEmpty())
        val seedTokens = extractTokens(seedTrack.title)

        val uniqueCandidates = LinkedHashMap<String, Track>(candidates.size)
        for (candidate in candidates) {
            if (candidate.id in blockedIds) continue
            if (candidate.externalId == seedTrack.externalId) continue
            uniqueCandidates.putIfAbsent(candidate.id, candidate)
        }
        if (uniqueCandidates.isEmpty()) return emptyList()

        val scored = uniqueCandidates.values.map { candidate ->
            candidate to scoreSimilarity(
                seed = seedTrack,
                seedArtist = seedArtist,
                seedGenre = seedGenre,
                seedTokens = seedTokens,
                candidate = candidate
            )
        }.sortedWith(
            compareByDescending<Pair<Track, Int>> { it.second }
                .thenByDescending { it.first.playCount }
                .thenBy { it.first.title.lowercase() }
        ).map { it.first }

        return SmartMixGenerator.diversifyArtists(scored).take(limit)
    }

    /**
     * Wraps [buildSimilarTracks] into a ready-to-render [SmartMix] card when matches exist.
     */
    fun buildSimilarVibesMix(
        seedTrack: Track,
        candidates: List<Track>,
        excludedTrackIds: Set<String> = emptySet(),
        limit: Int = 15
    ): SmartMix? {
        val tracks = buildSimilarTracks(
            seedTrack = seedTrack,
            candidates = candidates,
            excludedTrackIds = excludedTrackIds,
            limit = limit
        )
        if (tracks.isEmpty()) return null
        return SmartMix(
            id = "mix:similar_${seedTrack.externalId}",
            title = "Similar to ${seedTrack.title}",
            subtitle = "Fresh YouTube vibes inspired by ${seedTrack.artist}",
            tracks = tracks
        )
    }

    private fun scoreSimilarity(
        seed: Track,
        seedArtist: String,
        seedGenre: String,
        seedTokens: Set<String>,
        candidate: Track
    ): Int {
        var score = 0
        val candArtist = normalize(candidate.artist)
        val candGenre = normalize(candidate.genre.orEmpty())
        val candTokens = extractTokens(candidate.title)

        // Same artist or collaborator overlap
        if (seedArtist.isNotEmpty() && candArtist == seedArtist) {
            score += 45
        } else if (seedArtist.isNotEmpty() && (candArtist.contains(seedArtist) || seedArtist.contains(candArtist))) {
            score += 30
        }

        // Shared genre affinity
        if (seedGenre.isNotEmpty() && candGenre.isNotEmpty()) {
            if (candGenre == seedGenre) score += 40
            else if (candGenre.contains(seedGenre) || seedGenre.contains(candGenre)) score += 22
        }

        // Shared meaningful title/vibe tokens
        if (seedTokens.isNotEmpty() && candTokens.isNotEmpty()) {
            val overlap = seedTokens.count { it in candTokens }
            score += (overlap * 15).coerceAtMost(45)
        }

        // Duration proximity (songs of similar length feel cohesive)
        if (seed.durationMs > 0L && candidate.durationMs > 0L) {
            val diffMs = abs(seed.durationMs - candidate.durationMs)
            when {
                diffMs <= 45_000L -> score += 12
                diffMs <= 120_000L -> score += 6
                diffMs > 600_000L -> score -= 12
            }
        }

        if (candidate.hasVideo) score += 8
        return score
    }

    private fun extractTokens(title: String): Set<String> =
        normalize(title)
            .replace(NON_ALNUM, " ")
            .split(WHITESPACE)
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()

    private fun normalize(value: String): String =
        COMBINING_MARKS.replace(Normalizer.normalize(value, Normalizer.Form.NFD), "")
            .lowercase()
            .replace(WHITESPACE, " ")
            .trim()
}
