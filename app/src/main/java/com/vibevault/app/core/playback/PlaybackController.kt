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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Unified PlaybackController coordinating:
 * - Official visible YouTube IFrame Player for TrackSource.YOUTUBE
 * - Media3 ExoPlayer (foreground MediaSessionService) for TrackSource.AUDIUS
 *
 * Exposes immutable StateFlow<PlaybackState> and StateFlow<QueueState> for Vayne's Compose UI.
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

    val youtubeBridge = YouTubePlayerBridge(
        onStateChanged = { isPlaying, isBuffering ->
            if (_playbackState.value.currentTrack?.source == TrackSource.YOUTUBE) {
                _playbackState.update {
                    it.copy(isPlaying = isPlaying, isBuffering = isBuffering, errorMessage = null)
                }
            }
        },
        onProgressChanged = { posMs, durMs ->
            if (_playbackState.value.currentTrack?.source == TrackSource.YOUTUBE) {
                _playbackState.update {
                    it.copy(
                        positionMs = posMs,
                        durationMs = if (durMs > 0L) durMs else it.durationMs
                    )
                }
            }
        },
        onTrackEnded = { handleTrackEnded() },
        onError = { msg ->
            _playbackState.update { it.copy(isPlaying = false, isBuffering = false, errorMessage = msg) }
        }
    )

    private val audiusListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (_playbackState.value.currentTrack?.source == TrackSource.AUDIUS) {
                _playbackState.update { it.copy(isPlaying = isPlaying) }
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
        val normalizedQueue = if (queue.any { it.id == track.id }) queue else listOf(track) + queue
        val idx = normalizedQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        _queueState.value = QueueState(items = normalizedQueue, currentIndex = idx)
        startTrackAtCurrentIndex()
    }

    fun togglePlayPause() {
        val state = _playbackState.value
        val track = state.currentTrack ?: return
        when (track.source) {
            TrackSource.YOUTUBE -> if (state.isPlaying) youtubeBridge.pause() else youtubeBridge.play()
            TrackSource.AUDIUS -> {
                val p = audiusPlayer ?: return
                if (p.isPlaying) p.pause() else p.play()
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
        val nextIndex = when {
            q.currentIndex + 1 < q.items.size -> q.currentIndex + 1
            _playbackState.value.repeatMode == RepeatMode.ALL -> 0
            else -> return
        }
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
        _playbackState.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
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
        val track = _queueState.value.currentTrack ?: return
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
                errorMessage = null
            )
        }

        when (track.source) {
            TrackSource.YOUTUBE -> {
                // Pause Audius ExoPlayer before starting YouTube IFrame Player
                audiusPlayer?.pause()
                youtubeBridge.loadVideo(track.externalId)
            }
            TrackSource.AUDIUS -> {
                // Pause YouTube IFrame Player before starting Audius ExoPlayer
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
                    _playbackState.update {
                        it.copy(
                            positionMs = p.currentPosition.coerceAtLeast(0L),
                            durationMs = p.duration.takeIf { d -> d > 0L } ?: it.durationMs
                        )
                    }
                }
                delay(500L)
            }
        }
    }
}
