package com.vibevault.app.core.playback

import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.view.Surface
import android.view.TextureView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * Abstraction over Android's native MediaPlayer so hybrid YouTube + Offline queue switching,
 * seek, playback speed, and sleep timer logic can be thoroughly verified in JVM unit tests.
 */
interface OfflineMediaEngine {
    interface Listener {
        fun onPrepared(durationMs: Long, videoWidth: Int, videoHeight: Int)
        fun onStateChanged(isPlaying: Boolean, isBuffering: Boolean)
        fun onProgress(positionMs: Long, durationMs: Long)
        fun onVideoSizeChanged(width: Int, height: Int)
        fun onCompleted()
        fun onError(message: String)
    }

    var listener: Listener?
    val isPlaying: Boolean
    val currentPositionMs: Long
    val durationMs: Long

    fun loadFile(filePath: String, isVideo: Boolean, startPositionMs: Long = 0L)
    fun play()
    fun pause()
    fun stop()
    fun seekTo(positionMs: Long)
    fun setPlaybackSpeed(speed: Float)
    fun attachTextureView(textureView: TextureView?)
    fun release()

    /** Audio session of the app-owned MediaPlayer (0 when none is loaded). Never the global mix. */
    val audioSessionId: Int get() = 0
}

/**
 * Native Android MediaPlayer + TextureView engine for offline MP3 and MP4 playback.
 * Zero external dependencies, hardware-accelerated video rendering, and API 26+ PlaybackParams speed parity.
 */
class AndroidMediaPlayerEngine : OfflineMediaEngine {
    override var listener: OfflineMediaEngine.Listener? = null

    private var player: MediaPlayer? = null
    private var prepared: Boolean = false
    private var desiredSpeed: Float = 1.0f
    private var pendingSeekMs: Long = 0L
    private var currentIsVideo: Boolean = false
    private var attachedTextureView: TextureView? = null
    private var currentSurface: Surface? = null

    override val isPlaying: Boolean
        get() = runCatching { prepared && player?.isPlaying == true }.getOrDefault(false)

    override val currentPositionMs: Long
        get() = runCatching { if (prepared) (player?.currentPosition?.toLong() ?: 0L) else 0L }.getOrDefault(0L)

    override val durationMs: Long
        get() = runCatching { if (prepared) (player?.duration?.toLong() ?: 0L) else 0L }.getOrDefault(0L)

    override val audioSessionId: Int
        get() = runCatching { if (prepared) (player?.audioSessionId ?: 0) else 0 }.getOrDefault(0)

