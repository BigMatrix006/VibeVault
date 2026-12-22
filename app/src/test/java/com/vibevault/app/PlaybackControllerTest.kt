package com.vibevault.app

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.BooleanProvider
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.YouTubePlayerListener
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.data.local.PlaybackHistoryEntity
import com.vibevault.app.core.data.local.PlaylistEntity
import com.vibevault.app.core.data.local.PlaylistTrackCrossRef
import com.vibevault.app.core.data.local.PlaylistWithCountRow
import com.vibevault.app.core.data.local.QueueItemEntity
import com.vibevault.app.core.data.local.TrackEntity
import com.vibevault.app.core.data.local.VibeVaultDao
import com.vibevault.app.core.data.local.toEntity
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.playback.PlaybackController
import com.vibevault.app.core.playback.YouTubePlayerBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Real-behavior tests for PlaybackController queue/shuffle/repeat logic and the
 * YouTubePlayerBridge, driven through the bridge's real listener callbacks with an
 * in-memory recording YouTubePlayer and an in-memory Room DAO.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackControllerTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var dao: InMemoryDao
    private lateinit var repository: OnlineMusicRepository
    private lateinit var controller: PlaybackController
    private lateinit var player: RecordingPlayer

    private fun track(n: Int, liked: Boolean = false) = Track(
        id = "yt:vid$n",
        source = TrackSource.YOUTUBE,
        externalId = "vid$n",
        title = "Song $n",
        artist = "Artist $n",
        durationMs = 180_000L,
        isLiked = liked
    )

    private val t1 = track(1)
    private val t2 = track(2)
    private val t3 = track(3)
    private val t4 = track(4)
    private val four = listOf(t1, t2, t3, t4)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        dao = InMemoryDao()
        repository = OnlineMusicRepository(dao, YouTubeDataApiClient(OkHttpClient(), apiKeyProvider = { "" }))
        controller = PlaybackController(repository)
        player = RecordingPlayer()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun bufferingWatchdog_clearsSpinnerAndSurfacesRecoverableErrorWhenStalled() = runTest(dispatcher) {
        val fastController = PlaybackController(repository, bufferingTimeoutMs = 50L)
        fastController.playTrack(t1, four)
        assertTrue(fastController.playbackState.value.isBuffering)
        assertNull(fastController.playbackState.value.errorMessage)

        advanceTimeBy(150L)
        val stalled = fastController.playbackState.value
        assertFalse(stalled.isBuffering)
        assertFalse(stalled.isPlaying)
        assertTrue(stalled.errorMessage.orEmpty().contains("Retry", ignoreCase = true))
    }

    @Test
    fun retryAndTogglePlayPauseOnError_reloadsCurrentTrackAndClearsError() {
        attachPlayer()
        controller.playTrack(t1, four)
        controller.youtubeBridge.listener.onError(
            player,
            PlayerConstants.PlayerError.HTML_5_PLAYER
        )
        assertNotNull(controller.playbackState.value.errorMessage)
        assertFalse(controller.playbackState.value.isBuffering)

        val loadsBefore = player.loaded.size
        controller.togglePlayPause()
        assertEquals(loadsBefore + 1, player.loaded.size)
        assertNull(controller.playbackState.value.errorMessage)
        assertTrue(controller.playbackState.value.isBuffering)
    }

    private fun attachPlayer() {
        controller.youtubeBridge.listener.onReady(player)
    }

    private fun stateChange(s: PlayerConstants.PlayerState) {
        controller.youtubeBridge.listener.onStateChange(player, s)
    }

    private fun ids() = controller.queueState.value.items.map { it.id }
    private fun index() = controller.queueState.value.currentIndex
    private fun currentId() = controller.playbackState.value.currentTrack?.id

    // ---------- Queue basics & bounds ----------

    @Test
    fun playTrack_setsQueueAndCurrentIndexAndLoadsVideo() {
        attachPlayer()
        controller.playTrack(t3, four)
        assertEquals(listOf("yt:vid1", "yt:vid2", "yt:vid3", "yt:vid4"), ids())
        assertEquals(2, index())
        assertEquals("yt:vid3", currentId())
        assertEquals("vid3", player.loaded.last())
        assertTrue(controller.playbackState.value.isBuffering)
        assertEquals(180_000L, controller.playbackState.value.durationMs)
    }

    @Test
    fun playTrack_prependsTrackWhenMissingFromProvidedQueue() {
        controller.playTrack(t4, listOf(t1, t2))
        assertEquals(listOf("yt:vid4", "yt:vid1", "yt:vid2"), ids())
        assertEquals(0, index())
    }

    @Test
    fun bridge_queuesVideoUntilVisiblePlayerReadyThenLoadsIt() {
        controller.playTrack(t2, four)
        assertTrue(player.loaded.isEmpty())
        attachPlayer()
        assertEquals(listOf("vid2"), player.loaded)
    }

    @Test
    fun playQueueIndex_ignoresOutOfBoundsAndJumpsToValidIndex() {
        attachPlayer()
        controller.playTrack(t1, four)
        controller.playQueueIndex(-1)
        controller.playQueueIndex(4)
        controller.playQueueIndex(99)
        assertEquals(0, index())
        assertEquals("yt:vid1", currentId())

        controller.playQueueIndex(3)
        assertEquals(3, index())
        assertEquals("yt:vid4", currentId())
        assertEquals("vid4", player.loaded.last())
    }

    @Test
    fun addToQueue_appendsAndSelectsFirstItemWhenQueueWasEmpty() {
        controller.addToQueue(t1)
        assertEquals(listOf("yt:vid1"), ids())
        assertEquals(0, index())
        controller.addToQueue(t2)
        assertEquals(listOf("yt:vid1", "yt:vid2"), ids())
        assertEquals(0, index())
        assertNull("Adding to an idle queue should not auto-start playback", currentId())

        controller.togglePlayPause()
        assertEquals("yt:vid1", currentId())
    }

    @Test
    fun removeFromQueue_ignoresInvalidIndex() {
        controller.playTrack(t1, four)
        controller.removeFromQueue(-1)
        controller.removeFromQueue(4)
        assertEquals(4, ids().size)
    }

    @Test
    fun removeFromQueue_beforeCurrentShiftsIndexDownAndKeepsCurrentTrack() {
        controller.playTrack(t3, four)
        controller.removeFromQueue(0)
        assertEquals(listOf("yt:vid2", "yt:vid3", "yt:vid4"), ids())
        assertEquals(1, index())
        assertEquals("yt:vid3", controller.queueState.value.currentTrack?.id)
    }

    @Test
    fun removeFromQueue_afterCurrentKeepsIndex() {
        controller.playTrack(t2, four)
        controller.removeFromQueue(3)
        assertEquals(listOf("yt:vid1", "yt:vid2", "yt:vid3"), ids())
        assertEquals(1, index())
    }

    @Test
    fun removeFromQueue_currentStartsNextTrackOrClampsAtEnd() {
        attachPlayer()
        controller.playTrack(t2, four)
        controller.removeFromQueue(1)
        assertEquals(listOf("yt:vid1", "yt:vid3", "yt:vid4"), ids())
        assertEquals(1, index())
        assertEquals("yt:vid3", currentId())
        assertEquals("vid3", player.loaded.last())

        controller.playQueueIndex(2) // last item
        controller.removeFromQueue(2)
        assertEquals(listOf("yt:vid1", "yt:vid3"), ids())
        assertEquals(1, index())
        assertEquals("yt:vid3", currentId())
    }

    @Test
    fun removeFromQueue_lastRemainingItemClearsQueue() {
        controller.playTrack(t1)
        controller.removeFromQueue(0)
        assertTrue(ids().isEmpty())
        assertEquals(-1, index())
        assertNull(controller.queueState.value.currentTrack)
    }

    @Test
    fun reorderQueue_keepsCurrentlyPlayingTrackSelected() {
        controller.playTrack(t2, four) // current index 1

        controller.reorderQueue(1, 3) // move current to end
        assertEquals(listOf("yt:vid1", "yt:vid3", "yt:vid4", "yt:vid2"), ids())
        assertEquals("yt:vid2", controller.queueState.value.currentTrack?.id)
        assertEquals(3, index())

        controller.reorderQueue(0, 3) // move first to end, current shifts left
        assertEquals(listOf("yt:vid3", "yt:vid4", "yt:vid2", "yt:vid1"), ids())
        assertEquals("yt:vid2", controller.queueState.value.currentTrack?.id)

        controller.reorderQueue(3, 0) // move last to front, current shifts right
        assertEquals(listOf("yt:vid1", "yt:vid3", "yt:vid4", "yt:vid2"), ids())
        assertEquals("yt:vid2", controller.queueState.value.currentTrack?.id)

        controller.reorderQueue(0, 1) // move before current across it
        assertEquals(listOf("yt:vid3", "yt:vid1", "yt:vid4", "yt:vid2"), ids())
        assertEquals("yt:vid2", controller.queueState.value.currentTrack?.id)
    }

    @Test
    fun reorderQueue_ignoresOutOfBoundsAndNoOpMoves() {
        controller.playTrack(t2, four)
        val before = ids()
        controller.reorderQueue(-1, 2)
        controller.reorderQueue(0, 4)
        controller.reorderQueue(2, 2)
        assertEquals(before, ids())
        assertEquals(1, index())
    }

    // ---------- Next / previous / repeat ----------

    @Test
    fun skipNext_advancesAndStopsAtEndWhenRepeatOff() {
        controller.playTrack(t3, four)
        controller.skipNext()
        assertEquals(3, index())
        controller.skipNext()
        assertEquals("Repeat OFF must not wrap past the last track", 3, index())
        assertEquals("yt:vid4", currentId())
    }

    @Test
    fun skipNext_wrapsToStartWhenRepeatAll() {
        controller.playTrack(t4, four)
        controller.cycleRepeatMode() // OFF -> ALL
        assertEquals(RepeatMode.ALL, controller.playbackState.value.repeatMode)
        controller.skipNext()
        assertEquals(0, index())
        assertEquals("yt:vid1", currentId())
    }

    @Test
    fun skipNext_onEmptyQueueIsSafeNoOp() {
        controller.skipNext()
        controller.skipPrevious()
        assertEquals(-1, index())
        assertNull(currentId())
    }

    @Test
    fun cycleRepeatMode_cyclesOffAllOneOff() {
        assertEquals(RepeatMode.OFF, controller.playbackState.value.repeatMode)
        controller.cycleRepeatMode()
        assertEquals(RepeatMode.ALL, controller.playbackState.value.repeatMode)
        controller.cycleRepeatMode()
        assertEquals(RepeatMode.ONE, controller.playbackState.value.repeatMode)
        controller.cycleRepeatMode()
        assertEquals(RepeatMode.OFF, controller.playbackState.value.repeatMode)
    }

    @Test
    fun skipPrevious_goesBackWhenNearStartButRestartsWhenPastThreeSeconds() {
        attachPlayer()
        controller.playTrack(t1, four)
        controller.playQueueIndex(2)

        controller.youtubeBridge.listener.onCurrentSecond(player, 1.5f)
        controller.skipPrevious()
        assertEquals(1, index())

        controller.skipPrevious()
        controller.skipPrevious()
        assertEquals("Previous at the first track stays at 0", 0, index())

        controller.youtubeBridge.listener.onCurrentSecond(player, 10f)
        assertEquals(10_000L, controller.playbackState.value.positionMs)
        controller.skipPrevious()
        assertEquals(0, index())
        assertEquals(0L, controller.playbackState.value.positionMs)
        assertEquals(0f, player.seeks.last(), 0.001f)
    }

    @Test
    fun trackEnded_repeatOneReplaysSameTrack() {
        attachPlayer()
        controller.playTrack(t2, four)
        controller.cycleRepeatMode()
        controller.cycleRepeatMode() // ONE
        player.loaded.clear()
        stateChange(PlayerConstants.PlayerState.ENDED)
        assertEquals(1, index())
        assertEquals(listOf("vid2"), player.loaded)
    }

    @Test
    fun trackEnded_repeatOffAdvancesThenStopsAtLastTrack() {
        attachPlayer()
        controller.playTrack(t3, four)
        stateChange(PlayerConstants.PlayerState.ENDED)
        assertEquals(3, index())
        stateChange(PlayerConstants.PlayerState.ENDED)
        assertEquals(3, index())
        assertFalse(controller.playbackState.value.isPlaying)
    }

    @Test
    fun trackEnded_repeatAllWrapsFromLastToFirst() {
        attachPlayer()
        controller.playTrack(t4, four)
        controller.cycleRepeatMode() // ALL
        stateChange(PlayerConstants.PlayerState.ENDED)
        assertEquals(0, index())
        assertEquals("vid1", player.loaded.last())
    }

    // ---------- Shuffle ----------

    @Test
    fun shuffle_visitsEveryTrackExactlyOnceThenStopsWhenRepeatOff() {
        controller.playTrack(t1, four)
        controller.toggleShuffle()
        assertTrue(controller.playbackState.value.shuffleEnabled)

        val visited = mutableListOf(index())
        repeat(3) {
            controller.skipNext()
            visited += index()
        }
        assertEquals("Shuffle must play each queue item once before repeating", setOf(0, 1, 2, 3), visited.toSet())
        assertEquals(4, visited.size)

        val last = index()
        controller.skipNext()
        assertEquals("Shuffle exhausted with repeat OFF should stop", last, index())
    }

    @Test
    fun shuffle_repeatAllReshufflesWithoutImmediatelyRepeatingCurrent() {
        controller.playTrack(t1, four)
        controller.toggleShuffle()
        controller.cycleRepeatMode() // ALL
        repeat(3) { controller.skipNext() }
        val beforeWrap = index()
        controller.skipNext()
        assertTrue(index() in four.indices)
        assertTrue("Reshuffle should not replay the same track immediately", index() != beforeWrap)

        // New shuffle cycle again covers all items
        val cycle = mutableSetOf(index())
        repeat(3) {
            controller.skipNext()
            cycle += index()
        }
        assertEquals(setOf(0, 1, 2, 3), cycle)
    }

    @Test
    fun shuffle_singleItemQueueFallsBackToSequentialRules() {
        controller.playTrack(t1)
        controller.toggleShuffle()
        controller.skipNext()
        assertEquals(0, index())
        controller.cycleRepeatMode() // ALL
        controller.skipNext()
        assertEquals(0, index())
    }

    @Test
    fun toggleShuffle_offRestoresSequentialOrder() {
        controller.playTrack(t1, four)
        controller.toggleShuffle()
        controller.toggleShuffle()
        assertFalse(controller.playbackState.value.shuffleEnabled)
        controller.skipNext()
        assertEquals(1, index())
    }

    // ---------- Playback state transitions ----------

    @Test
    fun bridgeStateChanges_drivePlayingBufferingPausedAndVisualizer() {
        attachPlayer()
        controller.playTrack(t1, four)

        stateChange(PlayerConstants.PlayerState.PLAYING)
        assertTrue(controller.playbackState.value.isPlaying)
        assertFalse(controller.playbackState.value.isBuffering)
        assertEquals(12, controller.playbackState.value.audioLevels.size)
        assertTrue(controller.playbackState.value.audioLevels.all { it in 0.12f..1.0f })

        stateChange(PlayerConstants.PlayerState.BUFFERING)
        assertFalse(controller.playbackState.value.isPlaying)
        assertTrue(controller.playbackState.value.isBuffering)

        stateChange(PlayerConstants.PlayerState.PLAYING)
        stateChange(PlayerConstants.PlayerState.PAUSED)
        assertFalse(controller.playbackState.value.isPlaying)
        assertTrue(controller.playbackState.value.audioLevels.isEmpty())
    }

    @Test
    fun bridgeProgress_reportsPositionAndDuration() {
        attachPlayer()
        controller.playTrack(t1, four)
        controller.youtubeBridge.listener.onVideoDuration(player, 245.5f)
        controller.youtubeBridge.listener.onCurrentSecond(player, 12f)
        assertEquals(12_000L, controller.playbackState.value.positionMs)
        assertEquals(245_500L, controller.playbackState.value.durationMs)
    }

    @Test
    fun bridgeError_surfacesMessageAndStopsPlayback() {
        attachPlayer()
        controller.playTrack(t1, four)
        stateChange(PlayerConstants.PlayerState.PLAYING)
        controller.youtubeBridge.listener.onError(player, PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER)
        val s = controller.playbackState.value
        assertFalse(s.isPlaying)
        assertFalse(s.isBuffering)
        assertTrue(s.audioLevels.isEmpty())
        assertTrue(s.errorMessage.orEmpty().contains("embedded playback", ignoreCase = true))

        controller.skipNext()
        assertNull("Starting a new track clears the previous error", controller.playbackState.value.errorMessage)
    }

    @Test
    fun togglePlayPause_delegatesToBridgeAndIgnoresIdleEmptyState() {
        attachPlayer()
        controller.togglePlayPause()
        assertTrue(player.commands.isEmpty())

        controller.playTrack(t1, four)
        stateChange(PlayerConstants.PlayerState.PLAYING)
        controller.togglePlayPause()
        assertEquals("pause", player.commands.last())

        stateChange(PlayerConstants.PlayerState.PAUSED)
        controller.togglePlayPause()
        assertEquals("play", player.commands.last())
    }

    @Test
    fun seekTo_clampsNegativeAndIgnoresWhenNothingLoaded() {
        attachPlayer()
        controller.seekTo(5_000L)
        assertTrue(player.seeks.isEmpty())

        controller.playTrack(t1, four)
        controller.seekTo(-250L)
        assertEquals(0L, controller.playbackState.value.positionMs)
        controller.seekTo(42_000L)
        assertEquals(42_000L, controller.playbackState.value.positionMs)
        assertEquals(42f, player.seeks.last(), 0.001f)
    }

    @Test
    fun bridgeDetach_pausesAndDefersNextLoadUntilReattached() {
        attachPlayer()
        controller.playTrack(t1, four)
        val bridge: YouTubePlayerBridge = controller.youtubeBridge
        bridge.detach()
        assertEquals("pause", player.commands.last())

        bridge.loadVideo("vid9")
        assertFalse(player.loaded.contains("vid9"))
        val second = RecordingPlayer()
        bridge.listener.onReady(second)
        assertEquals(listOf("vid9"), second.loaded)
    }

    @Test
    fun likedState_syncsFromVaultIntoCurrentTrackAndQueue() {
        val likedFlowDao = dao
        controller.playTrack(t1, four)
        likedFlowDao.setLiked("yt:vid1", true)
        likedFlowDao.setLiked("yt:vid3", true)
        assertTrue(controller.playbackState.value.currentTrack!!.isLiked)
        assertEquals(listOf(true, false, true, false), controller.queueState.value.items.map { it.isLiked })
    }
}

