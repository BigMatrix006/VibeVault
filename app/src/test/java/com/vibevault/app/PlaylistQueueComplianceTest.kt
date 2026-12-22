package com.vibevault.app

import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.feature.playlists.PlaylistQueueCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistQueueComplianceTest {

    private val ytTrack = Track("yt:1", TrackSource.YOUTUBE, "1", "Video Song", "Artist Y", hasVideo = true)
    private val audiusTrack = Track("audius:2", TrackSource.AUDIUS, "2", "Audio Song", "Artist A", hasVideo = false)
    private val audiusTrack2 = Track("audius:3", TrackSource.AUDIUS, "3", "Second Audio", "Artist B", hasVideo = false)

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
        val list = listOf(ytTrack, audiusTrack, audiusTrack2)
        val moved = PlaylistQueueCoordinator.reorderTracks(list, 0, 2)
        assertEquals(listOf("audius:2", "audius:3", "yt:1"), moved.map { it.id })

        val unchanged = PlaylistQueueCoordinator.reorderTracks(list, -1, 10)
        assertEquals(list, unchanged)
    }

    @Test
    fun filterNewTracksForPlaylist_deduplicatesExistingAndIncoming() {
        val filtered = PlaylistQueueCoordinator.filterNewTracksForPlaylist(
            existing = listOf(ytTrack),
            incoming = listOf(ytTrack, audiusTrack, audiusTrack, audiusTrack2)
        )
        assertEquals(listOf("audius:2", "audius:3"), filtered.map { it.id })
    }

    @Test
    fun planTransition_enforcesCompliantDualEngineHandoff() {
        // Audius -> YouTube must pause Audius Media3 and require visible YouTube IFrame surface
        val toYt = PlaylistQueueCoordinator.planTransition(audiusTrack, ytTrack)
        assertTrue(toYt.mustPauseOutgoing)
        assertTrue(toYt.requiresVisibleVideoSurface)
        assertFalse(toYt.supportsBackgroundAudio)

        // YouTube -> Audius must pause YouTube IFrame and enable background Media3 audio
        val toAudius = PlaylistQueueCoordinator.planTransition(ytTrack, audiusTrack)
        assertTrue(toAudius.mustPauseOutgoing)
        assertFalse(toAudius.requiresVisibleVideoSurface)
        assertTrue(toAudius.supportsBackgroundAudio)

        // Audius -> Audius stays on the same Media3 engine
        val sameEngine = PlaylistQueueCoordinator.planTransition(audiusTrack, audiusTrack2)
        assertFalse(sameEngine.mustPauseOutgoing)
        assertTrue(sameEngine.supportsBackgroundAudio)
    }
}