    private val surfaceListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            bindSurface(surface)
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
            // Layout scaling is handled by the Compose container and fillScale.
        }

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
            clearSurface()
            return true
        }

        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
            // No per-frame CPU work; GPU compositor handles VideoEnhancer effects directly.
        }
    }

    override fun attachTextureView(textureView: TextureView?) {
        if (attachedTextureView === textureView) {
            if (textureView != null && textureView.isAvailable) {
                textureView.surfaceTexture?.let { bindSurface(it) }
            }
            return
        }
        attachedTextureView?.surfaceTextureListener = null
        clearSurface()
        attachedTextureView = textureView
        if (textureView != null) {
            textureView.surfaceTextureListener = surfaceListener
            if (textureView.isAvailable) {
                textureView.surfaceTexture?.let { bindSurface(it) }
            }
        }
    }

    override fun loadFile(filePath: String, isVideo: Boolean, startPositionMs: Long) {
        stopInternal()
        currentIsVideo = isVideo
        pendingSeekMs = startPositionMs.coerceAtLeast(0L)
        val file = File(filePath)
        if (!file.exists() || !file.canRead()) {
            listener?.onError("Offline media file not found. It may have been removed.")
            return
        }

        listener?.onStateChanged(isPlaying = false, isBuffering = true)
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(
                            if (isVideo) AudioAttributes.CONTENT_TYPE_MOVIE
                            else AudioAttributes.CONTENT_TYPE_MUSIC
                        )
                        .build()
                )
                setDataSource(file.absolutePath)
                if (isVideo) {
                    currentSurface?.let { setSurface(it) }
                        ?: attachedTextureView?.takeIf { it.isAvailable }?.surfaceTexture?.let { st ->
                            val s = Surface(st)
                            currentSurface = s
                            setSurface(s)
                        }
                }
                setOnVideoSizeChangedListener { _, w, h ->
                    if (w > 0 && h > 0) listener?.onVideoSizeChanged(w, h)
                }
                setOnPreparedListener { ready ->
                    prepared = true
                    if (pendingSeekMs > 0L) {
                        runCatching { ready.seekTo(pendingSeekMs.toInt()) }
                        pendingSeekMs = 0L
                    }
                    applySpeedToPlayer(ready, desiredSpeed)
                    ready.start()
                    val dur = ready.duration.toLong().coerceAtLeast(0L)
                    listener?.onPrepared(dur, ready.videoWidth, ready.videoHeight)
                    listener?.onStateChanged(isPlaying = true, isBuffering = false)
                }
                setOnCompletionListener {
                    listener?.onStateChanged(isPlaying = false, isBuffering = false)
                    listener?.onCompleted()
                }
                setOnErrorListener { _, what, extra ->
                    prepared = false
                    listener?.onStateChanged(isPlaying = false, isBuffering = false)
                    listener?.onError("Could not play offline file (code $what/$extra).")
                    true
                }
                prepareAsync()
            }
            player = mp
        } catch (t: Throwable) {
            stopInternal()
            listener?.onError(t.message ?: "Could not open offline media file.")
        }
    }

    override fun play() {
        val mp = player ?: return
        if (!prepared) return
        runCatching {
            applySpeedToPlayer(mp, desiredSpeed)
            if (!mp.isPlaying) mp.start()
            listener?.onStateChanged(isPlaying = true, isBuffering = false)
        }
    }

    override fun pause() {
        val mp = player ?: return
        if (!prepared) return
        runCatching {
            if (mp.isPlaying) mp.pause()
            listener?.onStateChanged(isPlaying = false, isBuffering = false)
        }
    }

    override fun stop() {
        stopInternal()
    }

    override fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        val mp = player ?: return
        if (!prepared) {
            pendingSeekMs = clamped
            return
        }
        runCatching {
            mp.seekTo(clamped.toInt())
            listener?.onProgress(clamped, durationMs)
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        desiredSpeed = speed.coerceIn(0.5f, 2.0f)
        val mp = player ?: return
        if (!prepared) return
        val wasPlaying = runCatching { mp.isPlaying }.getOrDefault(false)
        applySpeedToPlayer(mp, desiredSpeed)
        if (!wasPlaying) {
            // Setting PlaybackParams on some devices can resume playback; preserve paused state.
            runCatching { if (mp.isPlaying) mp.pause() }
        }
    }

    override fun release() {
        attachTextureView(null)
        stopInternal()
    }

    private fun applySpeedToPlayer(mp: MediaPlayer, speed: Float) {
        runCatching {
            val params = runCatching { mp.playbackParams }.getOrElse { PlaybackParams() }
            params.speed = speed
            mp.playbackParams = params
        }
    }

    private fun bindSurface(surfaceTexture: SurfaceTexture) {
        clearSurface()
        val surface = Surface(surfaceTexture)
        currentSurface = surface
        if (currentIsVideo) {
            runCatching { player?.setSurface(surface) }
        }
    }

    private fun clearSurface() {
        runCatching { player?.setSurface(null) }
        runCatching { currentSurface?.release() }
        currentSurface = null
    }

    private fun stopInternal() {
        prepared = false
        val mp = player
        player = null
        if (mp != null) {
            runCatching { mp.setOnPreparedListener(null) }
            runCatching { mp.setOnCompletionListener(null) }
            runCatching { mp.setOnErrorListener(null) }
            runCatching { mp.setOnVideoSizeChangedListener(null) }
            runCatching { mp.setSurface(null) }
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
    }
}

