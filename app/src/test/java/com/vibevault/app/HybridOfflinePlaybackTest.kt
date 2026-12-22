package com.vibevault.app

import android.view.TextureView
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.YouTubePlayerListener
import com.vibevault.app.core.data.OfflineUrlValidator
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.data.local.toDomain
import com.vibevault.app.core.data.local.toEntity
import com.vibevault.app.core.model.PlaybackMode
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.playback.OfflineMediaEngine
import com.vibevault.app.core.playback.PlaybackController
import com.vibevault.app.testing.FakeYouTubeApi
import com.vibevault.app.testing.InMemoryVibeVaultDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HybridOfflinePlaybackTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeOfflineMediaEngine : OfflineMediaEngine {
        override var listener: OfflineMediaEngine.Listener? = null
        override var isPlaying: Boolean = false
        override var currentPositionMs: Long = 0L
        override var durationMs: Long = 180_000L

        val loadedFiles = mutableListOf<Pair<String, Boolean>>()
        var playCalls = 0
        var pauseCalls = 0
        var stopCalls = 0
        val seekCalls = mutableListOf<Long>()
        val speedCalls = mutableListOf<Float>()

        override fun loadFile(filePath: String, isVideo: Boolean, startPositionMs: Long) {
            loadedFiles += filePath to isVideo
            currentPositionMs = startPositionMs
            isPlaying = true
            listener?.onPrepared(durationMs, if (isVideo) 1920 else 0, if (isVideo) 1080 else 0)
            listener?.onStateChanged(isPlaying = true, isBuffering = false)
        }

        override fun play() {
            playCalls++
            isPlaying = true
            listener?.onStateChanged(isPlaying = true, isBuffering = false)
        }

        override fun pause() {
            pauseCalls++
            isPlaying = false
            listener?.onStateChanged(isPlaying = false, isBuffering = false)
        }

        override fun stop() {
            stopCalls++
            isPlaying = false
        }

        override fun seekTo(positionMs: Long) {
            seekCalls += positionMs
            currentPositionMs = positionMs
            listener?.onProgress(positionMs, durationMs)
        }

        override fun setPlaybackSpeed(speed: Float) {
            speedCalls += speed
        }

        override fun attachTextureView(textureView: TextureView?) {
            // No-op on JVM
        }

        override fun release() {
            stop()
        }

        fun simulateCompletion() {
            isPlaying = false
            listener?.onCompleted()
        }
    }

    private class RecordingYouTubePlayer : YouTubePlayer {
        val loadedVideos = mutableListOf<String>()
        var playCalls = 0
        var pauseCalls = 0
        val seekCalls = mutableListOf<Float>()
        val speedCalls = mutableListOf<PlayerConstants.PlaybackRate>()

        override fun loadVideo(videoId: String, startSeconds: Float) {
            loadedVideos += videoId
        }

        override fun cueVideo(videoId: String, startSeconds: Float) {
            loadedVideos += videoId
        }

        override fun play() {
            playCalls++
        }

        override fun pause() {
            pauseCalls++
        }

        override fun nextVideo() {}
        override fun previousVideo() {}
        override fun playVideoAt(index: Int) {}
        override fun setLoop(loop: Boolean) {}
        override fun setShuffle(shuffle: Boolean) {}
        override fun mute() {}
        override fun unMute() {}
        override fun setVolume(volumePercent: Int) {}
        override fun seekTo(time: Float) {
            seekCalls += time
        }

        override fun setPlaybackRate(playbackRate: PlayerConstants.PlaybackRate) {
            speedCalls += playbackRate
        }

        override fun isMutedAsync(callback: com.pierfrancescosoffritti.androidyoutubeplayer.core.player.BooleanProvider) {}
        override fun addListener(listener: YouTubePlayerListener): Boolean = true
        override fun removeListener(listener: YouTubePlayerListener): Boolean = true
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun makeRepo(fakeApi: FakeYouTubeApi = FakeYouTubeApi()): OnlineMusicRepository {
        val client = OkHttpClient.Builder().addInterceptor(fakeApi).build()
        val yt = YouTubeDataApiClient(httpClient = client, apiKeyProvider = { "test-key" })
        return OnlineMusicRepository(InMemoryVibeVaultDao(), yt)
    }

    private fun ytTrack(id: String) = Track(
        id = Track.canonicalId(TrackSource.YOUTUBE, id),
        source = TrackSource.YOUTUBE,
        externalId = id,
        title = "YouTube Track $id",
        artist = "YT Artist",
        durationMs = 200_000L,
        hasVideo = true
    )

    private fun mp3Track(token: String) = Track(
        id = Track.canonicalId(TrackSource.OFFLINE_AUDIO, token),
        source = TrackSource.OFFLINE_AUDIO,
        externalId = "/files/offline_media/$token.mp3",
        title = "Offline Song $token",
        artist = "Local Artist",
        durationMs = 180_000L,
        hasVideo = false
    )

    private fun mp4Track(token: String) = Track(
        id = Track.canonicalId(TrackSource.OFFLINE_VIDEO, token),
        source = TrackSource.OFFLINE_VIDEO,
        externalId = "/files/offline_media/$token.mp4",
        title = "Offline Video $token",
        artist = "Local Filmmaker",
        durationMs = 240_000L,
        hasVideo = true
    )

    @Test
    fun directUrlValidator_rejectsAllYouTubeDomains_andAcceptsDirectHttpsMedia() {
        val blockedUrls = listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://youtube.com/shorts/abc12345678",
            "https://youtu.be/dQw4w9WgXcQ",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://r1---sn-4g5e6nze.googlevideo.com/videoplayback?id=123",
            "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"
        )
        for (url in blockedUrls) {
            val res = OfflineUrlValidator.validateDirectMediaUrl(url)
            assertTrue("Expected YouTube URL to be rejected: $url", res is OfflineUrlValidator.ValidationResult.Invalid)
            assertEquals(
                OfflineUrlValidator.YOUTUBE_REJECT_MESSAGE,
                (res as OfflineUrlValidator.ValidationResult.Invalid).reason
            )
        }

        val httpRes = OfflineUrlValidator.validateDirectMediaUrl("http://example.com/song.mp3")
        assertTrue(httpRes is OfflineUrlValidator.ValidationResult.Invalid)
        assertEquals(OfflineUrlValidator.NON_HTTPS_MESSAGE, (httpRes as OfflineUrlValidator.ValidationResult.Invalid).reason)

        val mp3Res = OfflineUrlValidator.validateDirectMediaUrl("https://cdn.example.com/audio/vibe.mp3")
        assertTrue(mp3Res is OfflineUrlValidator.ValidationResult.Valid)
        assertFalse((mp3Res as OfflineUrlValidator.ValidationResult.Valid).inferredIsVideo)

        val mp4Res = OfflineUrlValidator.validateDirectMediaUrl("https://cdn.example.com/video/clip.mp4")
        assertTrue(mp4Res is OfflineUrlValidator.ValidationResult.Valid)
        assertTrue((mp4Res as OfflineUrlValidator.ValidationResult.Valid).inferredIsVideo)
    }

    @Test
    fun roomMappingAndDao_roundTripOfflineAudioAndVideoTracks() = runTest(testDispatcher) {
        val repo = makeRepo()
        val mp3 = mp3Track("song1")
        val mp4 = mp4Track("vid1")
        val yt = ytTrack("abc12345678")

        assertEquals(mp3, mp3.toEntity().toDomain())
        assertEquals(mp4, mp4.toEntity().toDomain())
        assertEquals("MP3", mp3.offlineFormatLabel)
        assertEquals("MP4", mp4.offlineFormatLabel)
        assertEquals(null, yt.offlineFormatLabel)

        repo.upsertOfflineTrack(mp3)
        repo.upsertOfflineTrack(mp4)
        repo.recordPlay(yt)

        val offlineList = repo.observeOfflineTracks().first()
        assertEquals(2, offlineList.size)
        assertTrue(offlineList.all { it.isOffline })

        repo.deleteTrack(mp3.id)
        val afterDelete = repo.observeOfflineTracks().first()
        assertEquals(listOf(mp4.id), afterDelete.map { it.id })
    }

    @Test
    fun hybridQueue_switchesCleanlyBetweenYouTubeOfflineMp3OfflineMp4AndBackToYouTube() = runTest(testDispatcher) {
        val fakeOffline = FakeOfflineMediaEngine()
        val fakeYt = RecordingYouTubePlayer()
        val controller = PlaybackController(
            repository = makeRepo(),
            bufferingTimeoutMs = 0L,
            autoRetryDelayMs = 0L,
            stallRecoveryTimeoutMs = 0L,
            ioDispatcher = testDispatcher,
            offlineEngine = fakeOffline
        )
        controller.youtubeBridge.listener.onReady(fakeYt)

        val yt1 = ytTrack("vid_one_001")
        val mp3 = mp3Track("local_mp3_1")
        val mp4 = mp4Track("local_mp4_1")
        val yt2 = ytTrack("vid_two_002")

        // 1. Start on YouTube track
        controller.playTrack(yt1, listOf(yt1, mp3, mp4, yt2))
        runCurrent()
        assertEquals(listOf("vid_one_001"), fakeYt.loadedVideos)
        assertEquals(1, fakeOffline.stopCalls)
        assertEquals(PlaybackMode.VIDEO, controller.playbackState.value.playbackMode)

        // 2. YouTube track ends -> auto-advances to Offline MP3 (YouTube MUST be paused!)
        controller.youtubeBridge.listener.onStateChange(fakeYt, PlayerConstants.PlayerState.ENDED)
        runCurrent()
        assertEquals(mp3.id, controller.playbackState.value.currentTrack?.id)
        assertEquals(1, fakeYt.pauseCalls)
        assertEquals(listOf("/files/offline_media/local_mp3_1.mp3" to false), fakeOffline.loadedFiles)
        assertEquals(PlaybackMode.AUDIO, controller.playbackState.value.playbackMode)
        assertFalse(controller.playbackState.value.hasVideoTrack)
        assertTrue(controller.playbackState.value.isPlaying)

        // 3. Offline MP3 ends -> auto-advances to Offline MP4
        fakeOffline.simulateCompletion()
        runCurrent()
        assertEquals(mp4.id, controller.playbackState.value.currentTrack?.id)
        assertEquals(2, fakeYt.pauseCalls)
        assertEquals("/files/offline_media/local_mp4_1.mp4" to true, fakeOffline.loadedFiles.last())
        assertEquals(PlaybackMode.VIDEO, controller.playbackState.value.playbackMode)
        assertTrue(controller.playbackState.value.hasVideoTrack)

        // 4. Offline MP4 ends -> auto-advances back to YouTube (Offline engine MUST be stopped!)
        fakeOffline.simulateCompletion()
        runCurrent()
        assertEquals(yt2.id, controller.playbackState.value.currentTrack?.id)
        assertEquals(2, fakeOffline.stopCalls)
        assertEquals("vid_two_002", fakeYt.loadedVideos.last())
    }

    @Test
    fun offlineTrack_supportsPlaybackSpeedSeekToggleAndSleepTimer() = runTest(testDispatcher) {
        val fakeOffline = FakeOfflineMediaEngine()
        val controller = PlaybackController(
            repository = makeRepo(),
            bufferingTimeoutMs = 0L,
            autoRetryDelayMs = 0L,
            stallRecoveryTimeoutMs = 0L,
            sleepTimerTickMs = 1_000L,
            ioDispatcher = testDispatcher,
            offlineEngine = fakeOffline
        )

        val mp4 = mp4Track("speed_seek_test")
        controller.playTrack(mp4, listOf(mp4))
        runCurrent()
        assertTrue(controller.playbackState.value.isPlaying)

        // Speed parity
        controller.setPlaybackSpeed(1.25f)
        assertEquals(1.25f, controller.playbackState.value.playbackSpeed, 0.001f)
        assertEquals(1.25f, fakeOffline.speedCalls.last(), 0.001f)

        // Seek parity
        controller.seekTo(42_000L)
        assertEquals(42_000L, controller.playbackState.value.positionMs)
        assertEquals(42_000L, fakeOffline.seekCalls.last())

        // Play/Pause toggle parity
        controller.togglePlayPause()
        assertFalse(controller.playbackState.value.isPlaying)
        assertEquals(1, fakeOffline.pauseCalls)
        controller.togglePlayPause()
        assertTrue(controller.playbackState.value.isPlaying)
        assertEquals(1, fakeOffline.playCalls)

        // Sleep timer countdown pauses offline bridge too
        controller.setSleepTimerMinutes(1)
        advanceTimeBy(60_000L)
        runCurrent()
        assertFalse(controller.playbackState.value.isPlaying)
        assertEquals(2, fakeOffline.pauseCalls)
        assertEquals(1, controller.telemetry.value.sleepTimerTriggers)
    }

    @Test
    fun preWarmTracks_skipsOfflineTracksWithoutCallingYouTubeApi() = runTest(testDispatcher) {
        val fakeApi = FakeYouTubeApi()
        val repo = makeRepo(fakeApi)
        val offlineList = listOf(mp3Track("a"), mp4Track("b"))
        val out = repo.preWarmTracks(offlineList)
        assertEquals(offlineList, out)
        assertTrue(fakeApi.requestedUrls.isEmpty())
    }
}
