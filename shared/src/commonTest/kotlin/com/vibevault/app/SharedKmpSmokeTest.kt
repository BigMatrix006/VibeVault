package com.vibevault.app

import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.model.VideoEnhancementPreset
import com.vibevault.app.core.playback.VideoEnhancementUniforms
import com.vibevault.app.core.playback.VideoEnhancer
import com.vibevault.app.feature.discovery.SmartMixGenerator
import com.vibevault.app.feature.discovery.VaultStatsCalculator
import com.vibevault.app.feature.playlists.PlaylistQueueCoordinator
import com.vibevault.app.feature.search.SearchCache
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedKmpSmokeTest {

    private fun track(
        id: String,
        title: String,
        artist: String,
        liked: Boolean = false,
        plays: Int = 0,
        genre: String? = null,
        durationMs: Long = 180_000L,
        lastPlayedAt: Long? = null
    ) = Track(
        id = Track.canonicalId(id),
        source = TrackSource.YOUTUBE,
        externalId = id,
        title = title,
        artist = artist,
        durationMs = durationMs,
        artworkUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        hasVideo = true,
        isLiked = liked,
        playCount = plays,
        lastPlayedAt = lastPlayedAt,
        genre = genre
    )

    @Test
    fun track_canonicalIdsShareableUrlAndOfflineFlags() {
        val youtube = track("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley")
        assertEquals("yt:dQw4w9WgXcQ", youtube.id)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", youtube.shareableUrl())
        assertFalse(youtube.isOffline)
        assertNull(youtube.localFilePath)
        assertNull(youtube.offlineFormatLabel)

        val offline = Track(
            id = Track.canonicalId(TrackSource.OFFLINE_AUDIO, "/vault/track.mp3"),
            source = TrackSource.OFFLINE_AUDIO,
            externalId = "/vault/track.mp3",
            title = "Offline Cut",
            artist = "Vault Artist"
        )
        assertTrue(offline.isOffline)
        assertTrue(offline.isOfflineAudio)
        assertEquals("/vault/track.mp3", offline.localFilePath)
        assertEquals("MP3", offline.offlineFormatLabel)
        assertNull(offline.shareableUrl())
        assertEquals("yt:abcdefghijk", Track.canonicalId("abcdefghijk"))
    }

    @Test
    fun playlistQueueCoordinator_validatesReordersAndPlansVisibleTransitions() {
        val valid = PlaylistQueueCoordinator.validatePlaylistName("  Night   Drive  ")
        assertTrue(valid is PlaylistQueueCoordinator.ValidationResult.Valid)
        assertEquals("Night Drive", (valid as PlaylistQueueCoordinator.ValidationResult.Valid).sanitizedName)

        val empty = PlaylistQueueCoordinator.validatePlaylistName("   ")
        assertTrue(empty is PlaylistQueueCoordinator.ValidationResult.Invalid)

        val tooLong = PlaylistQueueCoordinator.validatePlaylistName("x".repeat(PlaylistQueueCoordinator.MAX_PLAYLIST_NAME_LENGTH + 1))
        assertTrue(tooLong is PlaylistQueueCoordinator.ValidationResult.Invalid)

        val a = track("aaaaaaaaaaa", "A", "Artist A")
        val b = track("bbbbbbbbbbb", "B", "Artist B")
        val c = track("ccccccccccc", "C", "Artist C")
        val reordered = PlaylistQueueCoordinator.reorderTracks(listOf(a, b, c), fromIndex = 0, toIndex = 2)
        assertEquals(listOf(b, c, a), reordered)

        val incoming = PlaylistQueueCoordinator.filterNewTracksForPlaylist(
            existing = listOf(a, b),
            incoming = listOf(b, c, c)
        )
        assertEquals(listOf(c), incoming)

        val plan = PlaylistQueueCoordinator.planTransition(outgoing = a, incoming = b)
        assertEquals(a.id, plan.outgoingTrackId)
        assertEquals(b.id, plan.incomingTrackId)
        assertTrue(plan.requiresVisibleVideoSurface)
        assertTrue(plan.isTrackChange)
    }

    @Test
    fun smartMixGenerator_buildsDiscoveryMixesFromVaultSignals() {
        val liked = listOf(
            track("llllllllll1", "Liked One", "Alpha", liked = true, plays = 4, genre = "Pop"),
            track("llllllllll2", "Liked Two", "Beta", liked = true, plays = 2, genre = "Pop")
        )
        val recent = listOf(
            track("rrrrrrrrrr1", "Recent One", "Gamma", plays = 1, genre = "Pop", lastPlayedAt = 20L),
            track("rrrrrrrrrr2", "Recent Two", "Delta", plays = 1, genre = "Jazz", lastPlayedAt = 10L)
        )
        val mostPlayed = listOf(
            track("mmmmmmmmmm1", "Heavy One", "Alpha", plays = 12, genre = "Pop", lastPlayedAt = 30L),
            track("mmmmmmmmmm2", "Heavy Two", "Epsilon", plays = 9, genre = "Jazz", lastPlayedAt = 25L)
        )
        val trending = listOf(
            track("tttttttttt1", "Trend One", "Zeta", genre = "Pop"),
            track("tttttttttt2", "Trend Two", "Eta", genre = "Rock"),
            track("tttttttttt3", "Trend Three", "Theta", genre = "Rock"),
            track("tttttttttt4", "Trend Four", "Iota", genre = "Rock")
        )

        val state = SmartMixGenerator.buildDiscoveryState(
            likedTracks = liked,
            recentlyPlayed = recent,
            mostPlayed = mostPlayed,
            trendingMusic = trending
        )
        assertTrue(state.quickPicks.isNotEmpty())
        assertTrue(state.videoPicks.isNotEmpty())
        assertTrue(state.smartMixes.any { it.id == "mix:your_vault" })
        assertTrue(state.smartMixes.any { it.id == "mix:heavy_rotation" })
        assertTrue(state.smartMixes.any { it.id == "mix:video_spotlight" })
        assertTrue(state.smartMixes.any { it.id == "mix:fresh_discoveries" })
        assertTrue(state.smartMixes.any { it.id.startsWith("mix:genre_") })

        val diversified = SmartMixGenerator.diversifyArtists(
            listOf(
                track("dddddddddd1", "One", "Same"),
                track("dddddddddd2", "Two", "Same"),
                track("dddddddddd3", "Three", "Other")
            )
        )
        assertEquals("Same", diversified.first().artist)
        assertEquals("Other", diversified[1].artist)
    }

    @Test
    fun vaultStatsCalculator_aggregatesDeduplicatedRoomVaultTracks() {
        val tracks = listOf(
            track("aaaaaaaaaaa", "A", "Alpha", liked = true, plays = 3, genre = "Pop", durationMs = 1000L),
            track("aaaaaaaaaaa", "A richer", "Alpha", liked = true, plays = 5, genre = "Pop", durationMs = 1200L),
            track("bbbbbbbbbbb", "B", "Beta", liked = false, plays = 2, genre = "Jazz", durationMs = 2000L),
            track("ccccccccccc", "C", "Alpha", liked = true, plays = 1, genre = "Pop", durationMs = 3000L)
        )
        val playlists = listOf(
            PlaylistSummary(id = 1L, name = "Night Drive", trackCount = 2),
            PlaylistSummary(id = 2L, name = "Focus", trackCount = 1)
        )
        val stats = VaultStatsCalculator.compute(vaultTracks = tracks, playlists = playlists)
        assertEquals(3, stats.totalVibes)
        assertEquals(2, stats.likedVibes)
        assertEquals(2, stats.playlistCount)
        assertEquals(8, stats.totalPlays)
        assertEquals(6200L, stats.totalDurationMs)
        assertEquals("Alpha", stats.topArtists.first().artist)
        assertEquals(2, stats.topArtists.first().trackCount)
        assertEquals("Pop", stats.topGenres.first().genre)

        val empty = VaultStatsCalculator.compute(vaultTracks = emptyList(), playlists = playlists)
        assertEquals(0, empty.totalVibes)
        assertEquals(2, empty.playlistCount)
    }

    @Test
    fun searchCache_normalizesKeysHonorsTtlAndEvictsLeastRecentlyUsed() {
        var now = 0L
        val cache = SearchCache(maxEntries = 2, ttlMs = 1_000L, clock = { now })
        val first = listOf(track("aaaaaaaaaaa", "A", "Alpha"))
        val second = listOf(track("bbbbbbbbbbb", "B", "Beta"))
        val third = listOf(track("ccccccccccc", "C", "Gamma"))

        cache.put("  Daft   Punk ", SearchFilter.ALL, first)
        assertEquals(first, cache.get("daft punk", SearchFilter.ALL))
        assertNull(cache.get("daft punk", SearchFilter.VIDEOS))
        assertEquals(1, cache.hits())
        assertEquals(1, cache.misses())

        cache.put("two", SearchFilter.ALL, second)
        assertEquals(first, cache.get("daft punk", SearchFilter.ALL))
        cache.put("three", SearchFilter.ALL, third)
        assertEquals(2, cache.size())
        assertNull(cache.get("two", SearchFilter.ALL))
        assertEquals(first, cache.get("daft punk", SearchFilter.ALL))
        assertEquals(third, cache.get("three", SearchFilter.ALL))

        now = 1_000L
        assertNotNull(cache.get("three", SearchFilter.ALL))
        now = 1_001L
        assertNull(cache.get("three", SearchFilter.ALL))

        cache.clear()
        assertEquals(0, cache.size())
        assertEquals(0.0, cache.hitRate())
    }

    @Test
    fun videoEnhancer_clampsPresetsAndEvaluatesReferencePixels() {
        val cinema = VideoEnhancer.configForPreset(VideoEnhancementPreset.CINEMA_HDR)
        assertEquals(VideoEnhancementPreset.CINEMA_HDR, cinema.preset)
        assertTrue(cinema.hdrBoost)
        assertTrue(VideoEnhancer.isEffectivelyActive(cinema, fullScreen = true))
        assertEquals("HDR", VideoEnhancer.badgeLabel(cinema, fullScreen = true))

        val clamped = VideoEnhancer.clamp(
            cinema.copy(
                preset = VideoEnhancementPreset.CUSTOM,
                sharpness = 4f,
                vibrance = -9f,
                oledBlackFloor = 1f
            )
        )
        assertEquals(VideoEnhancer.SHARPNESS_MAX, clamped.sharpness)
        assertEquals(VideoEnhancer.VIBRANCE_MIN, clamped.vibrance)
        assertEquals(VideoEnhancer.BLACK_FLOOR_MAX, clamped.oledBlackFloor)

        val identity = VideoEnhancer.evaluatePixelV2(0.4f, 0.5f, 0.6f, VideoEnhancementUniforms())
        assertEquals(3, identity.size)
        assertTrue(identity[0] in 0f..1f)
        assertTrue(identity[1] in 0f..1f)
        assertTrue(identity[2] in 0f..1f)

        val black = VideoEnhancer.evaluatePixelV2(0f, 0f, 0f, VideoEnhancer.buildUniforms(cinema, fullScreen = true))
        assertEquals(0f, black[0])
        assertEquals(0f, black[1])
        assertEquals(0f, black[2])

        assertEquals(
            com.vibevault.app.core.model.VideoEnhancementEngineTier.AGSL_SHADER,
            VideoEnhancer.resolveEngineTier(33)
        )
        assertEquals(
            com.vibevault.app.core.model.VideoEnhancementEngineTier.COLOR_MATRIX_FALLBACK,
            VideoEnhancer.resolveEngineTier(26)
        )
    }
}
