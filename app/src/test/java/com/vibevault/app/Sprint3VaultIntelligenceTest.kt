package com.vibevault.app

import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.feature.discovery.SimilarVibesEngine
import com.vibevault.app.feature.discovery.VaultStatsCalculator
import com.vibevault.app.feature.search.SmartRecentSearches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sprint 3 regression tests for Similar Vibes recommendations, real Vault Stats aggregation,
 * and Smart Recent Searches deduplication + fuzzy prefix matching.
 */
class Sprint3VaultIntelligenceTest {

    private fun track(
        id: String,
        title: String,
        artist: String,
        durationMs: Long = 200_000L,
        genre: String? = null,
        isLiked: Boolean = false,
        playCount: Int = 0
    ) = Track(
        id = Track.canonicalId(id),
        source = TrackSource.YOUTUBE,
        externalId = id,
        title = title,
        artist = artist,
        durationMs = durationMs,
        hasVideo = true,
        isLiked = isLiked,
        playCount = playCount,
        genre = genre
    )

    @Test
    fun similarVibes_excludesSavedTracksAndSeedAndDiversifiesArtists() {
        val seed = track("seed", "Midnight City", "M83", durationMs = 243_000L, genre = "Synthwave")
        val saved = track("saved1", "Wait", "M83", durationMs = 250_000L, genre = "Synthwave", isLiked = true)
        val c1 = track("c1", "Outro", "M83", durationMs = 247_000L, genre = "Synthwave")
        val c2 = track("c2", "Reunion", "M83", durationMs = 235_000L, genre = "Synthwave")
        val c3 = track("c3", "Nightcall", "Kavinsky", durationMs = 258_000L, genre = "Synthwave")
        val c4 = track("c4", "Resonance", "HOME", durationMs = 212_000L, genre = "Synthwave")
        val unrelated = track("c5", "Classical Suite", "Orchestra", durationMs = 900_000L, genre = "Classical")

        val recs = SimilarVibesEngine.buildSimilarTracks(
            seedTrack = seed,
            candidates = listOf(seed, saved, unrelated, c1, c2, c3, c4),
            excludedTrackIds = setOf(saved.id),
            limit = 10
        )

        val ids = recs.map { it.id }
        assertFalse("Seed must be excluded", seed.id in ids)
        assertFalse("Already-vaulted track must be excluded", saved.id in ids)
        assertEquals(5, recs.size)
        assertEquals("Unrelated long classical track should rank last", unrelated.id, recs.last().id)
        for (i in 0 until recs.size - 1) {
            assertNotEquals("Consecutive artists should be spaced", recs[i].artist, recs[i + 1].artist)
        }

        val mix = SimilarVibesEngine.buildSimilarVibesMix(seed, listOf(c1, c3), setOf(saved.id))
        assertNotNull(mix)
        assertEquals("mix:similar_seed", mix!!.id)
        assertNull(SimilarVibesEngine.buildSimilarVibesMix(seed, listOf(seed, saved), setOf(saved.id)))
    }

    @Test
    fun vaultStats_aggregatesRealRoomDataWithZeroFakeDefaults() {
        val empty = VaultStatsCalculator.compute(emptyList(), emptyList())
        assertEquals(0, empty.totalVibes)
        assertEquals(0, empty.likedVibes)
        assertEquals(0, empty.playlistCount)
        assertEquals(0L, empty.totalDurationMs)
        assertTrue(empty.topArtists.isEmpty())

        val t1 = track("v1", "Exit", "YoungBoy", durationMs = 216_000L, genre = "Hip-Hop", isLiked = true, playCount = 7)
        val t1Dup = track("v1", "Exit", "YoungBoy", durationMs = 216_000L, genre = "Hip-Hop", isLiked = false, playCount = 3)
        val t2 = track("v2", "Outside Today", "youngboy", durationMs = 180_000L, genre = "hip-hop", isLiked = true, playCount = 5)
        val t3 = track("v3", "Starboy", "The Weeknd", durationMs = 230_000L, genre = "R&B", isLiked = false, playCount = 4)
        val playlists = listOf(PlaylistSummary(id = 1L, name = "Late Night", trackCount = 2))

        val stats = VaultStatsCalculator.compute(listOf(t1, t1Dup, t2, t3), playlists)
        assertEquals(3, stats.totalVibes)
        assertEquals(2, stats.likedVibes)
        assertEquals(1, stats.playlistCount)
        assertEquals(16, stats.totalPlays)
        assertEquals(626_000L, stats.totalDurationMs)
        assertEquals("YoungBoy", stats.topArtists.first().artist)
        assertEquals(12, stats.topArtists.first().totalPlays)
        assertEquals(2, stats.topArtists.first().trackCount)
        assertEquals("Hip-Hop", stats.topGenres.first().genre)
        assertEquals(2, stats.topGenres.first().trackCount)
    }

    @Test
    fun smartRecentSearches_deduplicatesAndMatchesExactPrefixAndFuzzyTypos() {
        val history = SmartRecentSearches.recordQuery(
            existing = listOf("Midnight City", "  youngboy   exit ", "Beyoncé", "MIDNIGHT CITY", "Chill Lo-Fi"),
            newQuery = "YoungBoy Exit",
            maxHistory = 10
        )
        assertEquals("YoungBoy Exit", history.first())
        assertEquals(4, history.size)

        // Exact & word-boundary prefix
        val prefixHits = SmartRecentSearches.match("mid", history)
        assertEquals(listOf("Midnight City"), prefixHits)

        // Diacritic-insensitive match
        assertEquals(listOf("Beyoncé"), SmartRecentSearches.match("beyon", history))

        // Fuzzy 1-edit typo match ("midnght" -> "Midnight City") and subsequence ("yngby" -> "YoungBoy Exit")
        assertTrue("Midnight City" in SmartRecentSearches.match("midnght", history))
        assertTrue("YoungBoy Exit" in SmartRecentSearches.match("yngby", history))
    }
}
