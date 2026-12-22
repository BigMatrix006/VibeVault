package com.vibevault.app

import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.feature.discovery.SmartMixGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartMixGeneratorTest {

    private fun track(
        id: String,
        artist: String,
        playCount: Int = 0,
        lastPlayedAt: Long? = null,
        genre: String? = null,
        isLiked: Boolean = false
    ) = Track(
        id = Track.canonicalId(id),
        source = TrackSource.YOUTUBE,
        externalId = id,
        title = "Track $id",
        artist = artist,
        hasVideo = true,
        isLiked = isLiked,
        playCount = playCount,
        lastPlayedAt = lastPlayedAt,
        genre = genre
    )

    @Test
    fun diversifyArtists_avoidsConsecutiveSameArtistWhenPossible() {
        val input = listOf(
            track("1", "Artist A"),
            track("2", "Artist A"),
            track("3", "Artist B"),
            track("4", "Artist C")
        )
        val out = SmartMixGenerator.diversifyArtists(input)
        assertEquals(4, out.size)
        for (i in 0 until out.size - 1) {
            assertNotEquals(out[i].artist, out[i + 1].artist)
        }
    }

    @Test
    fun generateSmartMixes_buildsPureYouTubeVaultAndMoodMixes() {
        val liked = listOf(
            track("v1", "Synth Artist", playCount = 5, lastPlayedAt = 1000L, genre = "Electronic", isLiked = true),
            track("v2", "Beat Maker", playCount = 12, lastPlayedAt = 2000L, genre = "Electronic", isLiked = true)
        )
        val trending = listOf(
            track("v3", "Wave Rider", genre = "Electronic"),
            track("v4", "Bass Architect", genre = "Electronic")
        )
        val ytPicks = listOf(
            track("v5", "Visualist", genre = "Pop")
        )

        val state = SmartMixGenerator.buildDiscoveryState(
            likedTracks = liked,
            recentlyPlayed = liked,
            mostPlayed = liked,
            trendingMusic = trending,
            youtubeVideoPicks = ytPicks
        )

        val mixIds = state.smartMixes.map { it.id }.toSet()
        assertTrue("mix:your_vault" in mixIds)
        assertTrue("mix:heavy_rotation" in mixIds)
        assertTrue("mix:video_spotlight" in mixIds)
        assertTrue("mix:fresh_discoveries" in mixIds)
        assertTrue("mix:genre_electronic" in mixIds)

        val freshMix = state.smartMixes.first { it.id == "mix:fresh_discoveries" }
        assertEquals(setOf("yt:v3", "yt:v4"), freshMix.tracks.map { it.id }.toSet())

        val heavyMix = state.smartMixes.first { it.id == "mix:heavy_rotation" }
        assertEquals("yt:v2", heavyMix.tracks.first().id)
    }

    @Test
    fun emptyColdStart_returnsEmptyMixesWithoutCrashing() {
        val state = SmartMixGenerator.buildDiscoveryState(
            likedTracks = emptyList(),
            recentlyPlayed = emptyList(),
            mostPlayed = emptyList(),
            trendingMusic = emptyList()
        )
        assertTrue(state.smartMixes.isEmpty())
        assertTrue(state.quickPicks.isEmpty())
    }
}
