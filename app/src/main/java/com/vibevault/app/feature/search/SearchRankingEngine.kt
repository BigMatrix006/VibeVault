package com.vibevault.app.feature.search

import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track
import java.text.Normalizer

/**
 * Ranks, filters, deduplicates, and generates instant suggestions for
 * 100% YouTube Data API v3 search + Room FTS saved Vault tracks.
 */
object SearchRankingEngine {

    private val COMBINING_MARKS_REGEX = Regex("\\p{M}+")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
    private val RESERVED_FTS_OPS = setOf("and", "or", "not", "near")

    private val NON_MUSIC_NOISE_MARKERS = listOf(
        "reaction",
        "interview",
        "behind the scenes",
        "podcast",
        "1 hour",
        "10 hours",
        "10 hour"
    )

    private val LONG_MIX_QUERY_HINTS = listOf("mix", "live", "set", "hour", "dj", "concert", "playlist")

    fun rankAndFilter(
        query: String,
        filter: SearchFilter,
        youtubeResults: List<Track>,
        savedTracks: List<Track> = emptyList()
    ): List<Track> {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isEmpty()) return emptyList()

        val candidates = when (filter) {
            SearchFilter.ALL -> youtubeResults + savedTracks
            SearchFilter.SONGS -> youtubeResults + savedTracks
            SearchFilter.VIDEOS -> (youtubeResults + savedTracks).filter { it.hasVideo }
            SearchFilter.ARTISTS -> youtubeResults + savedTracks
        }

        val deduped = deduplicate(candidates)