/** Recording fake of the official YouTube IFrame player interface. */
private class RecordingPlayer : YouTubePlayer {
    val loaded = mutableListOf<String>()
    val seeks = mutableListOf<Float>()
    val commands = mutableListOf<String>()

    override fun loadVideo(videoId: String, startSeconds: Float) { loaded += videoId }
    override fun cueVideo(videoId: String, startSeconds: Float) { commands += "cue" }
    override fun play() { commands += "play" }
    override fun pause() { commands += "pause" }
    override fun nextVideo() { commands += "next" }
    override fun previousVideo() { commands += "previous" }
    override fun playVideoAt(index: Int) { commands += "playAt" }
    override fun setLoop(loop: Boolean) {}
    override fun setShuffle(shuffle: Boolean) {}
    override fun mute() {}
    override fun unMute() {}
    override fun setVolume(volumePercent: Int) {}
    override fun seekTo(time: Float) { seeks += time }
    override fun setPlaybackRate(playbackRate: PlayerConstants.PlaybackRate) {}
    override fun isMutedAsync(callback: BooleanProvider) { callback.accept(false) }
    override fun addListener(listener: YouTubePlayerListener): Boolean = true
    override fun removeListener(listener: YouTubePlayerListener): Boolean = true
}

/** Minimal in-memory implementation of the Room DAO used by the repository. */
private class InMemoryDao : VibeVaultDao {
    private val tracks = MutableStateFlow<Map<String, TrackEntity>>(emptyMap())
    private var queue: List<QueueItemEntity> = emptyList()
    val history = mutableListOf<PlaybackHistoryEntity>()

