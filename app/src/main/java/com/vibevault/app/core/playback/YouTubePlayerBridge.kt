package com.vibevault.app.core.playback

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener

/**
 * Play Store-compliant bridge to the official visible YouTube IFrame Player API
 * via pierfrancescosoffritti/android-youtube-player.
 *
 * Strictly enforces visible-only playback: if no visible YouTubePlayer surface is attached,
 * pending video loads wait until the visible surface is ready, and lifecycle pause stops playback.
 */
class YouTubePlayerBridge(
    private val onStateChanged: (isPlaying: Boolean, isBuffering: Boolean) -> Unit,
    private val onProgressChanged: (positionMs: Long, durationMs: Long) -> Unit,
    private val onTrackEnded: () -> Unit,
    private val onError: (String) -> Unit
) {
    private var player: YouTubePlayer? = null
    private var pendingVideoId: String? = null
    private var lastDurationMs: Long = 0L

    val listener = object : AbstractYouTubePlayerListener() {
        override fun onReady(youTubePlayer: YouTubePlayer) {
            player = youTubePlayer
            pendingVideoId?.let { vid ->
                pendingVideoId = null
                youTubePlayer.loadVideo(vid, 0f)
            }
        }

        override fun onStateChange(
            youTubePlayer: YouTubePlayer,
            state: PlayerConstants.PlayerState
        ) {
            when (state) {
                PlayerConstants.PlayerState.PLAYING -> onStateChanged(true, false)
                PlayerConstants.PlayerState.BUFFERING -> onStateChanged(false, true)
                PlayerConstants.PlayerState.PAUSED,
                PlayerConstants.PlayerState.UNSTARTED,
                PlayerConstants.PlayerState.VIDEO_CUED -> onStateChanged(false, false)
                PlayerConstants.PlayerState.ENDED -> {
                    onStateChanged(false, false)
                    onTrackEnded()
                }
                else -> Unit
            }
        }

        override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
            onProgressChanged((second * 1000f).toLong(), lastDurationMs)
        }

        override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) {
            lastDurationMs = (duration * 1000f).toLong()
        }

        override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
            onError("YouTube playback error: ${error.name}")
        }
    }

    fun loadVideo(videoId: String) {
        val p = player
        if (p != null) {
            p.loadVideo(videoId, 0f)
        } else {
            pendingVideoId = videoId
        }
    }

    fun play() {
        player?.play()
    }

    fun pause() {
        player?.pause()
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs / 1000f)
    }

    fun detach() {
        player?.pause()
        player = null
    }
}
