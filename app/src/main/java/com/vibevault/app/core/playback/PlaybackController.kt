package com.vibevault.app.core.playback

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.model.PlaybackMode
import com.vibevault.app.core.model.PlaybackState
import com.vibevault.app.core.model.QueueState
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.VideoEnhancementConfig
import com.vibevault.app.core.model.VideoEnhancementPreset
import com.vibevault.app.core.model.VideoQuality
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight runtime telemetry for playback reliability, retry recovery, and pre-warming.
 */
data class PlaybackTelemetry(
    val totalLoads: Int = 0,
    val totalErrors: Int = 0,
    val autoRetriesAttempted: Int = 0,
    val autoRetriesSucceeded: Int = 0,
    val lastErrorCode: String? = null,
    val lastBufferingDurationMs: Long? = null,
    val preWarmedTrackIds: Set<String> = emptySet(),
    val stallRecoveriesAttempted: Int = 0,
    val stallRecoveriesSucceeded: Int = 0,
    val sleepTimerTriggers: Int = 0
)

/**
 * Pure YouTube PlaybackController backed by the official visible YouTube IFrame Player API.
 * Includes real shuffle navigation, live liked-state sync with Room, persistent atomic queue
 * save/restore, next-track metadata/thumbnail pre-warming, transient error auto-retry with
 * telemetry, and playback-synced visualizer levels.
 */
