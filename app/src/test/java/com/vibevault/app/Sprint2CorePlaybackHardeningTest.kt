package com.vibevault.app

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.YouTubePlayerListener
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.playback.PlaybackController
import com.vibevault.app.core.playback.YouTubePlayerBridge
import com.vibevault.app.testing.InMemoryVibeVaultDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Sprint2CorePlaybackHardeningTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun trendingMusic_filtersOutNonEmbeddableVideos() = runTest {
        val jsonBody = """
            {
              "items": [
                {
                  "id": "embed_ok_01",
                  "snippet": {
                    "title": "Embeddable Hit",
                    "channelTitle": "Artist One",
                    "thumbnails": { "high": { "url": "https://img.youtube.com/vi/embed_ok_01/hqdefault.jpg" } }
                  },
                  "contentDetails": { "duration": "PT3M20S" },
                  "status": { "embeddable": true }
                },
                {
                  "id": "embed_no_02",
                  "snippet": {
                    "title": "Blocked Track",
                    "channelTitle": "Artist Two",
                    "thumbnails": { "high": { "url": "https://img.youtube.com/vi/embed_no_02/hqdefault.jpg" } }
                  },
                  "contentDetails": { "duration": "PT2M45S" },
                  "status": { "embeddable": false }
                }
              ]
            }
        """.trimIndent()

        val client = mockHttpClient { req ->
            assertTrue(req.url.queryParameter("part").orEmpty().contains("status"))
            assertTrue(req.url.queryParameter("fields").orEmpty().contains("status/embeddable"))
            okJsonResponse(req, jsonBody)
        }
        val api = YouTubeDataApiClient(httpClient = client, apiKeyProvider = { "test-key" }, ioDispatcher = testDispatcher)
        val tracks = api.getTrendingMusicVideos(maxResults = 10).getOrThrow()

        assertEquals(1, tracks.size)
        assertEquals("embed_ok_01", tracks.first().externalId)
        assertEquals(200_000L, tracks.first().durationMs)
    }

    @Test
    fun directUrlSearch_enrichesMetadataWhenApiKeyConfigured() = runTest {
        val videoId = "dQw4w9WgXcQ"
        val jsonBody = """
            {
              "items": [
                {
                  "id": "$videoId",
                  "snippet": {
                    "title": "Never Gonna Give You Up",
                    "channelTitle": "Rick Astley",
                    "thumbnails": { "high": { "url": "https://img.youtube.com/vi/$videoId/hqdefault.jpg" } }
                  },
                  "contentDetails": { "duration": "PT3M33S" },
                  "status": { "embeddable": true }
                }
              ]
            }
        """.trimIndent()

        val client = mockHttpClient { req -> okJsonResponse(req, jsonBody) }
        val repo = OnlineMusicRepository(
            dao = InMemoryVibeVaultDao(),
            youtubeClient = YouTubeDataApiClient(client, apiKeyProvider = { "test-key" }, ioDispatcher = testDispatcher)
        )

        val instant = repo.searchOnline("https://youtu.be/$videoId").getOrThrow()
        assertEquals(1, instant.size)
        assertEquals(videoId, instant.first().externalId)

        val enriched = repo.enrichDirectUrlTrack("https://youtu.be/$videoId")
        assertNotNull(enriched)
        assertEquals("Never Gonna Give You Up", enriched!!.title)
        assertEquals("Rick Astley", enriched.artist)
        assertEquals(213_000L, enriched.durationMs)
    }

    @Test
    fun saveQueue_persistsOrderedTracksAtomically() = runTest {
        val dao = InMemoryVibeVaultDao()
        val repo = OnlineMusicRepository(
            dao = dao,
            youtubeClient = YouTubeDataApiClient(OkHttpClient(), apiKeyProvider = { "" }, ioDispatcher = testDispatcher)
        )
        val t1 = sampleTrack("v1", "First")
        val t2 = sampleTrack("v2", "Second")
        val t3 = sampleTrack("v3", "Third")

        repo.saveQueue(listOf(t1, t2))
        assertEquals(listOf(t1.id, t2.id), repo.getSavedQueueOnce().map { it.id })

        repo.saveQueue(listOf(t3, t1))
        assertEquals(listOf(t3.id, t1.id), repo.getSavedQueueOnce().map { it.id })
    }

    @Test
    fun playbackController_preWarmsUpcomingQueueTracksAndEnrichesDurations() = runTest {
        val t1 = sampleTrack("vid_a_00001", "Now Playing", durationMs = 180_000L)
        val t2 = sampleTrack("vid_b_00002", "Next Up", durationMs = 0L)
        val t3 = sampleTrack("vid_c_00003", "Two Ahead", durationMs = 0L)

        val jsonBody = """
            {
              "items": [
                {
                  "id": "vid_b_00002",
                  "snippet": {
                    "title": "Next Up (HD)",
                    "channelTitle": "Artist B",
                    "thumbnails": { "high": { "url": "https://img.youtube.com/vi/vid_b_00002/hqdefault.jpg" } }
                  },
                  "contentDetails": { "duration": "PT4M05S" },
                  "status": { "embeddable": true }
                },
                {
                  "id": "vid_c_00003",
                  "snippet": {
                    "title": "Two Ahead (HD)",
                    "channelTitle": "Artist C",
                    "thumbnails": { "high": { "url": "https://img.youtube.com/vi/vid_c_00003/hqdefault.jpg" } }
                  },
                  "contentDetails": { "duration": "PT3M10S" },
                  "status": { "embeddable": true }
                }
              ]
            }
        """.trimIndent()

        val client = mockHttpClient { req ->
            if (req.url.host == "www.googleapis.com") {
                okJsonResponse(req, jsonBody)
            } else {
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(ByteArray(16).toResponseBody("image/jpeg".toMediaType()))
                    .build()
            }
        }
        val repo = OnlineMusicRepository(
            dao = InMemoryVibeVaultDao(),
            youtubeClient = YouTubeDataApiClient(client, apiKeyProvider = { "test-key" }, ioDispatcher = testDispatcher)
        )
        val controller = PlaybackController(repo, bufferingTimeoutMs = 0L, autoRetryDelayMs = 0L, ioDispatcher = testDispatcher)
        val fakePlayer = RecordingYouTubePlayer()
        controller.youtubeBridge.listener.onReady(fakePlayer)

        controller.playTrack(t1, listOf(t1, t2, t3))
        advanceUntilIdle()

        val telemetry = controller.telemetry.value
        assertTrue(t2.id in telemetry.preWarmedTrackIds)
        assertTrue(t3.id in telemetry.preWarmedTrackIds)

        val updatedQueue = controller.queueState.value.items
        assertEquals(245_000L, updatedQueue[1].durationMs)
        assertEquals(190_000L, updatedQueue[2].durationMs)
    }

    @Test
    fun transientError_autoRetriesOnceAndRecordsTelemetry_whilePermanentErrorFailsFast() = runTest {
        var now = 1_000L
        val repo = OnlineMusicRepository(
            dao = InMemoryVibeVaultDao(),
            youtubeClient = YouTubeDataApiClient(OkHttpClient(), apiKeyProvider = { "" }, ioDispatcher = testDispatcher)
        )
        val controller = PlaybackController(
            repository = repo,
            bufferingTimeoutMs = 0L,
            autoRetryDelayMs = 1_000L,
            clock = { now }
        )
        val fakePlayer = RecordingYouTubePlayer()
        controller.youtubeBridge.listener.onReady(fakePlayer)

        val t1 = sampleTrack("vid_retry_01", "Retry Song")
        controller.playTrack(t1, listOf(t1))
        assertEquals(1, fakePlayer.loadedIds.size)

        // Transient Error 153 -> immediately surfaces error, then auto-retries once after 1000ms
        assertTrue(YouTubePlayerBridge.isTransientError(PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER))
        controller.youtubeBridge.listener.onError(fakePlayer, PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER)
        assertNotNull(controller.playbackState.value.errorMessage)
        assertEquals("REQUEST_MISSING_HTTP_REFERER", controller.telemetry.value.lastErrorCode)

        now = 2_000L
        advanceTimeBy(1_050L)
        assertEquals(2, fakePlayer.loadedIds.size)
        assertEquals(1, controller.telemetry.value.autoRetriesAttempted)

        // Playback recovers -> clears error, increments autoRetriesSucceeded, records buffering latency
        now = 2_350L
        controller.youtubeBridge.listener.onStateChange(fakePlayer, PlayerConstants.PlayerState.PLAYING)
        assertNull(controller.playbackState.value.errorMessage)
        assertEquals(1, controller.telemetry.value.autoRetriesSucceeded)
        assertEquals(350L, controller.telemetry.value.lastBufferingDurationMs)

        // Permanent error -> fails fast, NO auto-retry even after advancing time
        assertFalse(YouTubePlayerBridge.isTransientError(PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER))
        controller.youtubeBridge.listener.onError(fakePlayer, PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER)
        val loadsAfterPerm = fakePlayer.loadedIds.size
        advanceTimeBy(5_000L)
        assertEquals(loadsAfterPerm, fakePlayer.loadedIds.size)
        assertEquals(1, controller.telemetry.value.autoRetriesAttempted)
    }

    private fun sampleTrack(videoId: String, title: String, durationMs: Long = 180_000L) = Track(
        id = Track.canonicalId(TrackSource.YOUTUBE, videoId),
        source = TrackSource.YOUTUBE,
        externalId = videoId,
        title = title,
        artist = "Test Artist",
        durationMs = durationMs,
        artworkUrl = "https://img.youtube.com/vi/$videoId/hqdefault.jpg",
        hasVideo = true
    )

    private fun mockHttpClient(handler: (okhttp3.Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()

    private fun okJsonResponse(req: okhttp3.Request, body: String): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()

    private class RecordingYouTubePlayer : YouTubePlayer {
        val loadedIds = mutableListOf<String>()
        override fun loadVideo(videoId: String, startSeconds: Float) { loadedIds += videoId }
        override fun cueVideo(videoId: String, startSeconds: Float) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun mute() = Unit
        override fun unMute() = Unit
        override fun isMutedAsync(callback: com.pierfrancescosoffritti.androidyoutubeplayer.core.player.BooleanProvider) = Unit
        override fun setVolume(volumePercent: Int) = Unit
        override fun seekTo(time: Float) = Unit
        override fun setPlaybackRate(playbackRate: PlayerConstants.PlaybackRate) = Unit
        override fun setLoop(loop: Boolean) = Unit
        override fun setShuffle(shuffle: Boolean) = Unit
        override fun nextVideo() = Unit
        override fun previousVideo() = Unit
        override fun playVideoAt(index: Int) = Unit
        override fun addListener(listener: YouTubePlayerListener): Boolean = true
        override fun removeListener(listener: YouTubePlayerListener): Boolean = true
    }
}
