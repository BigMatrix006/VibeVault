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

    private val exactSong = Track(
        id = "yt:v1",
        source = TrackSource.YOUTUBE,
        externalId = "v1",
        title = "Midnight City",
        artist = "M83",
        hasVideo = true
    )
    private val officialVideo = Track(
        id = "yt:v2",
        source = TrackSource.YOUTUBE,
        externalId = "v2",
        title = "Midnight City (Official Music Video)",
        artist = "M83",
        hasVideo = true
    )
    private val artistTrack = Track(
        id = "yt:v3",
        source = TrackSource.YOUTUBE,
        externalId = "v3",
        title = "Wait",
        artist = "M83",
        hasVideo = true
    )

    @Test
    fun rankAndFilter_ranksExactMatchFirstAndSupportsAllYouTubeFilters() {
        val all = SearchRankingEngine.rankAndFilter(
            query = "Midnight City",
            filter = SearchFilter.ALL,
            youtubeResults = listOf(officialVideo, exactSong, artistTrack)
        )
        assertEquals("yt:v1", all.first().id)

        val videos = SearchRankingEngine.rankAndFilter(
            query = "Midnight",
            filter = SearchFilter.VIDEOS,
            youtubeResults = listOf(exactSong, officialVideo)
        )
        assertTrue(videos.all { it.hasVideo })
        assertEquals("yt:v2", videos.first().id)

        val artists = SearchRankingEngine.rankAndFilter(
            query = "M83",
            filter = SearchFilter.ARTISTS,
            youtubeResults = listOf(artistTrack, exactSong)
        )
        assertEquals(2, artists.size)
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
            catalogTracks = listOf(exactSong, officialVideo),
            limit = 5
        )
        assertEquals("midnight drive", suggestions.first())
        assertTrue("Midnight City" in suggestions)
    }

    @Test
    fun searchCache_honorsTtlAndEvictsExpiredEntries() {
        var now = 1_000L
        val cache = SearchCache(maxEntries = 2, ttlMs = 5_000L, clock = { now })

        cache.put("  Midnight  ", SearchFilter.ALL, listOf(exactSong))
        assertEquals(1, cache.get("midnight", SearchFilter.ALL)?.size)

        now += 6_000L
        assertNull(cache.get("midnight", SearchFilter.ALL))
    }
}
