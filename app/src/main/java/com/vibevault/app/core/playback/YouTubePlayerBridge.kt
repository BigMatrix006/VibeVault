package com.vibevault.app.core.playback

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.vibevault.app.core.model.VideoQuality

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
    private val onErrorWithCode: ((PlayerConstants.PlayerError, String) -> Unit)? = null,
    private val onQualityChanged: ((VideoQuality) -> Unit)? = null
) {
    private var player: YouTubePlayer? = null
    private var pendingVideoId: String? = null
    private var pendingStartSeconds: Float = 0f
    private var currentVideoId: String? = null
    private var lastDurationMs: Long = 0L
    private var desiredPlaybackRate: PlayerConstants.PlaybackRate = PlayerConstants.PlaybackRate.RATE_1
    private var desiredQuality: VideoQuality = VideoQuality.AUTO
    private var qualityHintExecutor: ((String) -> Unit)? = null
    private var lastAppliedQualityHint: VideoQuality? = null

    val isReady: Boolean
        get() = player != null

    val listener = object : AbstractYouTubePlayerListener() {
        override fun onReady(youTubePlayer: YouTubePlayer) {
            player = youTubePlayer
            if (desiredPlaybackRate != PlayerConstants.PlaybackRate.RATE_1) {
                youTubePlayer.setPlaybackRate(desiredPlaybackRate)
            }
            reapplyPreferredQuality()
            pendingVideoId?.let { vid ->
                val startSec = pendingStartSeconds
                pendingVideoId = null
                pendingStartSeconds = 0f
                currentVideoId = vid
                youTubePlayer.loadVideo(vid, startSec)
                if (desiredPlaybackRate != PlayerConstants.PlaybackRate.RATE_1) {
                    youTubePlayer.setPlaybackRate(desiredPlaybackRate)
                }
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

        override fun onPlaybackQualityChange(
            youTubePlayer: YouTubePlayer,
            playbackQuality: PlayerConstants.PlaybackQuality
        ) {
            onQualityChanged?.invoke(videoQualityFor(playbackQuality))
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

    fun loadVideo(videoId: String, startPositionMs: Long = 0L) {
        currentVideoId = videoId
        val startSeconds = (startPositionMs.coerceAtLeast(0L) / 1000f)
        if (startPositionMs <= 0L) {
            lastDurationMs = 0L
        }
        val p = player
        if (p != null) {
            pendingVideoId = null
            pendingStartSeconds = 0f
            p.loadVideo(videoId, startSeconds)
            if (desiredPlaybackRate != PlayerConstants.PlaybackRate.RATE_1) {
                p.setPlaybackRate(desiredPlaybackRate)
            }
            reapplyPreferredQuality()
        } else {
            pendingVideoId = videoId
            pendingStartSeconds = startSeconds
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val rate = playbackRateForSpeed(speed)
        desiredPlaybackRate = rate
        player?.setPlaybackRate(rate)
    }

    /**
     * Registers (or clears, with null) the channel that runs official YouTube IFrame JavaScript in
     * the visible player's WebView. android-youtube-player 13.1.0 exposes no quality setter on
     * [YouTubePlayer], so the UI host supplies an evaluateJavascript channel. When attached, the
     * stored preference is applied immediately.
     */
    fun setQualityHintExecutor(executor: ((String) -> Unit)?) {
        qualityHintExecutor = executor
        lastAppliedQualityHint = null
        if (executor != null) {
            applyPreferredQualityHint()
        }
    }

    /**
     * Stores the user's preferred quality and sends it to YouTube as an official IFrame API hint
     * (player.setPlaybackQualityRange / player.setPlaybackQuality). YouTube treats quality as a
     * suggestion and may keep adapting to the connection; [onQualityChanged] reports what it
     * actually streams.
     */
    fun setPreferredQuality(quality: VideoQuality) {
        desiredQuality = quality
        applyPreferredQualityHint()
    }

    private fun reapplyPreferredQuality() {
        if (desiredQuality != VideoQuality.AUTO || lastAppliedQualityHint != null) {
            applyPreferredQualityHint()
        }
    }

    private fun applyPreferredQualityHint() {
        val executor = qualityHintExecutor ?: return
        if (player == null) return
        executor(qualityHintScript(desiredQuality))
        lastAppliedQualityHint = desiredQuality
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
        fun playbackRateForSpeed(speed: Float): PlayerConstants.PlaybackRate = when {
            speed <= 0.875f -> PlayerConstants.PlaybackRate.RATE_0_75
            speed <= 1.125f -> PlayerConstants.PlaybackRate.RATE_1
            speed <= 1.375f -> PlayerConstants.PlaybackRate.RATE_1_25
            else -> PlayerConstants.PlaybackRate.RATE_1_5
        }

        /** Maps the library's reported PlaybackQuality to VibeVault's [VideoQuality]. */
        fun videoQualityFor(quality: PlayerConstants.PlaybackQuality): VideoQuality = when (quality) {
            PlayerConstants.PlaybackQuality.HIGH_RES -> VideoQuality.HIGH_RES
            PlayerConstants.PlaybackQuality.HD1080 -> VideoQuality.HD1080
            PlayerConstants.PlaybackQuality.HD720 -> VideoQuality.HD720
            PlayerConstants.PlaybackQuality.LARGE -> VideoQuality.LARGE_480
            PlayerConstants.PlaybackQuality.MEDIUM -> VideoQuality.MEDIUM_360
            PlayerConstants.PlaybackQuality.SMALL -> VideoQuality.SMALL_240
            PlayerConstants.PlaybackQuality.DEFAULT,
            PlayerConstants.PlaybackQuality.UNKNOWN -> VideoQuality.AUTO
        }

        /**
         * Official YouTube IFrame Player API quality hint for the global player object created by
         * android-youtube-player's bundled page. Evaluates to "applied" or "unavailable".
         */
        fun qualityHintScript(quality: VideoQuality): String {
            val q = quality.iframeQuality
            val call = if (quality == VideoQuality.AUTO) {
                "if (typeof player.setPlaybackQualityRange === 'function') { player.setPlaybackQualityRange('default'); }\n" +
                    "if (typeof player.setPlaybackQuality === 'function') { player.setPlaybackQuality('default'); }"
            } else {
                "if (typeof player.setPlaybackQualityRange === 'function') { player.setPlaybackQualityRange('" + q + "', '" + q + "'); }\n" +
                    "if (typeof player.setPlaybackQuality === 'function') { player.setPlaybackQuality('" + q + "'); }"
            }
            return "(function(){try{" +
                "if(typeof player==='undefined'||!player){return 'unavailable';}" +
                call +
                "return 'applied';" +
                "}catch(e){return 'unavailable';}" +
                "})();"
        }

        fun isTransientError(error: PlayerConstants.PlayerError): Boolean = when (error) {
            PlayerConstants.PlayerError.HTML_5_PLAYER,
            PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER,
            PlayerConstants.PlayerError.UNKNOWN -> true
            else -> false
        }
    }
}