    fun setLiked(id: String, liked: Boolean) {
        val existing = tracks.value[id] ?: TrackEntity(id = id, externalId = id.removePrefix("yt:"), title = id, artist = "")
        tracks.value = tracks.value + (id to existing.copy(isLiked = liked))
    }

    override suspend fun upsertTrack(track: TrackEntity) { tracks.value = tracks.value + (track.id to track) }
    override suspend fun upsertTracks(tracks: List<TrackEntity>) { tracks.forEach { upsertTrack(it) } }
    override suspend fun getTrackById(trackId: String): TrackEntity? = tracks.value[trackId]
    override fun observeLikedTracks(): Flow<List<TrackEntity>> = tracks.map { m -> m.values.filter { it.isLiked } }
    override fun observeLikedTrackIds(): Flow<List<String>> = tracks.map { m -> m.values.filter { it.isLiked }.map { it.id } }
    override fun observeRecentlyPlayed(limit: Int): Flow<List<TrackEntity>> =
        tracks.map { m -> m.values.filter { it.lastPlayedAt != null }.sortedByDescending { it.lastPlayedAt }.take(limit) }
    override fun observeMostPlayed(limit: Int): Flow<List<TrackEntity>> =
        tracks.map { m -> m.values.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(limit) }
    override suspend fun searchSavedTracksFts(ftsQuery: String, limit: Int): List<TrackEntity> = emptyList()
    override suspend fun setTrackLiked(trackId: String, liked: Boolean) = setLiked(trackId, liked)
    override suspend fun setDominantColor(trackId: String, argb: Int) {
        tracks.value[trackId]?.let { tracks.value = tracks.value + (trackId to it.copy(dominantColorArgb = argb)) }
    }
    override suspend fun recordTrackPlay(trackId: String, playedAt: Long) {
        tracks.value[trackId]?.let {
            tracks.value = tracks.value + (trackId to it.copy(playCount = it.playCount + 1, lastPlayedAt = playedAt))
        }
    }
    override suspend fun insertHistory(entry: PlaybackHistoryEntity) { history += entry }
    override suspend fun createPlaylist(playlist: PlaylistEntity): Long = 1L
    override suspend fun deletePlaylist(playlistId: Long) {}
    override suspend fun touchPlaylist(playlistId: Long, updatedAt: Long) {}
    override fun observePlaylistsWithCount(): Flow<List<PlaylistWithCountRow>> = MutableStateFlow(emptyList())
    override suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef) {}
    override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {}
    override suspend fun nextPlaylistPosition(playlistId: Long): Int = 0
    override fun observePlaylistTracks(playlistId: Long): Flow<List<TrackEntity>> = MutableStateFlow(emptyList())
    override suspend fun clearQueue() { queue = emptyList() }
    override suspend fun insertQueueItems(items: List<QueueItemEntity>) { queue = items }
    override fun observeQueueTracks(): Flow<List<TrackEntity>> = MutableStateFlow(emptyList())
    override suspend fun getQueueTracksOnce(): List<TrackEntity> = queue.mapNotNull { tracks.value[it.trackId] }
    override fun observeOfflineTracks(): Flow<List<TrackEntity>> = MutableStateFlow(emptyList())
    override suspend fun deleteTrackById(trackId: String) { tracks.value = tracks.value - trackId }
    override suspend fun removeTrackFromQueue(trackId: String) = Unit
}
