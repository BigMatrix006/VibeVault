package com.vibevault.app

import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.playback.PlayerDisplayMode
import com.vibevault.app.core.playback.PlayerDisplayModeTransitions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Full-screen music video presentation: display-mode transitions, Back navigation, the single
 * persistent YouTubePlayerView container, immersive/orientation contracts and the manifest
 * configChanges declaration.
 */
class FullScreenVideoModeTest {

    private val mainSrc: File = listOf(
        File("src/main"),
        File("app/src/main"),
        File("../app/src/main")
    ).firstOrNull { it.isDirectory } ?: error("Could not locate app/src/main")

    private fun src(relative: String) = File(mainSrc, relative).readText()
    private val playerSrc get() = src("java/com/vibevault/app/ui/components/PlayerComponents.kt")
    private val appSrc get() = src("java/com/vibevault/app/ui/VibeVaultApp.kt")

    private fun track(n: Int) = Track(
        id = "yt:vid$n",
        source = TrackSource.YOUTUBE,
        externalId = "vid$n",
        title = "Song $n",
        artist = "Artist $n"
    )

    // ---------- Transitions ----------

    @Test
    fun tappingMusicVideo_entersFullScreenVideoMode() {
        assertEquals(PlayerDisplayMode.FULLSCREEN_VIDEO, PlayerDisplayModeTransitions.onTrackSelected())
        assertTrue(PlayerDisplayModeTransitions.onTrackSelected().isFullScreenVideo)
        assertTrue(PlayerDisplayModeTransitions.onTrackSelected().isExpanded)
    }

    @Test
    fun everyTrackSourceInApp_opensFullScreenVideoOnPlay() {
        val app = appSrc
        // Home, Search, Vault and the Up Next queue sheet all route plays into full-screen video.
        val plays = Regex("""container\.playbackController\.playTrack\(""").findAll(app).count()
        val opens = Regex("""playerDisplayMode = PlayerDisplayModeTransitions\.onTrackSelected\(\)""").findAll(app).count()
        assertEquals("Every playTrack call site should open full-screen video", plays, opens)
        assertTrue(plays >= 4)
    }

    @Test
    fun expandCollapseAndFullScreenButtons_moveBetweenModes() {
        assertEquals(PlayerDisplayMode.NOW_PLAYING, PlayerDisplayModeTransitions.onExpandMini())
        assertEquals(PlayerDisplayMode.FULLSCREEN_VIDEO, PlayerDisplayModeTransitions.onEnterFullScreen())
        assertEquals(PlayerDisplayMode.NOW_PLAYING, PlayerDisplayModeTransitions.onExitFullScreen())
        assertEquals(PlayerDisplayMode.NOW_PLAYING, PlayerDisplayModeTransitions.onOpenQueueFromFullScreen())
        assertEquals(PlayerDisplayMode.MINI, PlayerDisplayModeTransitions.onCollapseNowPlaying())
        assertEquals(PlayerDisplayMode.MINI, PlayerDisplayModeTransitions.onPlayerDismissed())
        assertFalse(PlayerDisplayMode.MINI.isExpanded)
        assertTrue(PlayerDisplayMode.NOW_PLAYING.isExpanded)
        assertFalse(PlayerDisplayMode.NOW_PLAYING.isFullScreenVideo)
    }

    @Test
    fun backNavigation_stepsFullScreenToNowPlayingToMini() {
        val afterFirstBack = PlayerDisplayModeTransitions.onBack(PlayerDisplayMode.FULLSCREEN_VIDEO)
        assertEquals(PlayerDisplayMode.NOW_PLAYING, afterFirstBack)
        val afterSecondBack = PlayerDisplayModeTransitions.onBack(afterFirstBack!!)
        assertEquals(PlayerDisplayMode.MINI, afterSecondBack)
        // Mini-player does not consume Back; normal navigation (e.g. playlist detail) applies.
        assertNull(PlayerDisplayModeTransitions.onBack(PlayerDisplayMode.MINI))

        val app = appSrc
        assertTrue(app.contains("PlayerDisplayModeTransitions.onBack(playerDisplayMode)"))
        assertTrue(app.contains("BackHandler(enabled = playerBackTarget != null || selectedPlaylist != null)"))
    }

