package com.vibevault.app.feature.search

import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track

/**
 * Lightweight in-memory LRU + TTL cache for online search results.
 * Protects YouTube Data API v3 daily quota during fast typing, back-navigation,
 * and repeated filter switches.
 */
class SearchCache(
    private val maxEntries: Int = 50,
    private val ttlMs: Long = 5 * 60 * 1000L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private data class Key(val normalizedQuery: String, val filter: SearchFilter)
    private data class Entry(val tracks: List<Track>, val cachedAtMs: Long)

    private val map = object : LinkedHashMap<Key, Entry>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>?): Boolean =
            size > maxEntries
    }

    @Synchronized
    fun get(query: String, filter: SearchFilter): List<Track>? {
        val key = Key(query.trim().lowercase(), filter)
        val entry = map[key] ?: return null
        if (clock() - entry.cachedAtMs > ttlMs) {
            map.remove(key)
            return null
        }
        return entry.tracks
    }

    @Synchronized
    fun put(query: String, filter: SearchFilter, tracks: List<Track>) {
        val normalized = query.trim().lowercase()
        if (normalized.isEmpty()) return
        map[Key(normalized, filter)] = Entry(tracks = tracks, cachedAtMs = clock())
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size
}
