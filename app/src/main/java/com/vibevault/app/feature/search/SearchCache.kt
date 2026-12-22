package com.vibevault.app.feature.search

import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track

/**
 * Lightweight in-memory LRU + TTL cache for online search results.
 * Protects YouTube Data API v3 daily quota during fast typing, back-navigation,
 * whitespace variations, and repeated filter switches.
 */
class SearchCache(
    private val maxEntries: Int = 50,
    private val ttlMs: Long = 5 * 60 * 1000L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private data class Key(val normalizedQuery: String, val filter: SearchFilter)
    private data class Entry(val tracks: List<Track>, val cachedAtMs: Long)

    private val whitespaceRegex = Regex("\\s+")
    private var hitCount: Long = 0L
    private var missCount: Long = 0L

    private val map = object : LinkedHashMap<Key, Entry>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>?): Boolean =
            size > maxEntries
    }

    @Synchronized
    fun get(query: String, filter: SearchFilter): List<Track>? {
        val key = Key(normalizeKey(query), filter)
        val entry = map[key]
        if (entry == null) {
            missCount++
            return null
        }
        if (clock() - entry.cachedAtMs > ttlMs) {
            map.remove(key)
            missCount++
            return null
        }
        hitCount++
        return entry.tracks
    }

    @Synchronized
    fun put(query: String, filter: SearchFilter, tracks: List<Track>) {
        val normalized = normalizeKey(query)
        if (normalized.isEmpty()) return
        map[Key(normalized, filter)] = Entry(tracks = tracks, cachedAtMs = clock())
    }

    @Synchronized
    fun invalidate(query: String, filter: SearchFilter) {
        val normalized = normalizeKey(query)
        if (normalized.isEmpty()) return
        map.remove(Key(normalized, filter))
    }

    @Synchronized
    fun clear() {
        map.clear()
        hitCount = 0L
        missCount = 0L
    }

    @Synchronized
    fun size(): Int = map.size

    @Synchronized
    fun hits(): Long = hitCount

    @Synchronized
    fun misses(): Long = missCount

    @Synchronized
    fun hitRate(): Double {
        val total = hitCount + missCount
        return if (total == 0L) 0.0 else hitCount.toDouble() / total.toDouble()
    }

    private fun normalizeKey(query: String): String =
        query.trim().lowercase().replace(whitespaceRegex, " ")
}
