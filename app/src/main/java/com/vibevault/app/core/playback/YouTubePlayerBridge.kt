package com.vibevault.app.core.playback

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener

/**
 * Play Store-compliant bridge to the official visible YouTube IFrame Player API
 * via pierfrancescosoffritti/android-youtube-player (13.1.0+ with app-package origin/Referer).
 *
 * Strictly enforces visible-only playback: if no visible YouTubePlayer surface is attached,
 * pending video loads wait until the visible surface is ready, and lifecycle pause stops playback.
 */
class YouTubePlayerBridge(
    private val onStateChanged: (isPlaying: Boolean, isBuffering: Boolean) -> Unit,
    private val onProgressChanged: (positionMs: Long, durationMs: Long) -> Unit,
    private val onTrackEnded: () -> Unit,
    private val onError: (String) -> Unit,
    private val onErrorWithCode: ((PlayerConstants.PlayerError, String) -> Unit)? = null
) {
    private var player: YouTubePlayer? = null
    private var pendingVideoId: String? = null
    private var currentVideoId: String? = null
    private var lastDurationMs: Long = 0L

    val isReady: Boolean
        get() = player != null

    val listener = object : AbstractYouTubePlayerListener() {
        override fun onReady(youTubePlayer: YouTubePlayer) {
            player = youTubePlayer
            pendingVideoId?.let { vid ->
                pendingVideoId = null
                currentVideoId = vid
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
            val friendly = when (error) {
                PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER ->
                    "This video's owner disabled embedded playback. Try Skip or Open in YouTube."
                PlayerConstants.PlayerError.VIDEO_NOT_FOUND ->
                    "This YouTube video is unavailable or was removed."
                PlayerConstants.PlayerError.INVALID_PARAMETER_IN_REQUEST ->
                    "Invalid YouTube video ID."
                PlayerConstants.PlayerError.HTML_5_PLAYER ->
                    "YouTube web player error — tap Retry to reload."
                PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER ->
                    "YouTube rejected the player Referer (Error 153) — tap Retry or Open in YouTube."
                else -> "YouTube playback error: ${error.name}"
            }
            onError(friendly)
            onErrorWithCode?.invoke(error, friendly)
        }
    }

    fun loadVideo(videoId: String) {
        currentVideoId = videoId
        lastDurationMs = 0L
        val p = player
        if (p != null) {
            pendingVideoId = null
            p.loadVideo(videoId, 0f)
        } else {
            pendingVideoId = videoId
        }
    }

    fun play() {
        val p = player
        if (p != null) {
            p.play()
        } else {
            currentVideoId?.let { pendingVideoId = it }
        }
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
        // Preserve currentVideoId as pending so a re-attached visible surface resumes cleanly
        if (pendingVideoId == null && currentVideoId != null) {
            pendingVideoId = currentVideoId
        }
    }

    companion object {
        fun isTransientError(error: PlayerConstants.PlayerError): Boolean = when (error) {
            PlayerConstants.PlayerError.HTML_5_PLAYER,
            PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER,
            PlayerConstants.PlayerError.UNKNOWN -> true
            else -> false
        }
    }
}
