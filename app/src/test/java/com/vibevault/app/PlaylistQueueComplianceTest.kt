package com.vibevault.app

import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.feature.playlists.PlaylistQueueCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistQueueComplianceTest {

    private val track1 = Track("yt:1", TrackSource.YOUTUBE, "1", "Video Song", "Artist Y", hasVideo = true)
    private val track2 = Track("yt:2", TrackSource.YOUTUBE, "2", "Second Song", "Artist A", hasVideo = true)
    private val track3 = Track("yt:3", TrackSource.YOUTUBE, "3", "Third Song", "Artist B", hasVideo = true)

    @Test
    fun validatePlaylistName_rejectsBlankAndOverlongNames() {
        assertTrue(PlaylistQueueCoordinator.validatePlaylistName("   ") is PlaylistQueueCoordinator.ValidationResult.Invalid)
        assertTrue(
            PlaylistQueueCoordinator.validatePlaylistName("A".repeat(61)) is PlaylistQueueCoordinator.ValidationResult.Invalid
        )
        val ok = PlaylistQueueCoordinator.validatePlaylistName("  Late   Night Vibes  ")
        assertEquals(PlaylistQueueCoordinator.ValidationResult.Valid("Late Night Vibes"), ok)
    }

    @Test
    fun reorderTracks_movesItemCleanlyAndIgnoresInvalidBounds() {
        val list = listOf(track1, track2, track3)
        val moved = PlaylistQueueCoordinator.reorderTracks(list, 0, 2)
        assertEquals(listOf("yt:2", "yt:3", "yt:1"), moved.map { it.id })

        val unchanged = PlaylistQueueCoordinator.reorderTracks(list, -1, 10)
        assertEquals(list, unchanged)
    }

    @Test
    fun filterNewTracksForPlaylist_deduplicatesExistingAndIncoming() {
        val filtered = PlaylistQueueCoordinator.filterNewTracksForPlaylist(
            existing = listOf(track1),
            incoming = listOf(track1, track2, track2, track3)
        )
        assertEquals(listOf("yt:2", "yt:3"), filtered.map { it.id })
    }

    @Test
    fun planTransition_enforcesVisibleYouTubeIframeSurface() {
        val next = PlaylistQueueCoordinator.planTransition(track1, track2)
        assertTrue(next.requiresVisibleVideoSurface)
        assertTrue(next.isTrackChange)

        val same = PlaylistQueueCoordinator.planTransition(track1, track1)
        assertTrue(same.requiresVisibleVideoSurface)
        assertFalse(same.isTrackChange)
    }
}
