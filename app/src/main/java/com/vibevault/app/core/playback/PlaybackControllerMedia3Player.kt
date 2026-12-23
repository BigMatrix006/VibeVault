package com.vibevault.app.core.playback

import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.vibevault.app.core.model.PlaybackState
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Media3 [SimpleBasePlayer] adapter that exposes [PlaybackController] to a [androidx.media3.session.MediaSession].
 * System media controls, notifications, and connected controllers drive the same YouTube / offline
 * playback pipeline the Compose UI already uses.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackControllerMedia3Player(
    private val playbackController: PlaybackController,
    looper: Looper = Looper.getMainLooper()
) : SimpleBasePlayer(looper) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val collectJob: Job = scope.launch {
        combine(
            playbackController.playbackState,
            playbackController.queueState
        ) { playback, queue -> playback to queue }
            .collect { invalidateState() }
    }

    override fun getState(): State {
        val playback = playbackController.playbackState.value
        val queue = playbackController.queueState.value
        val playlist = queue.items.mapIndexed { index, track -> mediaItemData(index, track, playback) }
        val commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_RELEASE,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_SET_REPEAT_MODE,
                Player.COMMAND_SET_SHUFFLE_MODE,
                Player.COMMAND_SET_SPEED_AND_PITCH,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM
            )
        if (queue.hasNext || playback.repeatMode == RepeatMode.ALL) {
            commands.add(Player.COMMAND_SEEK_TO_NEXT)
            commands.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
        if (queue.hasPrevious || playback.positionMs > 0L) {
            commands.add(Player.COMMAND_SEEK_TO_PREVIOUS)
            commands.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }

        val playbackState = when {
            playlist.isEmpty() -> Player.STATE_IDLE
            playback.isBuffering -> Player.STATE_BUFFERING
            playback.currentTrack != null -> Player.STATE_READY
            else -> Player.STATE_IDLE
        }
        val currentIndex = when {
            playlist.isEmpty() -> C.INDEX_UNSET
            queue.currentIndex in playlist.indices -> queue.currentIndex
            else -> 0
        }

        return State.Builder()
            .setAvailableCommands(commands.build())
            .setPlayWhenReady(
                playback.isPlaying,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
            )
            .setPlaybackState(playbackState)
            .setPlaylist(playlist)
            .setCurrentMediaItemIndex(currentIndex)
            .setContentPositionMs(playback.positionMs.coerceAtLeast(0L))
            .setRepeatMode(playback.repeatMode.toMedia3RepeatMode())
            .setShuffleModeEnabled(playback.shuffleEnabled)
            .setPlaybackParameters(PlaybackParameters(playback.playbackSpeed))
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val playing = playbackController.playbackState.value.isPlaying
        if (playWhenReady != playing) {
            playbackController.togglePlayPause()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        val state = playbackController.playbackState.value
        if (state.currentTrack == null && playbackController.queueState.value.currentTrack != null) {
            playbackController.togglePlayPause()
        } else if (state.currentTrack != null && !state.isPlaying && !state.isBuffering) {
            playbackController.togglePlayPause()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        if (playbackController.playbackState.value.isPlaying) {
            playbackController.togglePlayPause()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        collectJob.cancel()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        playbackController.setRepeatMode(repeatMode.toAppRepeatMode())
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        playbackController.setShuffleEnabled(shuffleModeEnabled)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        playbackController.setPlaybackSpeed(playbackParameters.speed)
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int
    ): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
                playbackController.skipNext()
            }
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                playbackController.skipPrevious()
            }
            Player.COMMAND_SEEK_TO_MEDIA_ITEM -> {
                playbackController.playQueueIndex(mediaItemIndex)
                if (positionMs > 0L) playbackController.seekTo(positionMs)
            }
            else -> playbackController.seekTo(positionMs.coerceAtLeast(0L))
        }
        return Futures.immediateVoidFuture()
    }

    private fun mediaItemData(
        index: Int,
        track: Track,
        playback: PlaybackState
    ): MediaItemData {
        val durationMs = when {
            playback.currentTrack?.id == track.id && playback.durationMs > 0L -> playback.durationMs
            track.durationMs > 0L -> track.durationMs
            else -> 0L
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.artworkUrl?.let(Uri::parse))
            .setIsPlayable(true)
            .build()
        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(track.shareableUrl() ?: track.localFilePath)
            .setMediaMetadata(metadata)
            .build()
        val durationUs = if (durationMs > 0L) durationMs * 1_000L else C.TIME_UNSET
        return MediaItemData.Builder(index.toString() + ":" + track.id)
            .setMediaItem(mediaItem)
            .setMediaMetadata(metadata)
            .setDurationUs(durationUs)
            .setIsSeekable(durationMs > 0L)
            .build()
    }

    companion object {
        fun RepeatMode.toMedia3RepeatMode(): Int = when (this) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }

        fun Int.toAppRepeatMode(): RepeatMode = when (this) {
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            else -> RepeatMode.OFF
        }
    }
}
