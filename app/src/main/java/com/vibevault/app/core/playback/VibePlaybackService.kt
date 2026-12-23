package com.vibevault.app.core.playback

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.vibevault.app.VibeVaultApplication

/**
 * Foreground [MediaSessionService] that keeps VibeVault playback controllable from the system
 * media notification, lock screen, Bluetooth, and other Media3 controllers while the UI is backgrounded.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class VibePlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var player: PlaybackControllerMedia3Player? = null

    override fun onCreate() {
        super.onCreate()
        val playbackController = (application as VibeVaultApplication).container.playbackController
        val media3Player = PlaybackControllerMedia3Player(playbackController, Looper.getMainLooper())
        player = media3Player
        mediaSession = MediaSession.Builder(this, media3Player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    companion object {
        fun ensureStarted(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, VibePlaybackService::class.java)
            appContext.startService(intent)
        }
    }
}