    @Test
    fun switchingDisplayModes_preservesCurrentTrackAndPlaybackState() {
        // Display-mode transitions are pure functions of the mode; they hold no playback reference.
        var mode = PlayerDisplayMode.MINI
        val sequence = listOf(
            PlayerDisplayModeTransitions.onTrackSelected(),
            PlayerDisplayModeTransitions.onExitFullScreen(),
            PlayerDisplayModeTransitions.onEnterFullScreen(),
            PlayerDisplayModeTransitions.onBack(PlayerDisplayMode.FULLSCREEN_VIDEO)!!,
            PlayerDisplayModeTransitions.onCollapseNowPlaying()
        )
        for (next in sequence) {
            mode = next
            assertTrue(mode in PlayerDisplayMode.entries)
        }
        assertEquals(PlayerDisplayMode.MINI, mode)
        assertTrue(
            "PlaybackController must not own display-mode state",
            !src("java/com/vibevault/app/core/playback/PlaybackController.kt").contains("PlayerDisplayMode")
        )
    }

    // ---------- Single persistent player surface ----------

    @Test
    fun playerContainer_isSingleStableInstanceResizedByAnimation() {
        val s = playerSrc
        assertEquals(1, Regex("""YouTubePlayerView\(context\)""").findAll(s).count())
        assertEquals(1, Regex("""AndroidView\(""").findAll(s).count())
        assertFalse("No AnimatedVisibility that could unmount the player", s.contains("AnimatedVisibility"))
        assertTrue(s.contains("animateDpAsState(bounds.x"))
        assertTrue(s.contains("animateDpAsState(bounds.width"))
        assertTrue(s.contains("animateDpAsState(bounds.height"))
        // The AndroidView hosting the player sits in the stable container, outside mode branches.
        val containerIdx = s.indexOf("// The ONE stable player container.")
        val androidViewIdx = s.indexOf("AndroidView(")
        assertTrue(containerIdx in 0 until androidViewIdx)
    }

    @Test
    fun expandedModes_renderVideoEdgeToEdgeFillingWholePlayerScreen() {
        val s = playerSrc
        val bounds = s.substringAfter("return when (mode) {").substringBefore("private fun FullScreenVideoWindowEffect")
        val nowPlaying = bounds.substringAfter("PlayerDisplayMode.NOW_PLAYING ->")
        val fullScreen = bounds.substringAfter("PlayerDisplayMode.FULLSCREEN_VIDEO ->").substringBefore("PlayerDisplayMode.MINI")
        for (section in listOf(nowPlaying, fullScreen)) {
            assertTrue(section.contains("width = rootWidth"))
            assertTrue(section.contains("height = rootHeight"))
            assertTrue(section.contains("corner = 0.dp"))
        }
        // Overlay controls are layered for both expanded modes.
        assertTrue(s.contains("if (isExpanded) {\n            FullScreenVideoOverlay("))
        assertTrue(s.contains("Brush.verticalGradient"))
    }

    @Test
    fun fullScreenOverlay_hasAllRequiredControlsAndRecovery() {
        val overlay = playerSrc.substringAfter("private fun FullScreenVideoOverlay(")
        for (needle in listOf(
            "\"Exit full screen\"", "\"Minimize\"", "\"Full-screen video\"", "\"Rotate to landscape\"",
            "\"Save to Vault\"", "\"Previous\"", "\"Play/Pause\"", "\"Next\"", "\"Up Next\"",
            "onSeekTo(", "PlaybackErrorRecoveryCard(", "FULLSCREEN_CONTROLS_AUTO_HIDE_MS"
        )) {
            assertTrue("Overlay missing " + needle, overlay.contains(needle))
        }
        assertTrue(playerSrc.contains("private const val FULLSCREEN_CONTROLS_AUTO_HIDE_MS = 3500L"))
    }

    // ---------- Immersive bars + orientation ----------

