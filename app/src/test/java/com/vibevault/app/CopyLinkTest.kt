package com.vibevault.app

import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CopyLinkTest {

    private fun track(source: TrackSource, externalId: String) = Track(
        id = Track.canonicalId(source, externalId),
        source = source,
        externalId = externalId,
        title = "Track",
        artist = "Artist"
    )

    @Test
    fun youtubeTrack_returnsCanonicalWatchUrl() {
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            track(TrackSource.YOUTUBE, "dQw4w9WgXcQ").shareableUrl()
        )
        // IDs may contain '-' and '_' and surrounding whitespace is ignored.
        assertEquals(
            "https://www.youtube.com/watch?v=a_B-c1234Zz",
            track(TrackSource.YOUTUBE, " a_B-c1234Zz ").shareableUrl()
        )
    }

    @Test
    fun offlineTracks_haveNoShareableUrl() {
        assertNull(track(TrackSource.OFFLINE_AUDIO, "/data/user/0/com.vibevault.app/files/offline_media/a.mp3").shareableUrl())
        assertNull(track(TrackSource.OFFLINE_VIDEO, "/data/user/0/com.vibevault.app/files/offline_media/b.mp4").shareableUrl())
        // Even an offline file whose path happens to look like an ID is never shareable.
        assertNull(track(TrackSource.OFFLINE_AUDIO, "dQw4w9WgXcQ").shareableUrl())
    }

    @Test
    fun youtubeTrack_withInvalidVideoId_hasNoShareableUrl() {
        assertNull(track(TrackSource.YOUTUBE, "").shareableUrl())
        assertNull(track(TrackSource.YOUTUBE, "short").shareableUrl())
        assertNull(track(TrackSource.YOUTUBE, "bad id!1234").shareableUrl())
        assertNull(track(TrackSource.YOUTUBE, "waytoolongvideoid").shareableUrl())
    }

    @Test
    fun playerCopyLinkControls_areWiredRareMaterialsAndGatedOnShareableUrl() {
        val root = File("src/main").takeIf { it.exists() } ?: File("app/src/main")
        val components = File(root, "java/com/vibevault/app/ui/components/PlayerComponents.kt").readText()
        val sheets = File(root, "java/com/vibevault/app/ui/components/PlayerSheets.kt").readText()
        val app = File(root, "java/com/vibevault/app/ui/VibeVaultApp.kt").readText()

        assertTrue(components.contains("ClipData.newPlainText(\"VibeVault Track Link\", url)"))
        assertTrue(components.contains("contentDescription = \"Copy link\""))
        assertTrue(components.contains("text = \"Link copied\""))
        assertTrue(components.contains("Icons.Rounded.ContentCopy"))
        val nowPlaying = components.substringAfter("private fun FullScreenNowPlaying(")
            .substringBefore("private fun PlaybackErrorRecoveryCard(")
        assertTrue(nowPlaying.contains("if (shareableUrl != null) {"))
        assertTrue(nowPlaying.contains("CopyLinkIconButton("))
        val overlay = components.substringAfter("private fun FullScreenVideoOverlay(")
        assertTrue("Copy Link must always be in the top bar for shareable tracks (portrait + landscape)",
            overlay.contains("if (shareableUrl != null) {"))
        assertFalse("No width gate may hide Copy Link in portrait", overlay.contains("topBarHasRoomForCopyLink"))
        assertFalse(components.contains("TOP_BAR_COPY_LINK_MIN_WIDTH"))
        assertTrue(overlay.contains("Arrangement.spacedBy(6.dp)"))
        assertTrue(components.contains("// Top gradient bar"))
        assertTrue(components.contains("// Bottom gradient bar"))

        assertTrue(sheets.contains("copyLinkUrl: String? = null"))
        assertTrue(sheets.contains("if (copyLinkUrl != null) {"))
        assertTrue(sheets.contains("ClipData.newPlainText(\"VibeVault Track Link\", copyLinkUrl)"))
        assertTrue(sheets.contains("\"Copy Link\""))
        assertTrue(app.contains("copyLinkUrl = currentTrack?.shareableUrl()"))

        for (src in listOf(components, sheets)) {
            assertTrue(src.contains("VibeColors.OnyxDeep"))
            assertTrue(src.contains("VibeBrushes.brushedPlatinumBorder"))
            assertTrue(src.contains("VibeBrushes.motherOfPearlInlay"))
            assertTrue(src.contains("VibeColors.SmokedGlass"))
        }
        assertFalse(components.contains("AnimatedVisibility"))
    }
}
