package com.vibevault.app

import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.feature.discovery.SmartMixGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Edge cases for SmartMixGenerator discovery mixes. */
class SmartMixEdgeCasesTest {

    private fun track(
        id: String,
        artist: String,
        playCount: Int = 0,
        lastPlayedAt: Long? = null,
        genre: String? = null,
        hasVideo: Boolean = true
    ) = Track(
        id = Track.canonicalId(id), source = TrackSource.YOUTUBE, externalId = id,
        title = "Track " + id, artist = artist, hasVideo = hasVideo,
        playCount = playCount, lastPlayedAt = lastPlayedAt, genre = genre
    )

    private fun mixes(
        liked: List<Track> = emptyList(),
        recent: List<Track> = emptyList(),
        most: List<Track> = emptyList(),
        trending: List<Track> = emptyList(),
        picks: List<Track> = emptyList()
    ) = SmartMixGenerator.generateSmartMixes(liked, recent, most, trending, picks)

    @Test
    fun emptyVault_producesNoMixes() {
        assertTrue(mixes().isEmpty())
    }

    @Test
    fun singleLikedTrack_buildsVaultMixesWithoutDuplicates() {
        val only = track("solo", "Solo Artist", playCount = 2, lastPlayedAt = 5L)
        val out = mixes(liked = listOf(only), recent = listOf(only), most = listOf(only))
        val ids = out.map { it.id }
        assertTrue("mix:your_vault" in ids)
        assertTrue("mix:heavy_rotation" in ids)
        assertTrue("mix:video_spotlight" in ids)
        assertFalse("Already played track must not appear as a fresh discovery", "mix:fresh_discoveries" in ids)
        out.forEach { mix ->
            assertEquals(mix.id, listOf("yt:solo"), mix.tracks.map { it.id })
        }
    }

    @Test
    fun singleTrendingTrackOnColdStart_buildsDiscoveryMixes() {
        val trend = track("trend", "New Artist")
        val state = SmartMixGenerator.buildDiscoveryState(emptyList(), emptyList(), emptyList(), listOf(trend))
        val ids = state.smartMixes.map { it.id }
        assertTrue("mix:your_vault" in ids)
        assertTrue("mix:fresh_discoveries" in ids)
        assertFalse("mix:heavy_rotation" in ids)
        assertEquals(listOf("yt:trend"), state.quickPicks.map { it.id })
        assertEquals(listOf("yt:trend"), state.trendingMusic.map { it.id })
    }

    @Test
    fun diversifyArtists_treatsSpacingAndCaseVariantsAsSameArtist() {
        val input = listOf(
            track("1", "Artist A"),
            track("2", " artist a "),
            track("3", "ARTIST A"),
            track("4", "Artist B"),
            track("5", "Artist C")
        )
        val out = SmartMixGenerator.diversifyArtists(input)
        assertEquals(input.map { it.id }.toSet(), out.map { it.id }.toSet())
        assertEquals(5, out.size)
        val norm = out.map { it.artist.trim().lowercase() }
        for (i in 0 until 2) {
            assertTrue("early positions should alternate artists: " + norm, norm[i] != norm[i + 1])
        }
    }

    @Test
    fun diversifyArtists_smallListsAndSingleArtistArePreserved() {
        val two = listOf(track("1", "A"), track("2", "A"))
        assertEquals(two, SmartMixGenerator.diversifyArtists(two))
        assertEquals(emptyList<Track>(), SmartMixGenerator.diversifyArtists(emptyList()))
        val same = listOf(track("1", "A"), track("2", "A"), track("3", "A"))
        assertEquals(same, SmartMixGenerator.diversifyArtists(same))
    }

    @Test
    fun genreMoodVault_requiresAtLeastThreeTracksAndIsCaseInsensitive() {
        val twoJazz = listOf(track("1", "A", genre = "Jazz"), track("2", "B", genre = "jazz"))
        assertFalse(mixes(trending = twoJazz).any { it.id.startsWith("mix:genre_") })

        val threeJazz = twoJazz + track("3", "C", genre = " JAZZ ")
        val genreMix = mixes(trending = threeJazz).first { it.id.startsWith("mix:genre_") }
        assertEquals("mix:genre_jazz", genreMix.id)
        assertEquals("Jazz Mood Vault", genreMix.title)
        assertEquals(3, genreMix.tracks.size)
    }

