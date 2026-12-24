package com.vibevault.app.feature.search

import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.platform.PlatformLock
import com.vibevault.app.core.platform.createPlatformLock
import com.vibevault.app.ios.platformNowMs

/**
 * Lightweight in-memory LRU + TTL cache for online search results.
 * Protects YouTube Data API v3 daily quota during fast typing, back-navigation,
 * whitespace variations, and repeated filter switches.
 *
 * Access-order LRU is implemented with insertion-ordered [LinkedHashMap] reinsertion so the
 * same eviction policy runs on Android and iOS without JVM-only constructors.
 */
class SearchCache(
    private val maxEntries: Int = 50,
    private val ttlMs: Long = 5 * 60 * 1000L,
    private val clock: () -> Long = { platformNowMs() }
) {
    private data class Key(val normalizedQuery: String, val filter: SearchFilter)
    private data class Entry(val tracks: List<Track>, val cachedAtMs: Long)

    private val whitespaceRegex = Regex("\\s+")
    private val lock: PlatformLock = createPlatformLock()
    private var hitCount: Long = 0L
    private var missCount: Long = 0L
    private val map = LinkedHashMap<Key, Entry>()

    fun get(query: String, filter: SearchFilter): List<Track>? = lock.withLock {
        val key = Key(normalizeKey(query), filter)
        val entry = map[key]
        if (entry == null) {
            missCount++
            return@withLock null
        }
        if (clock() - entry.cachedAtMs > ttlMs) {
            map.remove(key)
            missCount++
            return@withLock null
        }
        map.remove(key)
        map[key] = entry
        hitCount++
        entry.tracks
    }

    fun put(query: String, filter: SearchFilter, tracks: List<Track>) = lock.withLock {
        val normalized = normalizeKey(query)
        if (normalized.isEmpty()) return@withLock
        val key = Key(normalized, filter)
        map.remove(key)
        map[key] = Entry(tracks = tracks, cachedAtMs = clock())
        evictEldestIfNeeded()
    }

    fun invalidate(query: String, filter: SearchFilter) = lock.withLock {
        val normalized = normalizeKey(query)
        if (normalized.isEmpty()) return@withLock
        map.remove(Key(normalized, filter))
    }

    fun clear() = lock.withLock {
        map.clear()
        hitCount = 0L
        missCount = 0L
    }

    fun size(): Int = lock.withLock { map.size }

    fun hits(): Long = lock.withLock { hitCount }

    fun misses(): Long = lock.withLock { missCount }

    fun hitRate(): Double = lock.withLock {
        val total = hitCount + missCount
        if (total == 0L) 0.0 else hitCount.toDouble() / total.toDouble()
    }

    private fun evictEldestIfNeeded() {
        while (map.size > maxEntries) {
            val eldest = map.keys.first()
            map.remove(eldest)
        }
    }

    private fun normalizeKey(query: String): String =
        query.trim().lowercase().replace(whitespaceRegex, " ")
}