        return deduped.map { track ->
            track to scoreTrack(track, normalizedQuery, filter)
        }.sortedWith(
            compareByDescending<Pair<Track, Int>> { it.second }
                .thenByDescending { it.first.playCount }
                .thenBy { it.first.title.lowercase() }
        ).map { it.first }
    }

    /**
     * Generates instant typeahead suggestions from recent queries and saved/trending Vault tracks.
     * Ranks prefix matches ahead of mid-string matches and deduplicates case-insensitively.
     */
    fun buildSuggestions(
        query: String,
        recentQueries: List<String>,
        catalogTracks: List<Track>,
        limit: Int = 8
    ): List<String> {
        if (limit <= 0) return emptyList()
        val q = normalize(query)
        val out = ArrayList<String>(limit)
        val seenNormalized = HashSet<String>(limit * 2)

        fun tryAdd(raw: String) {
            if (out.size >= limit) return
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return
            val key = normalize(trimmed)
            if (key.isNotEmpty() && seenNormalized.add(key)) {
                out += trimmed
            }
        }

        if (q.isEmpty()) {
            recentQueries.map { it.trim() }.filter { it.isNotEmpty() }.take(limit).forEach(::tryAdd)
            return out
        }

        val matchingRecents = recentQueries
            .map { it.trim() }
            .filter { it.isNotEmpty() && normalize(it).contains(q) }
        matchingRecents.filter { normalize(it).startsWith(q) }.forEach(::tryAdd)
        matchingRecents.forEach(::tryAdd)

        val prefixCatalog = ArrayList<String>()
        val containsCatalog = ArrayList<String>()
        catalogTracks.forEach { track ->
            val normTitle = normalize(track.title)
            if (normTitle.startsWith(q)) prefixCatalog += track.title
            else if (normTitle.contains(q)) containsCatalog += track.title

            val normArtist = normalize(track.artist)
            if (normArtist.startsWith(q)) prefixCatalog += track.artist
            else if (normArtist.contains(q)) containsCatalog += track.artist
        }
        prefixCatalog.forEach(::tryAdd)
        containsCatalog.forEach(::tryAdd)

        return out
    }

    /**
     * Sanitizes arbitrary user input into a safe Room FTS prefix query.
     * Folds diacritics, strips punctuation, and removes SQLite FTS boolean operators (AND, OR, NOT, NEAR).
     */
    fun buildSafeFtsQuery(rawQuery: String): String {
        val tokens = rawQuery
            .lowercase()
            .replace(NON_ALNUM_REGEX, " ")
            .trim()
            .split(WHITESPACE_REGEX)
            .filter { it.isNotEmpty() && it !in RESERVED_FTS_OPS }
            .take(6)

        if (tokens.isEmpty()) return ""
        return tokens.joinToString(" ") { "$it*" }
    }

    private fun scoreTrack(track: Track, query: String, filter: SearchFilter): Int {
        val title = normalize(track.title)
        val artist = normalize(track.artist)
        val genre = normalize(track.genre.orEmpty())
        val tokens = query.split(" ").filter { it.isNotEmpty() }

        var score = 0
        if (title == query) score += 120
        else if (title.startsWith(query)) score += 85
        else if (title.contains(query)) score += 55

        if (artist == query) score += if (filter == SearchFilter.ARTISTS) 160 else 90
        else if (artist.startsWith(query)) score += if (filter == SearchFilter.ARTISTS) 120 else 60
        else if (artist.contains(query)) score += if (filter == SearchFilter.ARTISTS) 80 else 35

        if (tokens.size > 1) {
            val matchedTokens = tokens.count { tok -> title.contains(tok) || artist.contains(tok) }
            score += matchedTokens * 18
        }

        if (filter == SearchFilter.VIDEOS && (title.contains("official video") || title.contains("music video"))) {
            score += 25
        }
        if (filter == SearchFilter.SONGS && (title.contains("official audio") || title.contains("lyrics"))) {
            score += 20
        }
        if (artist.endsWith("vevo") || artist.endsWith("- topic")) {
            score += 10
        }

        // Gently down-rank non-music noise unless the user explicitly searched for it.
        if (filter == SearchFilter.SONGS || filter == SearchFilter.ALL) {
            val hasUnrequestedNoise = NON_MUSIC_NOISE_MARKERS.any { marker ->
                title.contains(marker) && !query.contains(marker)
            }
            if (hasUnrequestedNoise) score -= 22
        }

        // Duration sanity for Songs: reward standard song lengths and gently penalize clips/hour-long compilations.
        if (filter == SearchFilter.SONGS && track.durationMs > 0L) {
            val wantsLongForm = LONG_MIX_QUERY_HINTS.any { query.contains(it) }
            when {
                track.durationMs in 60_000L..480_000L -> score += 8
                track.durationMs < 30_000L -> score -= 14
                !wantsLongForm && track.durationMs > 1_200_000L -> score -= 16
            }
        }

        if (genre.isNotEmpty() && genre.contains(query)) score += 15
        if (track.isLiked) score += 12
        score += track.playCount.coerceAtMost(20)
        if (filter == SearchFilter.VIDEOS && track.hasVideo) score += 20

        return score
    }

    private fun deduplicate(tracks: List<Track>): List<Track> {
        val byId = LinkedHashMap<String, Track>(tracks.size)
        for (track in tracks) {
            val existing = byId[track.id]
            if (existing == null) {
                byId[track.id] = track
            } else {
                byId[track.id] = existing.copy(
                    isLiked = existing.isLiked || track.isLiked,
                    playCount = maxOf(existing.playCount, track.playCount),
                    durationMs = if (existing.durationMs > 0L) existing.durationMs else track.durationMs,
                    artworkUrl = existing.artworkUrl ?: track.artworkUrl,
                    genre = existing.genre ?: track.genre
                )
            }
        }
        return byId.values.toList()
    }

    private fun normalize(value: String): String =
        foldDiacritics(value)
            .lowercase()
            .replace(WHITESPACE_REGEX, " ")
            .trim()

    private fun foldDiacritics(value: String): String =
        COMBINING_MARKS_REGEX.replace(Normalizer.normalize(value, Normalizer.Form.NFD), "")
}
