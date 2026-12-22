package com.vibevault.app.core.playback

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.model.PlaybackMode
import com.vibevault.app.core.model.PlaybackState
import com.vibevault.app.core.model.QueueState
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.Track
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
    val preWarmedTrackIds: Set<String> = emptySet()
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
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _playbackState = MutableStateFlow(PlaybackState())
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
            if (isPlaying || !isBuffering) {
                bufferingTimeoutJob?.cancel()
                bufferingTimeoutJob = null
            }
            if (isPlaying) {
                autoRetryJob?.cancel()
                autoRetryJob = null
                val startedAt = currentLoadStartedAtMs
                val bufferMs = if (startedAt != null) (clock() - startedAt).coerceAtLeast(0L) else null
                currentLoadStartedAtMs = null
                val retrySucceeded = awaitingAutoRetrySuccess
                awaitingAutoRetrySuccess = false
                if (bufferMs != null || retrySucceeded) {
                    _telemetry.update { t ->
                        t.copy(
                            lastBufferingDurationMs = bufferMs ?: t.lastBufferingDurationMs,
                            autoRetriesSucceeded = if (retrySucceeded) t.autoRetriesSucceeded + 1 else t.autoRetriesSucceeded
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
            _playbackState.update {
                it.copy(
                    positionMs = posMs,
                    durationMs = if (durMs > 0L) durMs else it.durationMs,
                    audioLevels = if (it.isPlaying) sampleLevels(posMs) else emptyList()
                )
            }
        },
        onTrackEnded = {
            bufferingTimeoutJob?.cancel()
            bufferingTimeoutJob = null
            autoRetryJob?.cancel()
            autoRetryJob = null
            handleTrackEnded()
        },
        onError = { msg ->
            bufferingTimeoutJob?.cancel()
            bufferingTimeoutJob = null
            currentLoadStartedAtMs = null
            _playbackState.update {
                it.copy(isPlaying = false, isBuffering = false, audioLevels = emptyList(), errorMessage = msg)
            }
        },
        onErrorWithCode = { errorCode, _ ->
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
        if (state.currentTrack == null) {
            if (_queueState.value.currentTrack != null) {
                startTrackAtCurrentIndex()
            }
            return
        }
        when {
            state.errorMessage != null -> retryCurrentTrack()
            state.isPlaying -> youtubeBridge.pause()
            state.isBuffering || !youtubeBridge.isReady -> {
                currentLoadStartedAtMs = clock()
                youtubeBridge.loadVideo(state.currentTrack.externalId)
                scheduleBufferingWatchdog(state.currentTrack.id)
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
        if (_playbackState.value.currentTrack == null) return
        val clamped = positionMs.coerceAtLeast(0L)
        youtubeBridge.seekTo(clamped)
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

    private fun handleTrackEnded() {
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
            scope.launch { repository.recordPlay(track) }
        } else {
            awaitingAutoRetrySuccess = true
        }

        currentLoadStartedAtMs = clock()
        _telemetry.update { it.copy(totalLoads = it.totalLoads + 1) }

        _playbackState.update {
            it.copy(
                currentTrack = track,
                isPlaying = false,
                isBuffering = true,
                positionMs = 0L,
                durationMs = track.durationMs,
                playbackMode = PlaybackMode.VIDEO,
                hasVideoTrack = true,
                audioLevels = emptyList(),
                errorMessage = null
            )
        }
        youtubeBridge.loadVideo(track.externalId)
        scheduleBufferingWatchdog(track.id)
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

    companion object {
        const val DEFAULT_BUFFERING_TIMEOUT_MS = 12_000L
        const val DEFAULT_AUTO_RETRY_DELAY_MS = 1_200L
        const val PREWARM_LOOKAHEAD = 2
        private const val MAX_TELEMETRY_PREWARM_IDS = 50
    }
}
