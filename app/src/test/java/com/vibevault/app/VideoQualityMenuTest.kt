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
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.model.VideoQuality
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.playback.PlaybackController
import com.vibevault.app.core.playback.YouTubePlayerBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class VideoQualityMenuTest {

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
        id = "yt:vq_$idx",
        source = TrackSource.YOUTUBE,
        externalId = "vid_vq_$idx",
        title = "Quality Track $idx",
        artist = "Artist $idx",
        artworkUrl = "https://i.ytimg.com/vi/vid_vq_$idx/hqdefault.jpg",
        durationMs = 200_000L
    )

    private fun buildRepo(): OnlineMusicRepository = OnlineMusicRepository(
        dao = FakeDao(),
        youtubeClient = YouTubeDataApiClient(OkHttpClient(), apiKeyProvider = { "" }, ioDispatcher = testDispatcher)
    )

    private fun controller() = PlaybackController(
        repository = buildRepo(),
        bufferingTimeoutMs = 0L,
        autoRetryDelayMs = 0L,
        ioDispatcher = testDispatcher
    )

    @Test
    fun videoQuality_mapsIframeStringsAndLibraryPlaybackQualityEnums() {
        assertEquals("default", VideoQuality.AUTO.iframeQuality)
        assertEquals("hd1080", VideoQuality.HD1080.iframeQuality)
        assertEquals("hd720", VideoQuality.HD720.iframeQuality)
        assertEquals("large", VideoQuality.LARGE_480.iframeQuality)
        assertEquals("medium", VideoQuality.MEDIUM_360.iframeQuality)
        assertEquals("small", VideoQuality.SMALL_240.iframeQuality)
        assertEquals("Auto (Recommended)", VideoQuality.AUTO.label)
        assertEquals("1080p HD", VideoQuality.HD1080.label)
        assertEquals("720p HD", VideoQuality.HD720.label)
        assertEquals("480p", VideoQuality.LARGE_480.label)
        assertEquals("360p", VideoQuality.MEDIUM_360.label)
        assertEquals(listOf(VideoQuality.AUTO, VideoQuality.HIGH_RES, VideoQuality.HD1440, VideoQuality.HD1080, VideoQuality.HD720, VideoQuality.LARGE_480, VideoQuality.MEDIUM_360), VideoQuality.MENU_OPTIONS)
        assertEquals("highres", VideoQuality.HIGH_RES.iframeQuality)
        assertEquals("hd1440", VideoQuality.HD1440.iframeQuality)
        assertEquals("4K / Highest", VideoQuality.HIGH_RES.label)
        assertEquals("1440p QHD", VideoQuality.HD1440.label)

        assertEquals(VideoQuality.HD1080, VideoQuality.fromIframeQuality("hd1080"))
        assertEquals(VideoQuality.HIGH_RES, VideoQuality.fromIframeQuality("highres"))
        assertEquals(VideoQuality.HD1440, VideoQuality.fromIframeQuality("hd1440"))
        assertEquals(VideoQuality.HD720, VideoQuality.fromIframeQuality("HD720"))
        assertEquals(VideoQuality.LARGE_480, VideoQuality.fromIframeQuality("large"))
        assertEquals(VideoQuality.MEDIUM_360, VideoQuality.fromIframeQuality("medium"))
        assertEquals(VideoQuality.SMALL_240, VideoQuality.fromIframeQuality("small"))
        assertEquals(VideoQuality.AUTO, VideoQuality.fromIframeQuality("default"))
        assertEquals(VideoQuality.AUTO, VideoQuality.fromIframeQuality(null))
        assertEquals(VideoQuality.AUTO, VideoQuality.fromIframeQuality("auto"))

        assertEquals(VideoQuality.HD1080, YouTubePlayerBridge.videoQualityFor(PlayerConstants.PlaybackQuality.HD1080))
        assertEquals(VideoQuality.HIGH_RES, YouTubePlayerBridge.videoQualityFor(PlayerConstants.PlaybackQuality.HIGH_RES))
        assertEquals(VideoQuality.HD720, YouTubePlayerBridge.videoQualityFor(PlayerConstants.PlaybackQuality.HD720))
        assertEquals(VideoQuality.LARGE_480, YouTubePlayerBridge.videoQualityFor(PlayerConstants.PlaybackQuality.LARGE))
        assertEquals(VideoQuality.MEDIUM_360, YouTubePlayerBridge.videoQualityFor(PlayerConstants.PlaybackQuality.MEDIUM))
        assertEquals(VideoQuality.SMALL_240, YouTubePlayerBridge.videoQualityFor(PlayerConstants.PlaybackQuality.SMALL))
        assertEquals(VideoQuality.AUTO, YouTubePlayerBridge.videoQualityFor(PlayerConstants.PlaybackQuality.DEFAULT))
        assertEquals(VideoQuality.AUTO, YouTubePlayerBridge.videoQualityFor(PlayerConstants.PlaybackQuality.UNKNOWN))
    }

    @Test
    fun qualityHintScript_usesOfficialIframeQualityCallsOnly() {
        val hd = YouTubePlayerBridge.qualityHintScript(VideoQuality.HD1080)
        assertTrue(hd.contains("player.setPlaybackQualityRange('hd1080', 'hd1080')"))
        assertTrue(hd.contains("player.setPlaybackQuality('hd1080')"))
        val auto = YouTubePlayerBridge.qualityHintScript(VideoQuality.AUTO)
        assertTrue(auto.contains("player.setPlaybackQualityRange('default')"))
        assertTrue(auto.contains("player.setPlaybackQuality('default')"))
        assertTrue(hd.contains("typeof player==='undefined'"))
    }

    @Test
    fun highestManualTier_requestsHighresThroughOfficialIframeCalls() {
        val highest = YouTubePlayerBridge.qualityHintScript(VideoQuality.HIGH_RES)
        assertTrue(highest.contains("player.setPlaybackQualityRange('highres', 'highres')"))
        assertTrue(highest.contains("player.setPlaybackQuality('highres')"))
        val qhd = YouTubePlayerBridge.qualityHintScript(VideoQuality.HD1440)
        assertTrue(qhd.contains("player.setPlaybackQualityRange('hd1440', 'hd1440')"))

        val controller = controller()
        val player = RecordingPlayer()
        val hints = mutableListOf<String>()
        controller.youtubeBridge.setQualityHintExecutor { hints += it }
        controller.youtubeBridge.listener.onReady(player)
        controller.setPreferredQuality(VideoQuality.HIGH_RES)
        assertEquals(VideoQuality.HIGH_RES, controller.playbackState.value.preferredQuality)
        assertTrue(hints.last().contains("'highres', 'highres'"))
        controller.youtubeBridge.listener.onPlaybackQualityChange(player, PlayerConstants.PlaybackQuality.HIGH_RES)
        assertEquals(VideoQuality.HIGH_RES, controller.playbackState.value.activeQuality)
    }

    @Test
    fun setPreferredQuality_updatesStateAndSendsHintThroughAttachedWebViewChannel() {
        val controller = controller()
        val player = RecordingPlayer()
        val hints = mutableListOf<String>()
        assertEquals(VideoQuality.AUTO, controller.playbackState.value.preferredQuality)
        assertEquals(VideoQuality.AUTO, controller.playbackState.value.activeQuality)

        controller.youtubeBridge.setQualityHintExecutor { hints += it }
        controller.youtubeBridge.listener.onReady(player)

        controller.setPreferredQuality(VideoQuality.HD720)
        assertEquals(VideoQuality.HD720, controller.playbackState.value.preferredQuality)
        assertEquals(1, hints.size)
        assertTrue(hints.last().contains("setPlaybackQualityRange('hd720', 'hd720')"))

        controller.setPreferredQuality(VideoQuality.AUTO)
        assertEquals(VideoQuality.AUTO, controller.playbackState.value.preferredQuality)
        assertTrue(hints.last().contains("setPlaybackQualityRange('default')"))
    }

    @Test
    fun setPreferredQuality_beforePlayerReady_isAppliedOnReady() {
        val controller = controller()
        val player = RecordingPlayer()
        val hints = mutableListOf<String>()
        controller.youtubeBridge.setQualityHintExecutor { hints += it }

        controller.setPreferredQuality(VideoQuality.HD1080)
        assertTrue(hints.isEmpty())

        controller.youtubeBridge.listener.onReady(player)
        assertEquals(1, hints.size)
        assertTrue(hints.single().contains("'hd1080'"))
    }

    @Test
    fun onPlaybackQualityChange_updatesActiveQualityFromRealYouTubeReport() {
        val controller = controller()
        val player = RecordingPlayer()
        controller.youtubeBridge.listener.onReady(player)
        controller.playTrack(track(1), listOf(track(1)))

        controller.youtubeBridge.listener.onPlaybackQualityChange(player, PlayerConstants.PlaybackQuality.HD1080)
        assertEquals(VideoQuality.HD1080, controller.playbackState.value.activeQuality)

        controller.youtubeBridge.listener.onPlaybackQualityChange(player, PlayerConstants.PlaybackQuality.MEDIUM)
        assertEquals(VideoQuality.MEDIUM_360, controller.playbackState.value.activeQuality)

        controller.setPreferredQuality(VideoQuality.HD720)
        // Preference never fakes the live quality: activeQuality only changes when YouTube reports.
        assertEquals(VideoQuality.MEDIUM_360, controller.playbackState.value.activeQuality)
        assertEquals(VideoQuality.HD720, controller.playbackState.value.preferredQuality)
    }

    @Test
    fun preferredQuality_persistsAndIsReappliedAcrossTrackChanges() = runTest(testDispatcher) {
        val controller = controller()
        val player = RecordingPlayer()
        val hints = mutableListOf<String>()
        val t1 = track(1)
        val t2 = track(2)
        controller.youtubeBridge.setQualityHintExecutor { hints += it }
        controller.youtubeBridge.listener.onReady(player)
        controller.playTrack(t1, listOf(t1, t2))
        advanceUntilIdle()

        controller.setPreferredQuality(VideoQuality.LARGE_480)
        val before = hints.size

        controller.youtubeBridge.listener.onPlaybackQualityChange(player, PlayerConstants.PlaybackQuality.LARGE)
        controller.skipNext()
        advanceUntilIdle()

        assertEquals(t2.externalId, player.loadedVideos.last().first)
        assertEquals(VideoQuality.LARGE_480, controller.playbackState.value.preferredQuality)
        // New track resets the live report until YouTube reports the new stream's quality.
        assertEquals(VideoQuality.AUTO, controller.playbackState.value.activeQuality)
        assertTrue(hints.size > before)
        assertTrue(hints.last().contains("setPlaybackQualityRange('large', 'large')"))
    }

    @Test
    fun videoQualityUi_isWiredWithSingleLinePillAndHonestCaption() {
        val components = File("src/main/java/com/vibevault/app/ui/components/PlayerComponents.kt").readText()
        val sheets = File("src/main/java/com/vibevault/app/ui/components/PlayerSheets.kt").readText()
        val app = File("src/main/java/com/vibevault/app/ui/VibeVaultApp.kt").readText()
        val overlay = components.substringAfter("private fun FullScreenVideoOverlay(")
        assertTrue(overlay.contains("onOpenVideoQuality()"))
        assertTrue(Regex("""text = qualityPillLabel,[\s\S]*?maxLines = 1,[\s\S]*?softWrap = false,[\s\S]*?overflow = TextOverflow\.Ellipsis""").containsMatchIn(overlay))
        assertTrue(components.contains("findYouTubeIFrameWebView(ytPlayerView)"))
        assertTrue(components.contains("webView.evaluateJavascript(script, null)"))
        assertTrue(sheets.contains("fun VideoQualitySheet("))
        assertTrue(sheets.contains("Live stream: "))
        assertTrue(sheets.contains("YouTube's adaptive player may step down quality on slower connections."))
        assertTrue(app.contains("onSelectQuality = { container.playbackController.setPreferredQuality(it) }"))
        assertFalse(components.contains("TODO"))
    }

    @Test
    fun landscapeFill_scalesWideScreensOnlyAndKeepsPortraitUntouched() {
        val components = File("src/main/java/com/vibevault/app/ui/components/PlayerComponents.kt").readText()
        val activity = File("src/main/java/com/vibevault/app/MainActivity.kt").readText()
        assertTrue(components.contains("val isLandscape = maxWidth > maxHeight"))
        assertTrue(components.contains("var landscapeFillScreen by rememberSaveable { mutableStateOf(true) }"))
        assertTrue(components.contains(".clipToBounds()"))
        assertTrue(components.contains("scaleX = fillScale"))
        assertTrue(components.contains("scaleY = fillScale"))
        assertTrue(components.contains("onToggleLandscapeFill()"))
        assertTrue(activity.contains("LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES"))
    }

    @Test
    fun videoQualitySheet_hasFullScreenButtonAndAppAutoEntersFullScreenOnLandscapeRotation() {
        val sheets = File("src/main/java/com/vibevault/app/ui/components/PlayerSheets.kt").readText()
        val app = File("src/main/java/com/vibevault/app/ui/VibeVaultApp.kt").readText()
        val sheet = sheets.substringAfter("fun VideoQualitySheet(")
        assertTrue(sheet.contains("\"Full Screen\""))
        assertTrue(sheet.indexOf("onEnterFullScreen()") < sheet.indexOf("YouTube's adaptive player may step down"))
        assertTrue(app.contains("onEnterFullScreen = {"))
        assertTrue(app.contains("Configuration.ORIENTATION_LANDSCAPE"))
        assertTrue(app.contains("autoLandscapeReturnMode"))
        assertTrue(app.contains("landscapeRequestTick = landscapeRequestTick"))
    }

    private class RecordingPlayer : YouTubePlayer {
        val loadedVideos = mutableListOf<Pair<String, Float>>()
        override fun loadVideo(videoId: String, startSeconds: Float) {
            loadedVideos.add(videoId to startSeconds)
        }
        override fun cueVideo(videoId: String, startSeconds: Float) = Unit
        override fun play() = Unit
        override fun pause() = Unit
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
        override fun setPlaybackRate(playbackRate: PlayerConstants.PlaybackRate) = Unit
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
