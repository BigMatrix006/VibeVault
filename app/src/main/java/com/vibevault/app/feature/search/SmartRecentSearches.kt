package com.vibevault.app.feature.search

import java.text.Normalizer
import kotlin.math.abs

/**
 * Smart recent search deduplication and instant fuzzy prefix matching.
 */
object SmartRecentSearches {

    private val COMBINING_MARKS = Regex("\\p{M}+")
    private val WHITESPACE = Regex("\\s+")

    /**
     * Records [newQuery] at the front of [existing], deduplicating case/diacritic/whitespace
     * equivalents and capping the history at [maxHistory].
     */
    fun recordQuery(
        existing: List<String>,
        newQuery: String,
        maxHistory: Int = 20
    ): List<String> {
        val cleaned = newQuery.trim().replace(WHITESPACE, " ")
        if (cleaned.isEmpty() || maxHistory <= 0) return deduplicate(existing, maxHistory)
        return deduplicate(listOf(cleaned) + existing, maxHistory)
    }

    /**
     * Deduplicates recent queries preserving the first (most recent) entry per normalized key.
     */
    fun deduplicate(queries: List<String>, limit: Int = 20): List<String> {
        if (limit <= 0) return emptyList()
        val seen = HashSet<String>(queries.size)
        val out = ArrayList<String>(minOf(queries.size, limit))
        for (raw in queries) {
            if (out.size >= limit) break
            val cleaned = raw.trim().replace(WHITESPACE, " ")
            if (cleaned.isEmpty()) continue
            val key = normalize(cleaned)
            if (key.isNotEmpty() && seen.add(key)) {
                out += cleaned
            }
        }
        return out
    }

    /**
     * Instant fuzzy prefix matcher over deduplicated recent searches:
     * 1. Exact prefix match (highest priority)
     * 2. Word-boundary prefix match
     * 3. Substring contains match
     * 4. Fuzzy 1-edit typo prefix / ordered subsequence match (for queries >= 3 chars)
     */
    fun match(
        input: String,
        recentQueries: List<String>,
        limit: Int = 8
    ): List<String> {
        if (limit <= 0) return emptyList()
        val unique = deduplicate(recentQueries, limit = maxOf(recentQueries.size, limit))
        val q = normalize(input)
        if (q.isEmpty()) return unique.take(limit)

        val scored = unique.mapIndexedNotNull { idx, entry ->
            val norm = normalize(entry)
            val tier = matchScore(q, norm)
            if (tier > 0) Triple(entry, tier, idx) else null
        }.sortedWith(
            compareByDescending<Triple<String, Int, Int>> { it.second }
                .thenBy { it.third }
        )

        return scored.take(limit).map { it.first }
    }

    private fun matchScore(query: String, candidate: String): Int {
        if (candidate == query) return 100
        if (candidate.startsWith(query)) return 85

        val words = candidate.split(" ")
        if (words.any { it.startsWith(query) }) return 70
        if (candidate.contains(query)) return 55

        if (query.length >= 3) {
            // Single-character typo tolerance against full prefix or any word prefix
            if (isWithinOneEditOfPrefix(query, candidate) || words.any { isWithinOneEditOfPrefix(query, it) }) {
                return 40
            }
            if (isOrderedSubsequence(query, candidate)) {
                return 25
            }
        }
        return 0
    }

    private fun isWithinOneEditOfPrefix(query: String, target: String): Boolean {
        if (target.length < query.length - 1) return false
        val compareLen = minOf(target.length, query.length)
        val prefix = target.substring(0, compareLen)
        if (editDistance(query, prefix) <= 1) return true
        if (target.length > query.length) {
            val extended = target.substring(0, query.length + 1)
            if (editDistance(query, extended) <= 1) return true
        }
        return false
    }

    private fun editDistance(a: String, b: String): Int {
        if (abs(a.length - b.length) > 1) return 2
        if (a == b) return 0
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                edits++
                if (edits > 1) return 2
                when {
                    a.length > b.length -> i++
                    b.length > a.length -> j++
                    else -> {
                        i++
                        j++
                    }
                }
            }
        }
        if (i < a.length || j < b.length) edits++
        return edits
    }

    private fun isOrderedSubsequence(query: String, target: String): Boolean {
        var qi = 0
        var ti = 0
        while (qi < query.length && ti < target.length) {
            if (query[qi] == target[ti]) qi++
            ti++
        }
        return qi == query.length
    }

    private fun normalize(value: String): String =
        COMBINING_MARKS.replace(Normalizer.normalize(value, Normalizer.Form.NFD), "")
            .lowercase()
            .replace(WHITESPACE, " ")
            .trim()
}