class PlaybackController(
    private val repository: OnlineMusicRepository,
    private val bufferingTimeoutMs: Long = DEFAULT_BUFFERING_TIMEOUT_MS,
    private val autoRetryDelayMs: Long = DEFAULT_AUTO_RETRY_DELAY_MS,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val stallRecoveryTimeoutMs: Long = DEFAULT_STALL_RECOVERY_TIMEOUT_MS,
    private val sleepTimerTickMs: Long = DEFAULT_SLEEP_TIMER_TICK_MS,
    private var onThumbnailPreload: ((String) -> Unit)? = null,
    offlineEngine: OfflineMediaEngine = AndroidMediaPlayerEngine(),
    initialVideoEnhancement: VideoEnhancementConfig = VideoEnhancementConfig(),
    private var onVideoEnhancementChanged: ((VideoEnhancementConfig) -> Unit)? = null
) {
    fun setThumbnailPreloader(preloader: ((String) -> Unit)?) {
        onThumbnailPreload = preloader
    }

    fun setVideoEnhancementPersistence(listener: ((VideoEnhancementConfig) -> Unit)?) {
        onVideoEnhancementChanged = listener
    }

    fun restoreVideoEnhancement(config: VideoEnhancementConfig) {
        val clamped = VideoEnhancer.clamp(config).copy(compareOriginal = false, splitPosition = 0f)
        if (clamped.preset == VideoEnhancementPreset.CUSTOM) lastCustomEnhancement = clamped
        if (clamped.preset != VideoEnhancementPreset.OFF) lastEnabledEnhancement = clamped
        _playbackState.update { it.copy(videoEnhancement = clamped) }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _playbackState = MutableStateFlow(
        PlaybackState(videoEnhancement = VideoEnhancer.clamp(initialVideoEnhancement))
    )
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _queueState = MutableStateFlow(QueueState())
    val queueState: StateFlow<QueueState> = _queueState.asStateFlow()

    private val _telemetry = MutableStateFlow(PlaybackTelemetry())
    val telemetry: StateFlow<PlaybackTelemetry> = _telemetry.asStateFlow()

    private val visitedShuffleIndices = mutableSetOf<Int>()
    private var bufferingTimeoutJob: Job? = null
    private var autoRetryJob: Job? = null
    private var preWarmJob: Job? = null
    private var currentLoadStartedAtMs: Long? = null
    private var currentTrackAutoRetried: Boolean = false
    private var awaitingAutoRetrySuccess: Boolean = false
    private var stallRecoveryJob: Job? = null
    private var currentTrackStallRecovered: Boolean = false
    private var awaitingStallRecoverySuccess: Boolean = false
    private var sleepTimerJob: Job? = null
    private var lastCustomEnhancement: VideoEnhancementConfig? = null
    private var lastEnabledEnhancement: VideoEnhancementConfig? = null

    @Volatile
    private var likedIdsCache: Set<String> = emptySet()

    init {
        scope.launch {
            repository.observeLikedTrackIds().collectLatest { likedIds ->
                likedIdsCache = likedIds
                _playbackState.update { state ->
                    val current = state.currentTrack ?: return@update state
                    val synced = current.copy(isLiked = current.id in likedIds)
                    if (synced == current) state else state.copy(currentTrack = synced)
                }
                _queueState.update { q ->
                    if (q.items.isEmpty()) q
                    else q.copy(items = q.items.map { t -> t.copy(isLiked = t.id in likedIds) })
                }
            }
        }
        scope.launch {
            val saved = runCatching { repository.getSavedQueueOnce() }.getOrDefault(emptyList())
            if (saved.isNotEmpty() && _queueState.value.items.isEmpty()) {
                _queueState.value = QueueState(items = saved, currentIndex = 0)
            }
        }
    }

    val youtubeBridge = YouTubePlayerBridge(
        onStateChanged = { isPlaying, isBuffering ->
            if (_playbackState.value.currentTrack?.isOffline == true) return@YouTubePlayerBridge
            if (isPlaying || !isBuffering) {
                bufferingTimeoutJob?.cancel()
                bufferingTimeoutJob = null
                stallRecoveryJob?.cancel()
                stallRecoveryJob = null
            }
            if (isBuffering && !isPlaying) {
                _playbackState.value.currentTrack?.let { current ->
                    scheduleStallRecoveryWatchdog(current.id)
                }
            }
            if (isPlaying) {
                autoRetryJob?.cancel()
                autoRetryJob = null
                val startedAt = currentLoadStartedAtMs
                val bufferMs = if (startedAt != null) (clock() - startedAt).coerceAtLeast(0L) else null
                currentLoadStartedAtMs = null
                val retrySucceeded = awaitingAutoRetrySuccess
                awaitingAutoRetrySuccess = false
                val stallSucceeded = awaitingStallRecoverySuccess
                awaitingStallRecoverySuccess = false
                if (bufferMs != null || retrySucceeded || stallSucceeded) {
                    _telemetry.update { t ->
                        t.copy(
                            lastBufferingDurationMs = bufferMs ?: t.lastBufferingDurationMs,
                            autoRetriesSucceeded = if (retrySucceeded) t.autoRetriesSucceeded + 1 else t.autoRetriesSucceeded,
                            stallRecoveriesSucceeded = if (stallSucceeded) t.stallRecoveriesSucceeded + 1 else t.stallRecoveriesSucceeded
                        )
                    }
                }
            }
            _playbackState.update {
                it.copy(
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    audioLevels = if (isPlaying) sampleLevels(it.positionMs) else emptyList(),
                    errorMessage = null
                )
            }
        },
        onProgressChanged = { posMs, durMs ->
            if (_playbackState.value.currentTrack?.isOffline == true) return@YouTubePlayerBridge
            _playbackState.update {
                it.copy(
                    positionMs = posMs,
                    durationMs = if (durMs > 0L) durMs else it.durationMs,
                    audioLevels = if (it.isPlaying) sampleLevels(posMs) else emptyList()
                )
            }
        },
        onTrackEnded = {
            if (_playbackState.value.currentTrack?.isOffline == true) return@YouTubePlayerBridge
            bufferingTimeoutJob?.cancel()
            bufferingTimeoutJob = null
            stallRecoveryJob?.cancel()
            stallRecoveryJob = null
            autoRetryJob?.cancel()
            autoRetryJob = null
            handleTrackEnded()
        },
        onError = { msg ->
            if (_playbackState.value.currentTrack?.isOffline == true) return@YouTubePlayerBridge
            bufferingTimeoutJob?.cancel()
            bufferingTimeoutJob = null
            stallRecoveryJob?.cancel()
            stallRecoveryJob = null
            currentLoadStartedAtMs = null
            _playbackState.update {
                it.copy(isPlaying = false, isBuffering = false, audioLevels = emptyList(), errorMessage = msg)
            }
        },
        onQualityChanged = { quality ->
            if (_playbackState.value.currentTrack?.isOffline == true) return@YouTubePlayerBridge
            // Real live stream quality reported by YouTube's onPlaybackQualityChange event.
            _playbackState.update { it.copy(activeQuality = quality) }
        },
        onErrorWithCode = { errorCode, _ ->
            if (_playbackState.value.currentTrack?.isOffline == true) return@YouTubePlayerBridge
            _telemetry.update { t ->
                t.copy(
                    totalErrors = t.totalErrors + 1,
                    lastErrorCode = errorCode.name
                )
            }
            val current = _playbackState.value.currentTrack
            if (current != null &&
                YouTubePlayerBridge.isTransientError(errorCode) &&
                !currentTrackAutoRetried &&
                autoRetryDelayMs > 0L
            ) {
                scheduleTransientAutoRetry(current)
            }
        }
    )

    val offlineBridge = OfflinePlayerBridge(
        engine = offlineEngine,
        scope = scope,
        onStateChanged = { isPlaying, isBuffering, isEnded ->
            if (_playbackState.value.currentTrack?.isOffline != true) return@OfflinePlayerBridge
            if (isEnded) {
                handleTrackEnded()
                return@OfflinePlayerBridge
            }
            _playbackState.update {
                it.copy(
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    audioLevels = if (isPlaying) sampleLevels(it.positionMs) else emptyList(),
                    errorMessage = null
                )
            }
        },
        onProgress = { posMs, durMs ->
            if (_playbackState.value.currentTrack?.isOffline != true) return@OfflinePlayerBridge
            _playbackState.update {
                it.copy(
                    positionMs = posMs,
                    durationMs = if (durMs > 0L) durMs else it.durationMs,
                    audioLevels = if (it.isPlaying) sampleLevels(posMs) else emptyList()
                )
            }
        },
        onVideoAspectRatio = { ratio ->
            if (_playbackState.value.currentTrack?.isOffline != true) return@OfflinePlayerBridge
            _playbackState.update { it.copy(videoAspectRatio = ratio.coerceIn(0.5f, 3.0f)) }
        },
        onError = { msg ->
            if (_playbackState.value.currentTrack?.isOffline != true) return@OfflinePlayerBridge
            _playbackState.update {
                it.copy(isPlaying = false, isBuffering = false, audioLevels = emptyList(), errorMessage = msg)
            }
        }
    )

    fun playTrack(track: Track, queue: List<Track> = listOf(track)) {
        val syncedTrack = track.copy(isLiked = track.id in likedIdsCache || track.isLiked)
        val rawQueue = if (queue.any { it.id == syncedTrack.id }) queue else listOf(syncedTrack) + queue
        val normalizedQueue = rawQueue.map { t -> t.copy(isLiked = t.id in likedIdsCache || t.isLiked) }
        val idx = normalizedQueue.indexOfFirst { it.id == syncedTrack.id }.coerceAtLeast(0)
        visitedShuffleIndices.clear()
        visitedShuffleIndices.add(idx)
        _queueState.value = QueueState(items = normalizedQueue, currentIndex = idx)
        persistQueue(normalizedQueue)
        startTrackAtCurrentIndex()
    }

    fun playQueueIndex(index: Int) {
        val q = _queueState.value
        if (index !in q.items.indices) return
        visitedShuffleIndices.add(index)
        _queueState.value = q.copy(currentIndex = index)
        startTrackAtCurrentIndex()
    }

    fun addToQueue(track: Track) {
        val synced = track.copy(isLiked = track.id in likedIdsCache || track.isLiked)
        val q = _queueState.value
        val updated = q.items + synced
        val nextIndex = if (q.currentIndex < 0) 0 else q.currentIndex
        _queueState.value = QueueState(items = updated, currentIndex = nextIndex)
        persistQueue(updated)
        preWarmUpcomingTracks()
    }

    fun removeFromQueue(index: Int) {
        val q = _queueState.value
        if (index !in q.items.indices) return
        val updated = q.items.toMutableList().apply { removeAt(index) }
        val nextIndex = when {
            updated.isEmpty() -> -1
            index < q.currentIndex -> q.currentIndex - 1
            index == q.currentIndex -> q.currentIndex.coerceAtMost(updated.lastIndex)
            else -> q.currentIndex
        }
        _queueState.value = QueueState(items = updated, currentIndex = nextIndex)
        persistQueue(updated)
        if (index == q.currentIndex && nextIndex in updated.indices) {
            startTrackAtCurrentIndex()
        } else if (updated.isEmpty()) {
            youtubeBridge.pause()
            offlineBridge.stop()
            _playbackState.update {
                it.copy(currentTrack = null, isPlaying = false, isBuffering = false, audioLevels = emptyList())
            }
        } else {
            preWarmUpcomingTracks()
        }
    }

    fun removeTrackById(trackId: String) {
        val idx = _queueState.value.items.indexOfFirst { it.id == trackId }
        if (idx >= 0) {
            removeFromQueue(idx)
        } else if (_playbackState.value.currentTrack?.id == trackId) {
            youtubeBridge.pause()
            offlineBridge.stop()
            _playbackState.update {
                it.copy(currentTrack = null, isPlaying = false, isBuffering = false, audioLevels = emptyList())
            }
        }
    }

    fun reorderQueue(fromIndex: Int, toIndex: Int) {
        val q = _queueState.value
        if (fromIndex !in q.items.indices || toIndex !in q.items.indices || fromIndex == toIndex) return
        val updated = q.items.toMutableList()
        val moved = updated.removeAt(fromIndex)
        updated.add(toIndex, moved)
        val newCurrent = when (q.currentIndex) {
            fromIndex -> toIndex
            in (fromIndex + 1)..toIndex -> q.currentIndex - 1
            in toIndex until fromIndex -> q.currentIndex + 1
            else -> q.currentIndex
        }
        _queueState.value = QueueState(items = updated, currentIndex = newCurrent)
        persistQueue(updated)
        preWarmUpcomingTracks()
    }

    fun togglePlayPause() {
        autoRetryJob?.cancel()
        autoRetryJob = null
        val state = _playbackState.value
        val currentTrack = state.currentTrack
        if (currentTrack == null) {
            if (_queueState.value.currentTrack != null) {
                startTrackAtCurrentIndex()
            }
            return
        }
        if (currentTrack.isOffline) {
            when {
                state.errorMessage != null -> retryCurrentTrack()
                state.isPlaying -> offlineBridge.pause()
                !offlineBridge.isActive -> startTrackAtCurrentIndex()
                else -> offlineBridge.play()
            }
            return
        }
        when {
            state.errorMessage != null -> retryCurrentTrack()
            state.isPlaying -> youtubeBridge.pause()
            state.isBuffering || !youtubeBridge.isReady -> {
                currentLoadStartedAtMs = clock()
                youtubeBridge.loadVideo(currentTrack.externalId)
                scheduleBufferingWatchdog(currentTrack.id)
            }
            else -> youtubeBridge.play()
        }
    }

    fun retryCurrentTrack() {
        autoRetryJob?.cancel()
        autoRetryJob = null
        if (_queueState.value.currentTrack != null) {
            startTrackAtCurrentIndex()
        }
    }

    fun seekTo(positionMs: Long) {
        val current = _playbackState.value.currentTrack ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        if (current.isOffline) {
            offlineBridge.seekTo(clamped)
        } else {
            youtubeBridge.seekTo(clamped)
        }
        _playbackState.update { it.copy(positionMs = clamped) }
    }

    fun skipNext() {
        val q = _queueState.value
        if (q.items.isEmpty()) return
        val nextIndex = if (_playbackState.value.shuffleEnabled && q.items.size > 1) {
            val remaining = q.items.indices.filter { it !in visitedShuffleIndices && it != q.currentIndex }
            if (remaining.isNotEmpty()) {
                remaining[Random.nextInt(remaining.size)]
            } else if (_playbackState.value.repeatMode == RepeatMode.ALL) {
                visitedShuffleIndices.clear()
                val pool = q.items.indices.filter { it != q.currentIndex }
                pool[Random.nextInt(pool.size)]
            } else {
                return
            }
        } else {
            when {
                q.currentIndex + 1 < q.items.size -> q.currentIndex + 1
                _playbackState.value.repeatMode == RepeatMode.ALL -> 0
                else -> return
            }
        }
        visitedShuffleIndices.add(nextIndex)
        _queueState.value = q.copy(currentIndex = nextIndex)
        startTrackAtCurrentIndex()
    }

    fun skipPrevious() {
        val q = _queueState.value
        if (q.items.isEmpty()) return
        if (_playbackState.value.positionMs > 3000L) {
            seekTo(0L)
            return
        }
        val prevIndex = (q.currentIndex - 1).coerceAtLeast(0)
        _queueState.value = q.copy(currentIndex = prevIndex)
        startTrackAtCurrentIndex()
    }

    fun toggleShuffle() {
        _playbackState.update {
            val next = !it.shuffleEnabled
            if (next) {
                visitedShuffleIndices.clear()
                _queueState.value.currentIndex.takeIf { idx -> idx >= 0 }?.let(visitedShuffleIndices::add)
            }
            it.copy(shuffleEnabled = next)
        }
    }

    fun cycleRepeatMode() {
        _playbackState.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
        preWarmUpcomingTracks()
    }

    fun setRepeatMode(mode: RepeatMode) {
        _playbackState.update { it.copy(repeatMode = mode) }
        preWarmUpcomingTracks()
    }

    fun setShuffleEnabled(enabled: Boolean) {
        if (_playbackState.value.shuffleEnabled == enabled) return
        toggleShuffle()
    }
    fun setPlaybackSpeed(speed: Float) {
        val normalized = normalizePlaybackSpeed(speed)
        _playbackState.update { it.copy(playbackSpeed = normalized) }
        youtubeBridge.setPlaybackSpeed(normalized)
        offlineBridge.setPlaybackSpeed(normalized)
    }

    /**
     * Stores the preferred video quality (kept across track changes, retries and stall reloads)
     * and forwards it to the YouTube IFrame player as an official quality hint.
     */
    fun setPreferredQuality(quality: VideoQuality) {
        _playbackState.update { it.copy(preferredQuality = quality) }
        youtubeBridge.setPreferredQuality(quality)
    }

    /**
     * Selects a Video Enhancement preset (kept across track changes, retries and stall reloads).
     * Switching to CUSTOM starts from the user's previous custom tuning, or from the parameters of the
     * preset currently in use (Auto behaves like Cinema HDR) so the picture does not jump.
     */
    fun setVideoEnhancementPreset(preset: VideoEnhancementPreset) {
        var updated: VideoEnhancementConfig? = null
        _playbackState.update { state ->
            val current = state.videoEnhancement
            val next = if (preset == VideoEnhancementPreset.CUSTOM) {
                val base = lastCustomEnhancement ?: when (current.preset) {
                    VideoEnhancementPreset.CUSTOM -> current
                    VideoEnhancementPreset.CINEMA_HDR,
                    VideoEnhancementPreset.VIVID_CLARITY,
                    VideoEnhancementPreset.NIGHT_OLED,
                    VideoEnhancementPreset.CONCERT_LIVE -> current
                    VideoEnhancementPreset.AUTO -> VideoEnhancer.configForPreset(VideoEnhancementPreset.CINEMA_HDR)
                    VideoEnhancementPreset.OFF -> VideoEnhancer.CUSTOM_DEFAULTS
                }
                VideoEnhancer.clamp(base).copy(
                    preset = VideoEnhancementPreset.CUSTOM,
                    ambientAdaptive = current.ambientAdaptive,
                    compareOriginal = current.compareOriginal,
                    splitPosition = current.splitPosition
                )
            } else {
                VideoEnhancer.configForPreset(preset).copy(
                    ambientAdaptive = current.ambientAdaptive,
                    compareOriginal = if (preset == VideoEnhancementPreset.OFF) false else current.compareOriginal,
                    splitPosition = if (preset == VideoEnhancementPreset.OFF) 0f else current.splitPosition
                )
            }
            if (current.preset == VideoEnhancementPreset.CUSTOM) lastCustomEnhancement = current
            updated = next
            state.copy(videoEnhancement = next)
        }
        updated?.let { onVideoEnhancementChanged?.invoke(it) }
    }

    /** Applies user-tuned Custom enhancement parameters (v1 ColorMatrix signature retained for compatibility). */
    fun updateCustomVideoEnhancement(
        contrast: Float,
        saturation: Float,
        brightness: Float,
        warmth: Float,
        hdrBoost: Boolean
    ) {
        val current = _playbackState.value.videoEnhancement
        val custom = VideoEnhancer.clamp(
            current.copy(
                preset = VideoEnhancementPreset.CUSTOM,
                contrast = contrast,
                saturation = saturation,
                brightness = brightness,
                warmth = warmth,
                hdrBoost = hdrBoost
            )
        )
        lastCustomEnhancement = custom
        _playbackState.update { it.copy(videoEnhancement = custom) }
        onVideoEnhancementChanged?.invoke(custom)
    }

    /**
     * Applies user-tuned v2 Custom enhancement sliders (Sharpness, Vibrance, Contrast/Filmic, Warmth)
     * and maps them cleanly to the API 26-32 ColorMatrix fallback as well.
     */
    fun updateCustomVideoEnhancementV2(
        sharpness: Float,
        vibrance: Float,
        filmicStrength: Float,
        warmth: Float,
        hdrBoost: Boolean = _playbackState.value.videoEnhancement.hdrBoost
    ) {
        val current = _playbackState.value.videoEnhancement
        val clampedFilmic = filmicStrength.coerceIn(VideoEnhancer.FILMIC_MIN, VideoEnhancer.FILMIC_MAX)
        val clampedVibrance = vibrance.coerceIn(VideoEnhancer.VIBRANCE_MIN, VideoEnhancer.VIBRANCE_MAX)
        val mappedContrast = (1.0f + clampedFilmic * 0.45f).coerceIn(VideoEnhancer.CONTRAST_MIN, VideoEnhancer.CONTRAST_MAX)
        val mappedSaturation = (1.0f + clampedVibrance * 0.65f).coerceIn(VideoEnhancer.SATURATION_MIN, VideoEnhancer.SATURATION_MAX)
        val custom = VideoEnhancer.clamp(
            current.copy(
                preset = VideoEnhancementPreset.CUSTOM,
                sharpness = sharpness,
                vibrance = clampedVibrance,
                filmicStrength = clampedFilmic,
                warmth = warmth,
                hdrBoost = hdrBoost,
                contrast = mappedContrast,
                saturation = mappedSaturation,
                shadowLift = VideoEnhancer.CUSTOM_DEFAULTS.shadowLift,
                highlightRolloff = VideoEnhancer.CUSTOM_DEFAULTS.highlightRolloff,
                skinProtect = VideoEnhancer.CUSTOM_DEFAULTS.skinProtect,
                oledBlackFloor = VideoEnhancer.CUSTOM_DEFAULTS.oledBlackFloor,
                debandDither = VideoEnhancer.CUSTOM_DEFAULTS.debandDither
            )
        )
        lastCustomEnhancement = custom
        _playbackState.update { it.copy(videoEnhancement = custom) }
        onVideoEnhancementChanged?.invoke(custom)
    }

    /** Toggles ambient-light adaptive scaling (zero-permission Sensor.TYPE_LIGHT). */
    fun setVideoEnhancementAmbientAdaptive(enabled: Boolean) {
        var updated: VideoEnhancementConfig? = null
        _playbackState.update { state ->
            val next = state.videoEnhancement.copy(ambientAdaptive = enabled)
            updated = next
            state.copy(videoEnhancement = next)
        }
        updated?.let { onVideoEnhancementChanged?.invoke(it) }
    }

    /**
     * Toggles live Before/After Compare mode.
     * - compare=true, splitPosition=0f -> full original bypass (RenderEffect=null, 0.0ms).
     * - compare=true, splitPosition in (0f, 1f) -> live AGSL split wipe at uSplitX.
     */
    fun setVideoEnhancementCompareOriginal(compare: Boolean, splitPosition: Float = if (compare) 0.5f else 0f) {
        val clampedSplit = if (compare) splitPosition.coerceIn(VideoEnhancer.SPLIT_MIN, VideoEnhancer.SPLIT_MAX) else 0f
        _playbackState.update { state ->
            state.copy(
                videoEnhancement = state.videoEnhancement.copy(
                    compareOriginal = compare,
                    splitPosition = clampedSplit
                )
            )
        }
    }

    /** Updates the live Before/After split wipe position (0.0..1.0). */
    fun setVideoEnhancementSplitPosition(splitPosition: Float) {
        val clamped = splitPosition.coerceIn(VideoEnhancer.SPLIT_MIN, VideoEnhancer.SPLIT_MAX)
        _playbackState.update { state ->
            state.copy(
                videoEnhancement = state.videoEnhancement.copy(
                    compareOriginal = true,
                    splitPosition = clamped
                )
            )
        }
    }

    /** Restores the Custom preset to its default calibrated v2 tuning. */
    fun resetCustomVideoEnhancement() {
        val ambient = _playbackState.value.videoEnhancement.ambientAdaptive
        val reset = VideoEnhancer.CUSTOM_DEFAULTS.copy(ambientAdaptive = ambient)
        lastCustomEnhancement = reset
        _playbackState.update { it.copy(videoEnhancement = reset) }
        onVideoEnhancementChanged?.invoke(reset)
    }

    /**
     * Quick one-tap Enhance toggle: turns enhancement Off when any preset (including Auto) is selected,
     * and restores the last used preset (Auto by default) when it is Off.
     */
    fun toggleVideoEnhancement() {
        val current = _playbackState.value.videoEnhancement
        val next = if (current.preset == VideoEnhancementPreset.OFF) {
            (lastEnabledEnhancement ?: VideoEnhancer.configForPreset(VideoEnhancementPreset.AUTO))
                .copy(ambientAdaptive = current.ambientAdaptive, compareOriginal = false, splitPosition = 0f)
        } else {
            lastEnabledEnhancement = current.copy(compareOriginal = false, splitPosition = 0f)
            VideoEnhancer.configForPreset(VideoEnhancementPreset.OFF)
                .copy(ambientAdaptive = current.ambientAdaptive)
        }
        _playbackState.update { it.copy(videoEnhancement = next) }
        onVideoEnhancementChanged?.invoke(next)
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes == null || minutes <= 0) {
            _playbackState.update {
                it.copy(sleepTimerRemainingMs = null, sleepTimerEndOfTrack = false)
            }
            return
        }
        val totalMs = minutes * 60_000L
        _playbackState.update {
            it.copy(sleepTimerRemainingMs = totalMs, sleepTimerEndOfTrack = false)
        }
        sleepTimerJob = scope.launch {
            var remaining = totalMs
            while (remaining > 0L) {
                val step = minOf(sleepTimerTickMs.coerceAtLeast(1L), remaining)
                delay(step)
                remaining -= step
                if (remaining > 0L) {
                    _playbackState.update { it.copy(sleepTimerRemainingMs = remaining) }
                }
            }
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    sleepTimerRemainingMs = null,
                    sleepTimerEndOfTrack = false,
                    audioLevels = emptyList()
                )
            }
            _telemetry.update { it.copy(sleepTimerTriggers = it.sleepTimerTriggers + 1) }
            youtubeBridge.pause()
            offlineBridge.pause()
        }
    }

    fun setSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _playbackState.update {
            it.copy(sleepTimerRemainingMs = null, sleepTimerEndOfTrack = true)
        }
    }


    private fun handleTrackEnded() {
        if (_playbackState.value.sleepTimerEndOfTrack) {
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    sleepTimerEndOfTrack = false,
                    audioLevels = emptyList()
                )
            }
            _telemetry.update { it.copy(sleepTimerTriggers = it.sleepTimerTriggers + 1) }
            youtubeBridge.pause()
            offlineBridge.pause()
            return
        }
        when (_playbackState.value.repeatMode) {
            RepeatMode.ONE -> startTrackAtCurrentIndex()
            RepeatMode.ALL, RepeatMode.OFF -> skipNext()
        }
    }

    private fun startTrackAtCurrentIndex(isAutoRetry: Boolean = false) {
        autoRetryJob?.cancel()
        autoRetryJob = null
        val rawTrack = _queueState.value.currentTrack ?: return
        val track = rawTrack.copy(isLiked = rawTrack.id in likedIdsCache || rawTrack.isLiked)
        if (!isAutoRetry) {
            currentTrackAutoRetried = false
            awaitingAutoRetrySuccess = false
            currentTrackStallRecovered = false
            awaitingStallRecoverySuccess = false
            scope.launch { repository.recordPlay(track) }
        } else {
            awaitingAutoRetrySuccess = true
        }

        currentLoadStartedAtMs = clock()
        _telemetry.update { it.copy(totalLoads = it.totalLoads + 1) }

        if (track.isOffline) {
            bufferingTimeoutJob?.cancel()
            bufferingTimeoutJob = null
            stallRecoveryJob?.cancel()
            stallRecoveryJob = null
            youtubeBridge.pause()
            _playbackState.update {
                it.copy(
                    currentTrack = track,
                    isPlaying = false,
                    isBuffering = true,
                    positionMs = 0L,
                    durationMs = track.durationMs,
                    playbackMode = if (track.isOfflineVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO,
                    hasVideoTrack = track.isOfflineVideo,
                    videoAspectRatio = 16f / 9f,
                    audioLevels = emptyList(),
                    activeQuality = VideoQuality.AUTO,
                    errorMessage = null
                )
            }
            offlineBridge.setPlaybackSpeed(_playbackState.value.playbackSpeed)
            offlineBridge.loadFile(track.externalId, isVideo = track.isOfflineVideo)
            if (!isAutoRetry) {
                preWarmUpcomingTracks()
            }
            return
        }

        offlineBridge.stop()
        _playbackState.update {
            it.copy(
                currentTrack = track,
                isPlaying = false,
                isBuffering = true,
                positionMs = 0L,
                durationMs = track.durationMs,
                playbackMode = PlaybackMode.VIDEO,
                hasVideoTrack = true,
                videoAspectRatio = 16f / 9f,
                audioLevels = emptyList(),
                activeQuality = VideoQuality.AUTO,
                errorMessage = null
            )
        }
        youtubeBridge.loadVideo(track.externalId)
        scheduleBufferingWatchdog(track.id)
        scheduleStallRecoveryWatchdog(track.id)
        if (!isAutoRetry) {
            preWarmUpcomingTracks()
        }
    }

    private fun scheduleTransientAutoRetry(track: Track) {
        autoRetryJob?.cancel()
        autoRetryJob = scope.launch {
            delay(autoRetryDelayMs)
            val state = _playbackState.value
            if (state.currentTrack?.id == track.id && state.errorMessage != null && !state.isPlaying) {
                currentTrackAutoRetried = true
                _telemetry.update { it.copy(autoRetriesAttempted = it.autoRetriesAttempted + 1) }
                startTrackAtCurrentIndex(isAutoRetry = true)
            }
        }
    }

    private fun preWarmUpcomingTracks() {
        val q = _queueState.value
        if (q.items.size <= 1 || q.currentIndex !in q.items.indices) return
        val repeatAll = _playbackState.value.repeatMode == RepeatMode.ALL
        val upcomingIndices = buildList {
            for (offset in 1..PREWARM_LOOKAHEAD) {
                val candidate = q.currentIndex + offset
                val resolved = when {
                    candidate < q.items.size -> candidate
                    repeatAll -> candidate % q.items.size
                    else -> -1
                }
                if (resolved in q.items.indices && resolved != q.currentIndex && resolved !in this) {
                    add(resolved)
                }
            }
        }
        if (upcomingIndices.isEmpty()) return
        val upcomingTracks = upcomingIndices.map { q.items[it] }
        onThumbnailPreload?.let { preload ->
            upcomingTracks.mapNotNull { it.artworkUrl?.takeIf(String::isNotBlank) }.forEach { url ->
                runCatching { preload(url) }
            }
        }

        preWarmJob?.cancel()
        preWarmJob = scope.launch(ioDispatcher) {
            val enriched = runCatching { repository.preWarmTracks(upcomingTracks) }.getOrNull() ?: return@launch
            val byId = enriched.associateBy { it.id }
            _queueState.update { currentQ ->
                var changed = false
                val updatedItems = currentQ.items.map { item ->
                    val rich = byId[item.id]
                    if (rich != null && rich != item) {
                        changed = true
                        rich.copy(isLiked = item.id in likedIdsCache || item.isLiked)
                    } else {
                        item
                    }
                }
                if (changed) currentQ.copy(items = updatedItems) else currentQ
            }
            _telemetry.update { t ->
                val merged = (t.preWarmedTrackIds + upcomingTracks.map { it.id }).take(MAX_TELEMETRY_PREWARM_IDS).toSet()
                t.copy(preWarmedTrackIds = merged)
            }
        }
    }

    private fun scheduleStallRecoveryWatchdog(trackId: String) {
        if (stallRecoveryTimeoutMs <= 0L || currentTrackStallRecovered || !youtubeBridge.isReady) return
        if (stallRecoveryJob?.isActive == true) return
        stallRecoveryJob = scope.launch {
            delay(stallRecoveryTimeoutMs)
            val state = _playbackState.value
            val current = state.currentTrack
            if (current != null &&
                current.id == trackId &&
                state.isBuffering &&
                !state.isPlaying &&
                state.errorMessage == null &&
                !currentTrackStallRecovered &&
                youtubeBridge.isReady
            ) {
                currentTrackStallRecovered = true
                awaitingStallRecoverySuccess = true
                _telemetry.update { it.copy(stallRecoveriesAttempted = it.stallRecoveriesAttempted + 1) }
                youtubeBridge.loadVideo(current.externalId, startPositionMs = state.positionMs)
            }
        }
    }

    private fun scheduleBufferingWatchdog(trackId: String) {
        bufferingTimeoutJob?.cancel()
        if (bufferingTimeoutMs <= 0L) return
        bufferingTimeoutJob = scope.launch {
            delay(bufferingTimeoutMs)
            _playbackState.update { state ->
                if (state.currentTrack?.id == trackId && state.isBuffering && !state.isPlaying && state.errorMessage == null) {
                    state.copy(
                        isBuffering = false,
                        errorMessage = "Playback is taking longer than expected. Tap Retry, Skip, or Open in YouTube."
                    )
                } else {
                    state
                }
            }
        }
    }

    private fun persistQueue(tracks: List<Track>) {
        scope.launch { runCatching { repository.saveQueue(tracks) } }
    }

    private fun sampleLevels(positionMs: Long): List<Float> {
        val t = positionMs / 180.0
        return List(12) { band ->
            val raw = abs(sin(t * (0.7 + band * 0.19) + band * 0.85)).toFloat()
            (0.18f + raw * 0.82f).coerceIn(0.12f, 1.0f)
        }
    }

    /**
     * Lifecycle teardown hook (called by MainActivity when the task is finishing).
     * Releases the native offline MediaPlayer held by [offlineBridge]; the bridge lazily creates a
     * fresh MediaPlayer on the next offline load, so playback keeps working if the process survives.
     */
    fun release() {
        runCatching { offlineBridge.release() }
    }

    companion object {
        const val DEFAULT_BUFFERING_TIMEOUT_MS = 15_000L
        const val DEFAULT_STALL_RECOVERY_TIMEOUT_MS = 6_000L
        const val DEFAULT_AUTO_RETRY_DELAY_MS = 1_200L
        const val DEFAULT_SLEEP_TIMER_TICK_MS = 1_000L
        const val PREWARM_LOOKAHEAD = 2
        val SUPPORTED_PLAYBACK_SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f)
        val SUPPORTED_SLEEP_TIMER_MINUTES = listOf(15, 30, 45, 60)
        private const val MAX_TELEMETRY_PREWARM_IDS = 32

        fun normalizePlaybackSpeed(speed: Float): Float =
            SUPPORTED_PLAYBACK_SPEEDS.minBy { kotlin.math.abs(it - speed) }
    }
}
