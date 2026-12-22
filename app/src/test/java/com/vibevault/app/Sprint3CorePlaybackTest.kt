package com.vibevault.app

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.YouTubePlayerListener
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.data.local.PlaybackHistoryEntity
import com.vibevault.app.core.data.local.PlaylistWithCountRow
import com.vibevault.app.core.data.local.PlaylistEntity
import com.vibevault.app.core.data.local.PlaylistTrackCrossRef
import com.vibevault.app.core.data.local.QueueItemEntity
import com.vibevault.app.core.data.local.TrackEntity
import com.vibevault.app.core.data.local.VibeVaultDao
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.playback.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Sprint3CorePlaybackTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun track(idx: Int) = Track(
        id = "yt:s3_$idx",
        source = TrackSource.YOUTUBE,
        externalId = "vid_s3_$idx",
        title = "Sprint 3 Track $idx",
        artist = "Artist $idx",
        artworkUrl = "https://i.ytimg.com/vi/vid_s3_$idx/hqdefault.jpg",
        durationMs = 200_000L
    )

    private fun buildRepo(): OnlineMusicRepository = OnlineMusicRepository(
        dao = FakeDao(),
        youtubeClient = YouTubeDataApiClient(OkHttpClient(), apiKeyProvider = { "" }, ioDispatcher = testDispatcher)
    )

    @Test
    fun setPlaybackSpeed_appliesSupportedRatesAndReappliesOnPlayerReadyAndTrackChange() = runTest(testDispatcher) {
        val controller = PlaybackController(
            repository = buildRepo(),
            bufferingTimeoutMs = 0L,
            autoRetryDelayMs = 0L,
            ioDispatcher = testDispatcher
        )
        val player = RecordingPlayer()
        val t1 = track(1)
        val t2 = track(2)

        controller.setPlaybackSpeed(1.25f)
        assertEquals(1.25f, controller.playbackState.value.playbackSpeed, 0.001f)

        controller.youtubeBridge.listener.onReady(player)
        assertEquals(PlayerConstants.PlaybackRate.RATE_1_25, player.rates.last())

        controller.setPlaybackSpeed(0.5f)
        assertEquals(0.75f, controller.playbackState.value.playbackSpeed, 0.001f)
        assertEquals(PlayerConstants.PlaybackRate.RATE_0_75, player.rates.last())

        controller.setPlaybackSpeed(1.5f)
        assertEquals(1.5f, controller.playbackState.value.playbackSpeed, 0.001f)
        assertEquals(PlayerConstants.PlaybackRate.RATE_1_5, player.rates.last())

        controller.playTrack(t1, listOf(t1, t2))
        advanceUntilIdle()
        assertEquals(1.5f, controller.playbackState.value.playbackSpeed, 0.001f)
        assertEquals(PlayerConstants.PlaybackRate.RATE_1_5, player.rates.last())

        controller.setPlaybackSpeed(1.0f)
        assertEquals(1.0f, controller.playbackState.value.playbackSpeed, 0.001f)
        assertEquals(PlayerConstants.PlaybackRate.RATE_1, player.rates.last())
    }

    @Test
    fun sleepTimerMinutes_countsDownPausesAtZeroAndCanBeCancelled() = runTest(testDispatcher) {
        val controller = PlaybackController(
            repository = buildRepo(),
            bufferingTimeoutMs = 0L,
            autoRetryDelayMs = 0L,
            ioDispatcher = testDispatcher,
            sleepTimerTickMs = 60_000L
        )
        val player = RecordingPlayer()
        controller.youtubeBridge.listener.onReady(player)
        controller.playTrack(track(1), listOf(track(1)))
        controller.youtubeBridge.listener.onStateChange(player, PlayerConstants.PlayerState.PLAYING)
        advanceUntilIdle()

        controller.setSleepTimerMinutes(15)
        assertEquals(15 * 60_000L, controller.playbackState.value.sleepTimerRemainingMs)
        assertFalse(controller.playbackState.value.sleepTimerEndOfTrack)

        advanceTimeBy(5 * 60_000L)
        runCurrent()
        assertEquals(10 * 60_000L, controller.playbackState.value.sleepTimerRemainingMs)

        controller.setSleepTimerMinutes(null)
        assertNull(controller.playbackState.value.sleepTimerRemainingMs)
        assertEquals(0, player.pauseCount)

        controller.setSleepTimerMinutes(1)
        advanceTimeBy(60_000L)
        advanceUntilIdle()

        assertNull(controller.playbackState.value.sleepTimerRemainingMs)
        assertFalse(controller.playbackState.value.isPlaying)
        assertEquals(1, player.pauseCount)
        assertEquals(1, controller.telemetry.value.sleepTimerTriggers)
    }

    @Test
    fun sleepTimerEndOfTrack_stopsAtCurrentTrackEndWithoutAdvancingQueue() = runTest(testDispatcher) {
        val controller = PlaybackController(
            repository = buildRepo(),
            bufferingTimeoutMs = 0L,
            autoRetryDelayMs = 0L,
            ioDispatcher = testDispatcher
        )
        val player = RecordingPlayer()
        val t1 = track(1)
        val t2 = track(2)
        controller.youtubeBridge.listener.onReady(player)
        controller.playTrack(t1, listOf(t1, t2))
        controller.cycleRepeatMode() // RepeatMode.ALL
        assertEquals(RepeatMode.ALL, controller.playbackState.value.repeatMode)
        controller.youtubeBridge.listener.onStateChange(player, PlayerConstants.PlayerState.PLAYING)

        controller.setSleepTimerEndOfTrack()
        assertTrue(controller.playbackState.value.sleepTimerEndOfTrack)
        assertNull(controller.playbackState.value.sleepTimerRemainingMs)

        controller.youtubeBridge.listener.onStateChange(player, PlayerConstants.PlayerState.ENDED)
        advanceUntilIdle()

        assertEquals(t1.id, controller.playbackState.value.currentTrack?.id)
        assertFalse(controller.playbackState.value.isPlaying)
        assertFalse(controller.playbackState.value.sleepTimerEndOfTrack)
        assertEquals(1, controller.telemetry.value.sleepTimerTriggers)
        assertTrue(player.loadedVideos.none { it.first == t2.externalId })
    }

    @Test
    fun stallRecoveryWatchdog_reloadsPreservingPositionAfter6sMidTrackBufferingStall() = runTest(testDispatcher) {
        val controller = PlaybackController(
            repository = buildRepo(),
            bufferingTimeoutMs = 15_000L,
            autoRetryDelayMs = 0L,
            ioDispatcher = testDispatcher,
            stallRecoveryTimeoutMs = 6_000L
        )
        val player = RecordingPlayer()
        val t1 = track(1)
        controller.youtubeBridge.listener.onReady(player)
        controller.playTrack(t1, listOf(t1))
        controller.youtubeBridge.listener.onStateChange(player, PlayerConstants.PlayerState.PLAYING)
        controller.youtubeBridge.listener.onCurrentSecond(player, 42.5f)
        advanceUntilIdle()

        controller.youtubeBridge.listener.onStateChange(player, PlayerConstants.PlayerState.BUFFERING)
        advanceTimeBy(5_900L)
        assertEquals(1, player.loadedVideos.size)

        advanceTimeBy(200L)
        assertEquals(2, player.loadedVideos.size)
        assertEquals(t1.externalId, player.loadedVideos.last().first)
        assertEquals(42.5f, player.loadedVideos.last().second, 0.1f)
        assertEquals(1, controller.telemetry.value.stallRecoveriesAttempted)

        controller.youtubeBridge.listener.onStateChange(player, PlayerConstants.PlayerState.PLAYING)
        assertEquals(1, controller.telemetry.value.stallRecoveriesSucceeded)
    }

    @Test
    fun queueMutation_preloadsNextTwoThumbnailsImmediately() = runTest(testDispatcher) {
        val preloadedUrls = mutableListOf<String>()
        val controller = PlaybackController(
            repository = buildRepo(),
            bufferingTimeoutMs = 0L,
            autoRetryDelayMs = 0L,
            ioDispatcher = testDispatcher,
            onThumbnailPreload = { preloadedUrls.add(it) }
        )
        val t1 = track(1)
        val t2 = track(2)
        val t3 = track(3)
        val t4 = track(4)

        controller.playTrack(t1, listOf(t1))
        advanceUntilIdle()
        assertTrue(preloadedUrls.isEmpty())

        controller.addToQueue(t2)
        controller.addToQueue(t3)
        controller.addToQueue(t4)
        advanceUntilIdle()

        assertTrue(t2.artworkUrl in preloadedUrls)
        assertTrue(t3.artworkUrl in preloadedUrls)
        assertFalse(t4.artworkUrl in preloadedUrls)
    }

    private class RecordingPlayer : YouTubePlayer {
        val loadedVideos = mutableListOf<Pair<String, Float>>()
        val rates = mutableListOf<PlayerConstants.PlaybackRate>()
        var pauseCount = 0

        override fun loadVideo(videoId: String, startSeconds: Float) {
            loadedVideos.add(videoId to startSeconds)
        }
        override fun cueVideo(videoId: String, startSeconds: Float) = Unit
        override fun play() = Unit
        override fun pause() { pauseCount++ }
        override fun nextVideo() = Unit
        override fun previousVideo() = Unit
        override fun playVideoAt(index: Int) = Unit
        override fun setLoop(loop: Boolean) = Unit
        override fun setShuffle(shuffle: Boolean) = Unit
        override fun mute() = Unit
        override fun unMute() = Unit
        override fun isMutedAsync(callback: com.pierfrancescosoffritti.androidyoutubeplayer.core.player.BooleanProvider) = Unit
        override fun setVolume(volumePercent: Int) = Unit
        override fun seekTo(time: Float) = Unit
        override fun setPlaybackRate(playbackRate: PlayerConstants.PlaybackRate) {
            rates.add(playbackRate)
        }
        override fun addListener(listener: YouTubePlayerListener): Boolean = true
        override fun removeListener(listener: YouTubePlayerListener): Boolean = true
    }

    private class FakeDao : VibeVaultDao {
        private val tracks = MutableStateFlow<Map<String, TrackEntity>>(emptyMap())
        private val queue = mutableListOf<QueueItemEntity>()
        override suspend fun upsertTrack(track: TrackEntity) { tracks.value = tracks.value + (track.id to track) }
        override suspend fun upsertTracks(tracks: List<TrackEntity>) { this.tracks.value = this.tracks.value + tracks.associateBy { it.id } }
        override suspend fun getTrackById(trackId: String): TrackEntity? = tracks.value[trackId]
        override fun observeLikedTracks(): Flow<List<TrackEntity>> = tracks.map { it.values.filter { t -> t.isLiked } }
        override fun observeLikedTrackIds(): Flow<List<String>> = tracks.map { it.values.filter { t -> t.isLiked }.map { t -> t.id } }
        override fun observeRecentlyPlayed(limit: Int): Flow<List<TrackEntity>> = MutableStateFlow(emptyList())
        override fun observeMostPlayed(limit: Int): Flow<List<TrackEntity>> = MutableStateFlow(emptyList())
        override suspend fun searchSavedTracksFts(ftsQuery: String, limit: Int): List<TrackEntity> = emptyList()
        override suspend fun setTrackLiked(trackId: String, liked: Boolean) { tracks.value[trackId]?.let { tracks.value = tracks.value + (trackId to it.copy(isLiked = liked)) } }
        override suspend fun setDominantColor(trackId: String, argb: Int) = Unit
        override suspend fun recordTrackPlay(trackId: String, playedAt: Long) = Unit
        override suspend fun insertHistory(entry: PlaybackHistoryEntity) = Unit
        override suspend fun createPlaylist(playlist: PlaylistEntity): Long = 1L
        override suspend fun deletePlaylist(playlistId: Long) = Unit
        override suspend fun touchPlaylist(playlistId: Long, updatedAt: Long) = Unit
        override fun observePlaylistsWithCount(): Flow<List<PlaylistWithCountRow>> = MutableStateFlow(emptyList())
        override suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef) = Unit
        override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) = Unit
        override suspend fun nextPlaylistPosition(playlistId: Long): Int = 0
        override fun observePlaylistTracks(playlistId: Long): Flow<List<TrackEntity>> = MutableStateFlow(emptyList())
        override suspend fun clearQueue() { queue.clear() }
        override suspend fun insertQueueItems(items: List<QueueItemEntity>) { queue.addAll(items) }
        override fun observeQueueTracks(): Flow<List<TrackEntity>> = MutableStateFlow(emptyList())
        override suspend fun getQueueTracksOnce(): List<TrackEntity> = queue.mapNotNull { tracks.value[it.trackId] }
        override fun observeOfflineTracks(): Flow<List<TrackEntity>> = MutableStateFlow(emptyList())
        override suspend fun deleteTrackById(trackId: String) { tracks.value = tracks.value - trackId }
        override suspend fun removeTrackFromQueue(trackId: String) = Unit
    }
}