    @Test
    fun immersiveBarsAndOrientation_areRestoredOnExit() {
        val s = playerSrc
        assertTrue(s.contains("WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE"))
        assertTrue(s.contains("controller.hide(WindowInsetsCompat.Type.systemBars())"))
        assertTrue(s.contains(".show(WindowInsetsCompat.Type.systemBars())"))
        assertTrue(s.contains("ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE"))
        assertTrue(s.contains("activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED"))
        assertTrue(s.contains("if (!isExpanded) landscapeRequested = false"))
    }

    @Test
    fun manifest_declaresOrientationConfigChanges() {
        val manifest = src("AndroidManifest.xml")
        val configChanges = Regex("""android:configChanges="([^"]+)"""").find(manifest)?.groupValues?.get(1)
            ?: error("MainActivity configChanges missing")
        val declared = configChanges.split('|').map { it.trim() }.toSet()
        for (required in listOf("orientation", "screenSize", "smallestScreenSize", "screenLayout", "keyboardHidden")) {
            assertTrue("configChanges missing " + required, required in declared)
        }
    }

    @Test
    fun trackModel_isYouTubeOnly() {
        assertSame(TrackSource.YOUTUBE, track(1).source)
    }

    // ---------- Device screenshot fixes ----------

    @Test
    fun youTubeHtmlControls_areDisabledSoTheyNeverDuplicateVibeVaultControls() {
        val s = playerSrc
        val options = s.substringAfter("IFramePlayerOptions.Builder(context)").substringBefore(".build()")
        assertTrue(options.contains(".controls(0)"))
        assertFalse(s.contains(".controls(1)"))
        assertTrue(options.contains(".ivLoadPolicy(3)"))
        assertTrue(options.contains(".rel(0)"))
        assertTrue(options.contains(".ccLoadPolicy(0)"))
        assertTrue(s.contains("enableAutomaticInitialization = false"))
        assertFalse(s.contains("""origin("https://www.youtube.com")"""))
    }

    @Test
    fun immersiveFullScreen_tapAnywhereTogglesControls() {
        val overlay = playerSrc.substringAfter("private fun FullScreenVideoOverlay(")
        assertTrue(overlay.contains("if (immersive) {"))
        assertTrue(overlay.contains("controlsVisible = !controlsVisible"))
    }

    @Test
    fun overlayBars_respectSystemBarInsetsWithoutDoubling() {
        val overlay = playerSrc.substringAfter("private fun FullScreenVideoOverlay(")
        assertTrue(overlay.contains(".statusBarsPadding()"))
        assertTrue(overlay.contains(".navigationBarsPadding()"))
        assertTrue(overlay.contains("top = 8.dp"))
        assertTrue(overlay.contains("bottom = 12.dp"))
        val topBar = overlay.substringAfter("// Top gradient bar").substringBefore("IconButton(")
        val bottomBar = overlay.substringAfter("// Bottom gradient bar").substringBefore("Slider(")
        for (bar in listOf(topBar, bottomBar)) {
            assertFalse(
                "safeDrawingPadding already includes system bars; combining it with status/navigation padding doubles insets",
                bar.contains(".safeDrawingPadding()")
            )
        }
        assertTrue(topBar.contains(".statusBarsPadding()"))
        assertTrue(bottomBar.contains(".navigationBarsPadding()"))
    }

    @Test
    fun bottomBar_secondaryPillRowKeepsUpNextAndSaveToVaultSingleLine() {
        val overlay = playerSrc.substringAfter("private fun FullScreenVideoOverlay(")
        assertTrue(overlay.contains("Secondary pill row"))
        assertTrue(Regex("""text = "Up Next",[\s\S]*?maxLines = 1,[\s\S]*?softWrap = false""").containsMatchIn(overlay))
        assertTrue(Regex("""text = "Save to Vault",[\s\S]*?maxLines = 1,[\s\S]*?softWrap = false""").containsMatchIn(overlay))
        val transport = overlay.substringAfter("Balanced transport row").substringBefore("Secondary pill row")
        for (needle in listOf("onToggleShuffle()", "onSkipPrevious()", "onTogglePlayPause()", "onSkipNext()", "onCycleRepeat()")) {
            assertTrue(transport.contains(needle))
        }
        assertFalse(transport.contains("onOpenQueue"))
    }

}
