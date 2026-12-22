package com.vibevault.app

import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.feature.search.SearchCache
import com.vibevault.app.feature.search.SearchRankingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankingAndCacheTest {

    private val ytExact = Track(
        id = "yt:v1",
        source = TrackSource.YOUTUBE,
        externalId = "v1",
        title = "Midnight City",
        artist = "M83",
        hasVideo = true
    )
    private val audiusMatch = Track(
        id = "audius:a1",
        source = TrackSource.AUDIUS,
        externalId = "a1",
        title = "Midnight City (Synth Remix)",
        artist = "Neon Pulse",
        hasVideo = false
    )
    private val audiusArtist = Track(
        id = "audius:a2",
        source = TrackSource.AUDIUS,
        externalId = "a2",
        title = "Wait",
        artist = "M83",
        hasVideo = false
    )

    @Test
    fun rankAndFilter_respectsStrictSourceFilters() {
        val ytOnly = SearchRankingEngine.rankAndFilter(
            query = "Midnight",
            filter = SearchFilter.YOUTUBE,
            youtubeResults = listOf(ytExact),
            audiusResults = listOf(audiusMatch)
        )
        assertEquals(listOf("yt:v1"), ytOnly.map { it.id })

        val audiusOnly = SearchRankingEngine.rankAndFilter(
            query = "Midnight",
            filter = SearchFilter.AUDIUS,
            youtubeResults = listOf(ytExact),
            audiusResults = listOf(audiusMatch)
        )
        assertEquals(listOf("audius:a1"), audiusOnly.map { it.id })

        val videosOnly = SearchRankingEngine.rankAndFilter(
            query = "Midnight",
            filter = SearchFilter.VIDEOS,
            youtubeResults = listOf(ytExact),
            audiusResults = listOf(audiusMatch)
        )
        assertTrue(videosOnly.all { it.source == TrackSource.YOUTUBE && it.hasVideo })
    }

    @Test
    fun rankAndFilter_mergesAndBalancesAllFilterWithExactMatchFirst() {
        val merged = SearchRankingEngine.rankAndFilter(
            query = "Midnight City",
            filter = SearchFilter.ALL,
            youtubeResults = listOf(ytExact),
            audiusResults = listOf(audiusMatch, audiusArtist)
        )
        assertEquals("yt:v1", merged.first().id)
        assertEquals(3, merged.size)
    }

    @Test
    fun buildSafeFtsQuery_sanitizesPunctuationAndOperators() {
        assertEquals("daft* punk*", SearchRankingEngine.buildSafeFtsQuery("Daft-Punk!! \"OR\""))
        assertEquals("", SearchRankingEngine.buildSafeFtsQuery("   !!!   "))
    }

    @Test
    fun buildSuggestions_combinesRecentQueriesAndCatalogMatches() {
        val suggestions = SearchRankingEngine.buildSuggestions(
            query = "mid",
            recentQueries = listOf("midnight drive", "jazz"),
            catalogTracks = listOf(ytExact, audiusMatch),
            limit = 5
        )
        assertEquals("midnight drive", suggestions.first())
        assertTrue("Midnight City" in suggestions)
    }

    @Test
    fun searchCache_honorsTtlAndEvictsExpiredEntries() {
        var now = 1_000L
        val cache = SearchCache(maxEntries = 2, ttlMs = 5_000L, clock = { now })

        cache.put("  Midnight  ", SearchFilter.ALL, listOf(ytExact))
        assertEquals(1, cache.get("midnight", SearchFilter.ALL)?.size)

        now += 6_000L
        assertNull(cache.get("midnight", SearchFilter.ALL))
    }
}
