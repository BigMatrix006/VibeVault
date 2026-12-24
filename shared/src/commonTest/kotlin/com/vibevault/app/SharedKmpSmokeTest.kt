package com.vibevault.app

import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.playback.PlayerDisplayMode
import com.vibevault.app.feature.playlists.PlaylistQueueCoordinator
import com.vibevault.app.ios.FeaturedCatalog
import com.vibevault.app.ios.VibeVaultStore
import com.vibevault.app.ios.YoutubeApiParser
import com.vibevault.app.ios.YoutubeLinkParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedKmpSmokeTest {

    @Test
    fun youtubeLinkParser_extractsIdsFromWatchShareAndBareIds() {
        assertEquals("dQw4w9WgXcQ", YoutubeLinkParser.videoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YoutubeLinkParser.videoId("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YoutubeLinkParser.videoId("https://music.youtube.com/watch?v=dQw4w9WgXcQ&feature=share"))
        assertEquals("dQw4w9WgXcQ", YoutubeLinkParser.videoId("dQw4w9WgXcQ"))
        assertNull(YoutubeLinkParser.videoId("not a link"))
        assertEquals(
            "https://www.youtube.com/embed/dQw4w9WgXcQ?playsinline=1&rel=0&modestbranding=1&autoplay=1",
            YoutubeLinkParser.embedUrl("dQw4w9WgXcQ", autoplay = true)
        )
    }

    @Test
    fun youtubeApiParser_readsTrendingSearchAndOEmbed() {
        val trending = YoutubeApiParser.parseTrending(
            """
            {"items":[{"id":"dQw4w9WgXcQ","snippet":{"title":"Never Gonna Give You Up","channelTitle":"Rick Astley","thumbnails":{"high":{"url":"https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"}}},"contentDetails":{"duration":"PT3M33S"},"status":{"embeddable":true}}]}
            """.trimIndent()
        )
        assertEquals(1, trending.size)
        assertEquals("Never Gonna Give You Up", trending.first().title)
        assertEquals(213_000L, trending.first().durationMs)

        val search = YoutubeApiParser.parseSearch(
            """
            {"items":[{"id":{"videoId":"kJQP7kiw5Fk"},"snippet":{"title":"Despacito","channelTitle":"Luis Fonsi","thumbnails":{"medium":{"url":"https://i.ytimg.com/vi/kJQP7kiw5Fk/mqdefault.jpg"}}}}]}
            """.trimIndent()
        )
        assertEquals("kJQP7kiw5Fk", search.first().externalId)

        val oembed = YoutubeApiParser.parseOEmbed(
            """{"title":"Bohemian Rhapsody","author_name":"Queen Official","thumbnail_url":"https://i.ytimg.com/vi/fJ9rUzIMcZQ/hqdefault.jpg"}""",
            "fJ9rUzIMcZQ"
        )
        assertNotNull(oembed)
        assertEquals("Queen Official", oembed.artist)
        assertEquals(213_000L, YoutubeApiParser.parseIso8601DurationMs("PT3M33S"))
    }

    @Test
    fun store_playsLikesSearchesAndPersistsLibrary() {
        var now = 1_700_000_000_000L
        val store = VibeVaultStore(clock = { now })
        val track = FeaturedCatalog.tracks.first()
        store.play(track, FeaturedCatalog.tracks)
        var snap = store.snapshot()
        assertEquals(track.id, snap.playback.currentTrack?.id)
        assertTrue(snap.playback.isPlaying)
        assertEquals(PlayerDisplayMode.FULLSCREEN_VIDEO, snap.playerDisplayMode)
        assertEquals(FeaturedCatalog.tracks.size, snap.queue.items.size)

        store.toggleLike(track)
        assertTrue(store.isLiked(track.id))
        store.collapsePlayer()
        store.expandPlayer()
        assertEquals(PlayerDisplayMode.NOW_PLAYING, store.snapshot().playerDisplayMode)

        store.setSearchQuery("Queen")
        val local = store.searchLocal("Queen")
        assertTrue(local.any { it.artist.contains("Queen") })
        store.applySearchResults(local)
        store.setSearchFilter(SearchFilter.VIDEOS)
        assertTrue(store.snapshot().search.results.isNotEmpty())

        assertNull(store.createPlaylist("Night Drive"))
        val playlistId = store.snapshot().playlists.first().id
        assertTrue(store.addTrackToPlaylist(playlistId, track))
        store.playPlaylist(playlistId)
        assertEquals(track.id, store.snapshot().playback.currentTrack?.id)

        store.cycleRepeat()
        assertEquals(RepeatMode.ALL, store.snapshot().playback.repeatMode)
        store.skipNext()
        store.togglePlayPause()
        assertFalse(store.snapshot().playback.isPlaying)

        val json = store.exportLibraryJson()
        val restored = VibeVaultStore(clock = { now + 1 })
        restored.importLibraryJson(json)
        assertTrue(restored.isLiked(track.id))
        assertEquals("Night Drive", restored.snapshot().playlists.first().name)
        assertEquals(1, restored.snapshot().playlists.first().trackCount)

        val valid = PlaylistQueueCoordinator.validatePlaylistName("  Night   Drive  ")
        assertTrue(valid is PlaylistQueueCoordinator.ValidationResult.Valid)
        assertEquals("yt:dQw4w9WgXcQ", Track.canonicalId("dQw4w9WgXcQ"))
        now += 5
    }
}
