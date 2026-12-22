package com.vibevault.app

import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.feature.discovery.SmartMixGenerator
import com.vibevault.app.feature.search.SearchCache
import com.vibevault.app.feature.search.SearchRankingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sprint 2 Maximum Enhancement regression tests for multi-signal search ranking,
 * diacritic folding, noise & duration sanity, cache telemetry, and multi-genre Mood Vaults.
 */
class Sprint2DiscoverySearchComplianceTest {

    private fun track(
        id: String,
        title: String,
        artist: String,
        durationMs: Long = 210_000L,
        genre: String? = null,
        hasVideo: Boolean = true,
        isLiked: Boolean = false,
        playCount: Int = 0
    ) = Track(
        id = Track.canonicalId(id),
        source = TrackSource.YOUTUBE,
        externalId = id,
        title = title,
        artist = artist,
        durationMs = durationMs,
        hasVideo = hasVideo,
        isLiked = isLiked,
        playCount = playCount,
        genre = genre
    )

    @Test
    fun rankAndFilter_matchesDiacriticsAndFoldsFtsQueries() {
        val accented = track("b1", "CUFF IT", "Beyoncé")
        val other = track("b2", "Random Song", "Other Artist")

        val ranked = SearchRankingEngine.rankAndFilter(
            query = "beyonce",
            filter = SearchFilter.ARTISTS,
            youtubeResults = listOf(other, accented)
        )
        assertEquals("yt:b1", ranked.first().id)
        assertEquals("beyoncé* rosalía*", SearchRankingEngine.buildSafeFtsQuery("Beyoncé & Rosalía"))
    }

    @Test
    fun rankAndFilter_downRanksUnrequestedNoiseAndHourLongCompilationsForSongs() {
        val official = track("s1", "Exit (Official Audio)", "YoungBoy Never Broke Again", durationMs = 216_000L)
        val reaction = track("s2", "Exit Reaction & Review", "Some Channel", durationMs = 620_000L)
        val hourLoop = track("s3", "Exit 1 Hour Loop", "Loop Channel", durationMs = 3_600_000L)

        val ranked = SearchRankingEngine.rankAndFilter(
            query = "Exit",
            filter = SearchFilter.SONGS,
            youtubeResults = listOf(hourLoop, reaction, official)
        )
        assertEquals("yt:s1", ranked.first().id)
        assertEquals("yt:s3", ranked.last().id)
    }

    @Test
    fun rankAndFilter_preservesRequestedNoiseTermsWhenUserExplicitlySearchesThem() {
        val reaction = track("r1", "Exit Reaction", "Music Critic", durationMs = 420_000L)
        val unrelated = track("r2", "Other Video", "Random", durationMs = 200_000L)

        val ranked = SearchRankingEngine.rankAndFilter(
            query = "Exit Reaction",
            filter = SearchFilter.ALL,
            youtubeResults = listOf(unrelated, reaction)
        )
        assertEquals("yt:r1", ranked.first().id)
    }

    @Test
    fun buildSuggestions_prioritizesPrefixMatchesAndDeduplicatesCaseInsensitively() {
        val t1 = track("c1", "Midnight City", "M83")
        val t2 = track("c2", "After Midnight", "Blink")
        val suggestions = SearchRankingEngine.buildSuggestions(
            query = "mid",
            recentQueries = listOf("after midnight", "midnight city", "MIDNIGHT CITY"),
            catalogTracks = listOf(t2, t1),
            limit = 6
        )
        assertEquals("midnight city", suggestions.first())
        val normalized = suggestions.map { it.lowercase() }
        assertEquals(normalized.distinct(), normalized)
    }

    @Test
    fun searchCache_normalizesInternalWhitespaceAndTracksHitRateAndInvalidation() {
        var now = 10_000L
        val cache = SearchCache(maxEntries = 10, ttlMs = 60_000L, clock = { now })
        val item = listOf(track("v1", "Exit", "YoungBoy"))

        assertNull(cache.get("youngboy exit", SearchFilter.ALL))
        cache.put("  YoungBoy    Exit  ", SearchFilter.ALL, item)
        assertEquals(1, cache.get("youngboy exit", SearchFilter.ALL)?.size)
        assertEquals(1L, cache.hits())
        assertEquals(1L, cache.misses())
        assertEquals(0.5, cache.hitRate(), 0.001)

        cache.invalidate("YoungBoy   Exit", SearchFilter.ALL)
        assertNull(cache.get("youngboy exit", SearchFilter.ALL))
    }

    @Test
    fun smartMixGenerator_buildsUpToTwoGenreMoodVaultsAndWideSpacesArtists() {
        val catalog = listOf(
            track("h1", "H1", "Artist A", genre = "Hip-Hop"),
            track("h2", "H2", "Artist A", genre = "Hip-Hop"),
            track("h3", "H3", "Artist B", genre = "Hip-Hop"),
            track("h4", "H4", "Artist C", genre = "Hip-Hop"),
            track("r1", "R1", "Artist D", genre = "R&B"),
            track("r2", "R2", "Artist E", genre = "R&B"),
            track("r3", "R3", "Artist F", genre = "R&B"),
            track("p1", "P1", "Artist G", genre = "Pop"),
            track("p2", "P2", "Artist H", genre = "Pop"),
            track("p3", "P3", "Artist I", genre = "Pop")
        )
        val mixes = SmartMixGenerator.generateSmartMixes(
            likedTracks = emptyList(),
            recentlyPlayed = emptyList(),
            mostPlayed = emptyList(),
            trendingMusic = catalog
        )
        val genreMixes = mixes.filter { it.id.startsWith("mix:genre_") }
        assertEquals(2, genreMixes.size)
        assertEquals("mix:genre_hip_hop", genreMixes.first().id)

        // Wide artist spacing avoids A-B-A-B ping-pong when C is available
        val spaced = SmartMixGenerator.diversifyArtists(
            listOf(
                track("1", "T1", "Artist A"),
                track("2", "T2", "Artist A"),
                track("3", "T3", "Artist B"),
                track("4", "T4", "Artist B"),
                track("5", "T5", "Artist C"),
                track("6", "T6", "Artist C")
            )
        )
        assertEquals(6, spaced.size)
        for (i in 0 until spaced.size - 1) {
            assertNotEquals(spaced[i].artist, spaced[i + 1].artist)
        }
        assertTrue(setOf(spaced[0].artist, spaced[1].artist, spaced[2].artist).size == 3)
    }
}
