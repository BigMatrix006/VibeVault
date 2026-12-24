package com.vibevault.app

import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.playback.PlaybackControllerMedia3Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Media3 session service wiring, manifest registration, and player-adapter contracts. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class VibePlaybackServiceTest {

    private val root: File = listOf(File("."), File("..")).first {
        File(it, "app/src/main/AndroidManifest.xml").isFile ||
            (File(it, "src/main/AndroidManifest.xml").isFile && File(it, "build.gradle.kts").isFile)
    }.let { if (File(it, "app/src/main/AndroidManifest.xml").isFile) File(it, "app") else it }

    private val main = File(root, "src/main")

    private fun src(relative: String): String =
        File(main, "java/com/vibevault/app/" + relative).readText()

    @Test
    fun service_extendsMediaSessionServiceAndOwnsMediaSession() {
        val service = src("core/playback/VibePlaybackService.kt")
        assertTrue(service.contains("class VibePlaybackService : MediaSessionService()"))
        assertTrue(service.contains("MediaSession.Builder(this, media3Player).build()"))
        assertTrue(service.contains("override fun onGetSession"))
        assertTrue(service.contains("PlaybackControllerMedia3Player"))
        assertTrue(service.contains("(application as VibeVaultApplication).container.playbackController"))
        assertTrue(service.contains("fun ensureStarted(context: Context)"))
        assertFalse(service.contains("TODO"))
        assertFalse(service.contains("NotImplementedError"))
    }

    @Test
    fun playerAdapter_isSimpleBasePlayerWiredToPlaybackController() {
        val player = src("core/playback/PlaybackControllerMedia3Player.kt")
        assertTrue(player.contains("class PlaybackControllerMedia3Player"))
        assertTrue(player.contains("SimpleBasePlayer"))
        assertTrue(player.contains("private val playbackController: PlaybackController"))
        assertTrue(player.contains("playbackController.togglePlayPause()"))
        assertTrue(player.contains("playbackController.seekTo"))
        assertTrue(player.contains("playbackController.skipNext()"))
        assertTrue(player.contains("playbackController.skipPrevious()"))
        assertTrue(player.contains("playbackController.playQueueIndex"))
        assertTrue(player.contains("invalidateState()"))
        assertTrue(player.contains("override fun getState()"))
        assertTrue(player.contains("handleSetPlayWhenReady"))
        assertTrue(player.contains("handleSeek"))
    }

    @Test
    fun vibeVaultApp_startsServiceAndConnectsMediaController() {
        val app = src("ui/VibeVaultApp.kt")
        assertTrue(app.contains("VibePlaybackService.ensureStarted"))
        assertTrue(app.contains("MediaController.Builder"))
        assertTrue(app.contains("SessionToken"))
        assertTrue(app.contains("VibePlaybackService::class.java"))
        assertTrue(app.contains("MediaController.releaseFuture"))
    }

    @Test
    fun manifest_registersMediaPlaybackForegroundService() {
        val manifest = File(main, "AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:name=\".core.playback.VibePlaybackService\""))
        assertTrue(manifest.contains("android:foregroundServiceType=\"mediaPlayback\""))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE"))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK"))
        assertTrue(manifest.contains("androidx.media3.session.MediaSessionService"))
        assertFalse(manifest.contains("supportsPictureInPicture"))
    }

    @Test
    fun gradle_pinsMedia3CommonAndSession151() {
        val appGradle = File(root, "build.gradle.kts").readText()
        val catalog = File(root.canonicalFile.parentFile, "gradle/libs.versions.toml").readText()
        assertTrue(appGradle.contains("libs.androidx.media3.common"))
        assertTrue(appGradle.contains("libs.androidx.media3.session"))
        assertTrue(catalog.contains("media3 = \"1.5.1\""))
        assertTrue(catalog.contains("media3-common"))
        assertTrue(catalog.contains("media3-session"))
    }

    @Test
    fun repeatModeMapping_roundTripsAppAndMedia3Values() {
        assertEquals(
            androidx.media3.common.Player.REPEAT_MODE_OFF,
            with(PlaybackControllerMedia3Player) { RepeatMode.OFF.toMedia3RepeatMode() }
        )
        assertEquals(
            androidx.media3.common.Player.REPEAT_MODE_ALL,
            with(PlaybackControllerMedia3Player) { RepeatMode.ALL.toMedia3RepeatMode() }
        )
        assertEquals(
            androidx.media3.common.Player.REPEAT_MODE_ONE,
            with(PlaybackControllerMedia3Player) { RepeatMode.ONE.toMedia3RepeatMode() }
        )
        assertEquals(
            RepeatMode.OFF,
            with(PlaybackControllerMedia3Player) { androidx.media3.common.Player.REPEAT_MODE_OFF.toAppRepeatMode() }
        )
        assertEquals(
            RepeatMode.ALL,
            with(PlaybackControllerMedia3Player) { androidx.media3.common.Player.REPEAT_MODE_ALL.toAppRepeatMode() }
        )
        assertEquals(
            RepeatMode.ONE,
            with(PlaybackControllerMedia3Player) { androidx.media3.common.Player.REPEAT_MODE_ONE.toAppRepeatMode() }
        )
    }
}
