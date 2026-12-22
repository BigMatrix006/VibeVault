package com.vibevault.app.core.playback

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.model.PlaybackMode
import com.vibevault.app.core.model.PlaybackState
import com.vibevault.app.core.model.QueueState
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Unified PlaybackController coordinating:
 * - Official visible YouTube IFrame Player for TrackSource.YOUTUBE
 * - Media3 ExoPlayer (foreground MediaSessionService) for TrackSource.AUDIUS
 *
 * Includes real shuffle navigation, live liked-state synchronization with Room,
 * persistent queue restoration/saving, and playback-synced visualizer levels.
 */
class PlaybackController(
    private val appContext: Context,
    private val repository: OnlineMusicRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _queueState = MutableStateFlow(QueueState())
    val queueState: StateFlow<QueueState> = _queueState.asStateFlow()

    private var audiusPlayer: ExoPlayer? = null
    private var pendingAudiusTrack: Track? = null
    private var progressJob: Job? = null
    private val visitedShuffleIndices = mutableSetOf<Int>()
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
            if (_playbackState.value.currentTrack?.source == TrackSource.YOUTUBE) {
                _playbackState.update {
                    it.copy(
                        isPlaying = isPlaying,
                        isBuffering = isBuffering,
                        audioLevels = if (isPlaying) sampleLevels(it.positionMs) else emptyList(),
                        errorMessage = null
                    )
                }
            }
        },
        onProgressChanged = { posMs, durMs ->
            if (_playbackState.value.currentTrack?.source == TrackSource.YOUTUBE) {
                _playbackState.update {
                    it.copy(
                        positionMs = posMs,
                        durationMs = if (durMs > 0L) durMs else it.durationMs,
                        audioLevels = if (it.isPlaying) sampleLevels(posMs) else emptyList()
                    )
                }
            }
        },
        onTrackEnded = { handleTrackEnded() },
        onError = { msg ->
            _playbackState.update {
                it.copy(isPlaying = false, isBuffering = false, audioLevels = emptyList(), errorMessage = msg)
            }
        }
    )

    private val audiusListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (_playbackState.value.currentTrack?.source == TrackSource.AUDIUS) {
                _playbackState.update {
                    it.copy(
                        isPlaying = isPlaying,
                        audioLevels = if (isPlaying) sampleLevels(it.positionMs) else emptyList()
                    )
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (_playbackState.value.currentTrack?.source != TrackSource.AUDIUS) return
            when (playbackState) {
                Player.STATE_BUFFERING -> _playbackState.update { it.copy(isBuffering = true) }
                Player.STATE_READY -> _playbackState.update {
                    it.copy(
                        isBuffering = false,
                        durationMs = audiusPlayer?.duration?.coerceAtLeast(0L) ?: it.durationMs,
                        errorMessage = null
                    )
                }
                Player.STATE_ENDED -> handleTrackEnded()
                else -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _playbackState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    audioLevels = emptyList(),
                    errorMessage = "Audio stream error: ${error.errorCodeName}"
                )
            }
        }
    }

    fun bindAudiusPlayer(player: ExoPlayer) {
        audiusPlayer?.removeListener(audiusListener)
        audiusPlayer = player
        player.addListener(audiusListener)
        startAudiusProgressLoop()
        pendingAudiusTrack?.let { track ->
            pendingAudiusTrack = null
            playAudiusTrackInternal(player, track)
        }
    }

    fun unbindAudiusPlayer() {
        progressJob?.cancel()
        audiusPlayer?.removeListener(audiusListener)
        audiusPlayer = null
    }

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
    }

    fun togglePlayPause() {
        val state = _playbackState.value
        val track = state.currentTrack ?: _queueState.value.currentTrack ?: return
        if (state.currentTrack == null) {
            startTrackAtCurrentIndex()
            return
        }
        when (track.source) {
            TrackSource.YOUTUBE -> if (state.isPlaying) youtubeBridge.pause() else youtubeBridge.play()
            TrackSource.AUDIUS -> {
                val p = audiusPlayer
                if (p == null) {
                    startTrackAtCurrentIndex()
                } else if (p.isPlaying) {
                    p.pause()
                } else {
                    p.play()
                }
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val track = _playbackState.value.currentTrack ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        when (track.source) {
            TrackSource.YOUTUBE -> youtubeBridge.seekTo(clamped)
            TrackSource.AUDIUS -> audiusPlayer?.seekTo(clamped)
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
    }

    private fun handleTrackEnded() {
        when (_playbackState.value.repeatMode) {
            RepeatMode.ONE -> startTrackAtCurrentIndex()
            RepeatMode.ALL, RepeatMode.OFF -> skipNext()
        }
    }

    private fun startTrackAtCurrentIndex() {
        val rawTrack = _queueState.value.currentTrack ?: return
        val track = rawTrack.copy(isLiked = rawTrack.id in likedIdsCache || rawTrack.isLiked)
        scope.launch { repository.recordPlay(track) }

        _playbackState.update {
            it.copy(
                currentTrack = track,
                isPlaying = false,
                isBuffering = true,
                positionMs = 0L,
                durationMs = track.durationMs,
                playbackMode = if (track.source == TrackSource.YOUTUBE) PlaybackMode.VIDEO else PlaybackMode.AUDIO,
                hasVideoTrack = track.source == TrackSource.YOUTUBE,
                audioLevels = emptyList(),
                errorMessage = null
            )
        }

        when (track.source) {
            TrackSource.YOUTUBE -> {
                audiusPlayer?.pause()
                youtubeBridge.loadVideo(track.externalId)
            }
            TrackSource.AUDIUS -> {
                youtubeBridge.pause()
                val p = audiusPlayer
                if (p != null) {
                    playAudiusTrackInternal(p, track)
                } else {
                    pendingAudiusTrack = track
                    val intent = Intent(appContext, AudiusPlaybackService::class.java)
                    ContextCompat.startForegroundService(appContext, intent)
                }
            }
        }
    }

    private fun playAudiusTrackInternal(player: ExoPlayer, track: Track) {
        val url = track.streamUrl
        if (url.isNullOrBlank()) {
            _playbackState.update {
                it.copy(isBuffering = false, errorMessage = "Missing Audius stream URL")
            }
            return
        }
        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .build()
            )
            .build()
        player.setMediaItem(mediaItem)
        player.prepare()
        player.play()
    }

    private fun startAudiusProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val p = audiusPlayer
                if (p != null && _playbackState.value.currentTrack?.source == TrackSource.AUDIUS) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val playing = p.isPlaying
                    _playbackState.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = p.duration.takeIf { d -> d > 0L } ?: it.durationMs,
                            audioLevels = if (playing) sampleLevels(pos) else emptyList()
                        )
                    }
                }
                delay(250L)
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
}
