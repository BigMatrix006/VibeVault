package com.vibevault.app.feature.search

import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track

/**
 * Ranks, filters, deduplicates, and generates instant suggestions for
 * 100% YouTube Data API v3 search + Room FTS5 saved Vault tracks.
 */
object SearchRankingEngine {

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
     */
    fun buildSuggestions(
        query: String,
        recentQueries: List<String>,
        catalogTracks: List<Track>,
        limit: Int = 8
    ): List<String> {
        val q = normalize(query)
        val out = LinkedHashSet<String>()

        if (q.isEmpty()) {
            recentQueries.map { it.trim() }.filter { it.isNotEmpty() }.take(limit).forEach(out::add)
            return out.toList()
        }

        recentQueries
            .map { it.trim() }
            .filter { it.isNotEmpty() && normalize(it).contains(q) }
            .forEach { if (out.size < limit) out.add(it) }

        catalogTracks.forEach { track ->
            if (out.size >= limit) return@forEach
            if (normalize(track.title).contains(q)) {
                out.add(track.title.trim())
            }
            if (out.size < limit && normalize(track.artist).contains(q)) {
                out.add(track.artist.trim())
            }
        }

        return out.take(limit)
    }

    /**
     * Sanitizes arbitrary user input into a safe Room FTS5 prefix query.
     * Strips punctuation and SQLite FTS5 boolean operators (AND, OR, NOT, NEAR).
     */
    fun buildSafeFtsQuery(rawQuery: String): String {
        val reservedOps = setOf("and", "or", "not", "near")
        val tokens = rawQuery
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() && it !in reservedOps }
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
                    artworkUrl = existing.artworkUrl ?: track.artworkUrl
                )
            }
        }
        return byId.values.toList()
    }

    private fun normalize(value: String): String =
        value.lowercase()
            .replace(Regex("\\s+"), " ")
            .trim()
}