/**
 * Bridge connecting native offline MP3/MP4 playback into PlaybackController with the same
 * lifecycle, speed, seek, and completion semantics as YouTubePlayerBridge.
 */
class OfflinePlayerBridge(
    private val engine: OfflineMediaEngine = AndroidMediaPlayerEngine(),
    private val onStateChanged: (isPlaying: Boolean, isBuffering: Boolean, isEnded: Boolean) -> Unit,
    private val onProgress: (positionMs: Long, durationMs: Long) -> Unit,
    private val onVideoAspectRatio: (aspectRatio: Float) -> Unit,
    private val onError: (message: String) -> Unit,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) {
    private var progressJob: Job? = null

    @Volatile
    var isActive: Boolean = false
        private set

    init {
        engine.listener = object : OfflineMediaEngine.Listener {
            override fun onPrepared(durationMs: Long, videoWidth: Int, videoHeight: Int) {
                if (!isActive) return
                if (videoWidth > 0 && videoHeight > 0) {
                    onVideoAspectRatio(videoWidth.toFloat() / videoHeight.toFloat())
                }
                onProgress(engine.currentPositionMs, durationMs)
            }

            override fun onStateChanged(isPlaying: Boolean, isBuffering: Boolean) {
                if (!isActive) return
                if (isPlaying) startProgressPolling() else stopProgressPolling()
                this@OfflinePlayerBridge.onStateChanged(isPlaying, isBuffering, false)
            }

            override fun onProgress(positionMs: Long, durationMs: Long) {
                if (!isActive) return
                this@OfflinePlayerBridge.onProgress(positionMs, durationMs)
            }

            override fun onVideoSizeChanged(width: Int, height: Int) {
                if (!isActive) return
                if (width > 0 && height > 0) {
                    onVideoAspectRatio(width.toFloat() / height.toFloat())
                }
            }

            override fun onCompleted() {
                if (!isActive) return
                stopProgressPolling()
                this@OfflinePlayerBridge.onStateChanged(false, false, true)
            }

            override fun onError(message: String) {
                if (!isActive) return
                stopProgressPolling()
                this@OfflinePlayerBridge.onError(message)
            }
        }
    }

    fun attachTextureView(textureView: TextureView?) {
        engine.attachTextureView(textureView)
    }

    fun loadFile(filePath: String, isVideo: Boolean, startPositionMs: Long = 0L) {
        isActive = true
        stopProgressPolling()
        engine.loadFile(filePath, isVideo, startPositionMs)
    }

    fun play() {
        if (!isActive) return
        engine.play()
    }

    fun pause() {
        stopProgressPolling()
        engine.pause()
    }

    fun stop() {
        isActive = false
        stopProgressPolling()
        engine.stop()
    }

    fun seekTo(positionMs: Long) {
        if (!isActive) return
        engine.seekTo(positionMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        engine.setPlaybackSpeed(speed)
    }

    fun release() {
        isActive = false
        stopProgressPolling()
        engine.release()
    }

    /**
     * Audio session id of the live offline MediaPlayer once prepared, else 0 (stopped, released,
     * not yet prepared, or a YouTube track). Used to attach Audio Enhancement & EQ effects only to
     * app-owned offline playback, never to the YouTube IFrame player or session 0.
     */
    val audioSessionId: Int
        get() = if (isActive) engine.audioSessionId else 0

    private fun startProgressPolling() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive && engine.isPlaying) {
                val pos = engine.currentPositionMs
                val dur = engine.durationMs
                if (dur > 0L) {
                    onProgress(pos, dur)
                }
                delay(PROGRESS_POLL_MS)
            }
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    companion object {
        private const val PROGRESS_POLL_MS = 250L
    }
}
