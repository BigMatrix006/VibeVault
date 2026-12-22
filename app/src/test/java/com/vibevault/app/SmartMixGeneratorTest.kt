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
        source: TrackSource,
        artist: String,
        playCount: Int = 0,
        lastPlayedAt: Long? = null,
        genre: String? = null,
        isLiked: Boolean = false
    ) = Track(
        id = Track.canonicalId(source, id),
        source = source,
        externalId = id,
        title = "Track $id",
        artist = artist,
        hasVideo = source == TrackSource.YOUTUBE,
        isLiked = isLiked,
        playCount = playCount,
        lastPlayedAt = lastPlayedAt,
        genre = genre
    )

    @Test
    fun diversifyArtists_avoidsConsecutiveSameArtistWhenPossible() {
        val input = listOf(
            track("1", TrackSource.AUDIUS, "Artist A"),
            track("2", TrackSource.AUDIUS, "Artist A"),
            track("3", TrackSource.YOUTUBE, "Artist B"),
            track("4", TrackSource.AUDIUS, "Artist C")
        )
        val out = SmartMixGenerator.diversifyArtists(input)
        assertEquals(4, out.size)
        for (i in 0 until out.size - 1) {
            assertNotEquals(out[i].artist, out[i + 1].artist)
        }
    }

    @Test
    fun generateSmartMixes_buildsCompliantSourceSpecificAndGenreMixes() {
        val liked = listOf(
            track("yt1", TrackSource.YOUTUBE, "Synth Artist", playCount = 5, lastPlayedAt = 1000L, genre = "Electronic", isLiked = true),
            track("au1", TrackSource.AUDIUS, "Beat Maker", playCount = 12, lastPlayedAt = 2000L, genre = "Electronic", isLiked = true)
        )
        val trendingAudius = listOf(
            track("au2", TrackSource.AUDIUS, "Wave Rider", genre = "Electronic"),
            track("au3", TrackSource.AUDIUS, "Bass Architect", genre = "Electronic")
        )
        val ytPicks = listOf(
            track("yt2", TrackSource.YOUTUBE, "Visualist", genre = "Pop")
        )

        val state = SmartMixGenerator.buildDiscoveryState(
            likedTracks = liked,
            recentlyPlayed = liked,
            mostPlayed = liked,
            trendingAudius = trendingAudius,
            youtubeVideoPicks = ytPicks
        )

        val mixIds = state.smartMixes.map { it.id }.toSet()
        assertTrue("mix:daily_vibe" in mixIds)
        assertTrue("mix:heavy_rotation" in mixIds)
        assertTrue("mix:audius_background" in mixIds)
        assertTrue("mix:video_spotlight" in mixIds)
        assertTrue("mix:genre_electronic" in mixIds)

        val audiusMix = state.smartMixes.first { it.id == "mix:audius_background" }
        assertTrue(audiusMix.tracks.all { it.source == TrackSource.AUDIUS })

        val videoMix = state.smartMixes.first { it.id == "mix:video_spotlight" }
        assertTrue(videoMix.tracks.all { it.source == TrackSource.YOUTUBE && it.hasVideo })

        val heavyMix = state.smartMixes.first { it.id == "mix:heavy_rotation" }
        assertEquals("audius:au1", heavyMix.tracks.first().id)
    }

    @Test
    fun emptyColdStart_returnsEmptyMixesWithoutCrashing() {
        val state = SmartMixGenerator.buildDiscoveryState(
            likedTracks = emptyList(),
            recentlyPlayed = emptyList(),
            mostPlayed = emptyList(),
            trendingAudius = emptyList()
        )
        assertTrue(state.smartMixes.isEmpty())
        assertTrue(state.quickPicks.isEmpty())
    }
}