    @Test
    fun genreMoodVault_picksMostFrequentGenreAndIgnoresBlankGenres() {
        val catalog = listOf(
            track("1", "A", genre = "Pop"), track("2", "B", genre = "Pop"), track("3", "C", genre = "pop"),
            track("4", "D", genre = "Rock"), track("5", "E", genre = "Rock"),
            track("6", "F", genre = "  "), track("7", "G", genre = null), track("8", "H", genre = "")
        )
        val genreMixes = mixes(trending = catalog).filter { it.id.startsWith("mix:genre_") }
        assertEquals(1, genreMixes.size)
        assertEquals("mix:genre_pop", genreMixes.single().id)
    }

    @Test
    fun genreMoodVault_sanitizesGenreNameInId() {
        val catalog = (1..3).map { track("h" + it, "A" + it, genre = "Hip-Hop / Rap") }
        val genreMix = mixes(trending = catalog).first { it.id.startsWith("mix:genre_") }
        assertEquals("mix:genre_hip_hop_rap", genreMix.id)
    }

    @Test
    fun heavyRotation_ordersByPlayCountThenRecencyAndDropsZeroPlays() {
        val most = listOf(
            track("zero", "Z", playCount = 0, lastPlayedAt = 999L),
            track("low", "L", playCount = 2, lastPlayedAt = 500L),
            track("tieOld", "T", playCount = 5, lastPlayedAt = 100L),
            track("tieNew", "T2", playCount = 5, lastPlayedAt = 900L),
            track("tieNull", "T3", playCount = 5, lastPlayedAt = null),
            track("top", "Top", playCount = 20, lastPlayedAt = 1L)
        )
        val heavy = mixes(most = most).first { it.id == "mix:heavy_rotation" }
        assertEquals(listOf("yt:top", "yt:tieNew", "yt:tieOld", "yt:tieNull", "yt:low"), heavy.tracks.map { it.id })
    }

    @Test
    fun heavyRotation_capsAtTwentyTracks() {
        val most = (1..30).map { track("m" + it, "A" + it, playCount = it) }
        val heavy = mixes(most = most).first { it.id == "mix:heavy_rotation" }
        assertEquals(20, heavy.tracks.size)
        assertEquals("yt:m30", heavy.tracks.first().id)
    }

    @Test
    fun videoSpotlight_excludesNonVideoTracks() {
        val video = track("v", "V", hasVideo = true)
        val audio = track("a", "A", hasVideo = false)
        val out = mixes(liked = listOf(audio), trending = listOf(video, audio))
        val spotlight = out.first { it.id == "mix:video_spotlight" }
        assertEquals(listOf("yt:v"), spotlight.tracks.map { it.id })
    }

    @Test
    fun freshDiscoveries_excludesAnythingLikedRecentOrMostPlayed() {
        val liked = track("l", "L")
        val recent = track("r", "R")
        val most = track("m", "M", playCount = 1)
        val fresh = track("f", "F")
        val out = mixes(liked = listOf(liked), recent = listOf(recent), most = listOf(most),
            trending = listOf(liked, recent, most, fresh, fresh))
        val discoveries = out.first { it.id == "mix:fresh_discoveries" }
        assertEquals(listOf("yt:f"), discoveries.tracks.map { it.id })
    }

    @Test
    fun buildDiscoveryState_capsRecentlyPlayedAtTwentyAndPropagatesLoadingAndError() {
        val recent = (1..25).map { track("r" + it, "A" + it) }
        val state = SmartMixGenerator.buildDiscoveryState(
            likedTracks = emptyList(), recentlyPlayed = recent, mostPlayed = emptyList(),
            trendingMusic = emptyList(), isLoading = true, error = "offline"
        )
        assertEquals(20, state.recentlyPlayed.size)
        assertTrue(state.isLoading)
        assertEquals("offline", state.error)
    }

    @Test
    fun yourVaultMix_deduplicatesAcrossSources() {
        val shared = track("s", "S")
        val out = mixes(liked = listOf(shared), recent = listOf(shared), trending = listOf(shared))
        val vault = out.first { it.id == "mix:your_vault" }
        assertEquals(1, vault.tracks.size)
    }
}
