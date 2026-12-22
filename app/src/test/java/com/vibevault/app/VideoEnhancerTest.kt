package com.vibevault.app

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
import com.vibevault.app.core.model.VideoEnhancementConfig
import com.vibevault.app.core.model.VideoEnhancementPreset
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.playback.PlaybackController
import com.vibevault.app.core.playback.VideoEnhancer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VideoEnhancerTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val identity = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    private fun track(idx: Int) = Track(
        id = "yt:ve_$idx",
        source = TrackSource.YOUTUBE,
        externalId = "vid_ve_$idx",
        title = "Enhance Track $idx",
        artist = "Artist $idx",
        artworkUrl = "https://i.ytimg.com/vi/vid_ve_$idx/hqdefault.jpg",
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

    /** Applies a 4x5 color matrix to an RGB triple. */
    private fun apply(m: FloatArray, rgb: FloatArray): FloatArray = FloatArray(3) { row ->
        m[row * 5] * rgb[0] + m[row * 5 + 1] * rgb[1] + m[row * 5 + 2] * rgb[2] + m[row * 5 + 4]
    }

    @Test
    fun presetMenuOrder_startsWithAutoThenOff() {
        assertEquals(
            listOf(
                VideoEnhancementPreset.AUTO,
                VideoEnhancementPreset.OFF,
                VideoEnhancementPreset.CINEMA_HDR,
                VideoEnhancementPreset.VIVID_CLARITY,
                VideoEnhancementPreset.NIGHT_OLED,
                VideoEnhancementPreset.CONCERT_LIVE,
                VideoEnhancementPreset.CUSTOM
            ),
            VideoEnhancementPreset.MENU_OPTIONS
        )
        assertEquals("Night OLED", VideoEnhancementPreset.NIGHT_OLED.label)
        assertEquals("Vivid", VideoEnhancementPreset.VIVID_CLARITY.label)
        assertEquals(VideoEnhancementPreset.OFF, VideoEnhancementConfig().preset)
    }

    @Test
    fun off_producesExactIdentityMatrix() {
        val m = VideoEnhancer.buildColorMatrixArray(VideoEnhancer.configForPreset(VideoEnhancementPreset.OFF))
        assertEquals(20, m.size)
        assertArrayEquals(identity, m, 0f)
        assertTrue(VideoEnhancer.isIdentity(VideoEnhancementConfig()))
    }

    @Test
    fun cinemaHdr_increasesContrastSaturationBrightnessAndWarmth() {
        val config = VideoEnhancer.configForPreset(VideoEnhancementPreset.CINEMA_HDR)
        assertEquals(1.18f, config.contrast, 0f)
        assertEquals(1.16f, config.saturation, 0f)
        assertEquals(6f, config.brightness, 0f)
        assertEquals(0.04f, config.warmth, 0f)
        assertTrue(config.hdrBoost)
        val m = VideoEnhancer.buildColorMatrixArray(config)
        assertFalse(VideoEnhancer.isIdentity(config))
        assertFalse(m.contentEquals(identity))

        // Contrast: darks get darker relative to mid grey, brights get brighter (plus brightness lift).
        val dark = apply(m, floatArrayOf(30f, 30f, 30f))
        val bright = apply(m, floatArrayOf(220f, 220f, 220f))
        assertTrue("dark=$dark", dark[1] < 30f + 6f)
        assertTrue("bright=$bright", bright[1] > 220f)
        assertTrue(bright[1] - dark[1] > (220f - 30f))

        // Warmth: red channel ends above blue channel for neutral grey.
        val grey = apply(m, floatArrayOf(128f, 128f, 128f))
        assertTrue("grey=$grey", grey[0] > grey[2])

        // Saturation: a pure red becomes more separated from its luminance.
        val red = apply(m, floatArrayOf(200f, 40f, 40f))
        assertTrue("red=$red", red[0] - red[1] > 160f)
    }

    @Test
    fun vivid_isStrongerThanCinema_andNightOledDimsAndWarms() {
        val vivid = VideoEnhancer.buildColorMatrixArray(VideoEnhancer.configForPreset(VideoEnhancementPreset.VIVID_CLARITY))
        val cinema = VideoEnhancer.buildColorMatrixArray(VideoEnhancer.configForPreset(VideoEnhancementPreset.CINEMA_HDR))
        val spread = { m: FloatArray -> apply(m, floatArrayOf(230f, 230f, 230f))[1] - apply(m, floatArrayOf(25f, 25f, 25f))[1] }
        assertTrue(spread(vivid) > spread(cinema))
        assertTrue(VideoEnhancer.configForPreset(VideoEnhancementPreset.VIVID_CLARITY).hdrBoost)

        val nightConfig = VideoEnhancer.configForPreset(VideoEnhancementPreset.NIGHT_OLED)
        assertFalse(nightConfig.hdrBoost)
        assertFalse(VideoEnhancer.isIdentity(nightConfig))
        val night = VideoEnhancer.buildColorMatrixArray(nightConfig)
        val mid = apply(night, floatArrayOf(160f, 160f, 160f))
        assertTrue("night mid=$mid", mid[1] < 160f)
        assertTrue("night mid=$mid", mid[0] > mid[2])
    }

    @Test
    fun custom_parametersAreClampedToSupportedRanges() {
        val high = VideoEnhancer.clamp(
            VideoEnhancementConfig(VideoEnhancementPreset.CUSTOM, contrast = 9f, saturation = 5f, brightness = 400f, warmth = 3f)
        )
        assertEquals(VideoEnhancer.CONTRAST_MAX, high.contrast, 0f)
        assertEquals(VideoEnhancer.SATURATION_MAX, high.saturation, 0f)
        assertEquals(VideoEnhancer.BRIGHTNESS_MAX, high.brightness, 0f)
        assertEquals(VideoEnhancer.WARMTH_MAX, high.warmth, 0f)

        val low = VideoEnhancer.clamp(
            VideoEnhancementConfig(
                VideoEnhancementPreset.CUSTOM,
                contrast = -1f,
                saturation = 0f,
                brightness = -900f,
                warmth = -2f
            )
        )
        assertEquals(VideoEnhancer.CONTRAST_MIN, low.contrast, 0f)
        assertEquals(VideoEnhancer.SATURATION_MIN, low.saturation, 0f)
        assertEquals(VideoEnhancer.BRIGHTNESS_MIN, low.brightness, 0f)
        assertEquals(VideoEnhancer.WARMTH_MIN, low.warmth, 0f)

        val nan = VideoEnhancer.clamp(
            VideoEnhancementConfig(VideoEnhancementPreset.CUSTOM, contrast = Float.NaN, saturation = Float.NaN)
        )
        assertEquals(1f, nan.contrast, 0f)
        assertEquals(1f, nan.saturation, 0f)

        // Out-of-range custom values still build a finite matrix equal to the clamped one.
        val raw = VideoEnhancementConfig(VideoEnhancementPreset.CUSTOM, contrast = 9f, saturation = 5f, brightness = 400f, warmth = 3f)
        assertArrayEquals(VideoEnhancer.buildColorMatrixArray(high), VideoEnhancer.buildColorMatrixArray(raw), 0f)
        assertTrue(VideoEnhancer.buildColorMatrixArray(raw).all { it.isFinite() })
    }

    @Test
    fun auto_appliesCinemaHdrInFullScreen_andStaysNeutralWhenMinimized() {
        val auto = VideoEnhancer.configForPreset(VideoEnhancementPreset.AUTO)
        val cinema = VideoEnhancer.configForPreset(VideoEnhancementPreset.CINEMA_HDR)

        val full = VideoEnhancer.effectiveConfig(auto, fullScreen = true)
        assertEquals(VideoEnhancementPreset.AUTO, full.preset)
        assertEquals(cinema.contrast, full.contrast, 0f)
        assertEquals(cinema.saturation, full.saturation, 0f)
        assertTrue(full.hdrBoost)
        assertArrayEquals(
            VideoEnhancer.buildColorMatrixArray(cinema),
            VideoEnhancer.buildEffectiveColorMatrixArray(auto, fullScreen = true),
            1e-6f
        )
        assertTrue(VideoEnhancer.isEffectivelyActive(auto, fullScreen = true))
        assertEquals("Auto HDR", VideoEnhancer.badgeLabel(auto, fullScreen = true))

        val mini = VideoEnhancer.effectiveConfig(auto, fullScreen = false)
        assertEquals(VideoEnhancementPreset.AUTO, mini.preset)
        assertFalse(mini.hdrBoost)
        assertArrayEquals(identity, VideoEnhancer.buildEffectiveColorMatrixArray(auto, fullScreen = false), 0f)
        assertFalse(VideoEnhancer.isEffectivelyActive(auto, fullScreen = false))
        assertEquals(null, VideoEnhancer.badgeLabel(auto, fullScreen = false))
    }

    @Test
    fun manualPresets_renderTheSameInEveryPlayerMode() {
        for (preset in listOf(VideoEnhancementPreset.CINEMA_HDR, VideoEnhancementPreset.VIVID_CLARITY, VideoEnhancementPreset.NIGHT_OLED)) {
            val config = VideoEnhancer.configForPreset(preset)
            assertArrayEquals(
                VideoEnhancer.buildEffectiveColorMatrixArray(config, fullScreen = true),
                VideoEnhancer.buildEffectiveColorMatrixArray(config, fullScreen = false),
                0f
            )
            assertTrue(VideoEnhancer.isEffectivelyActive(config, fullScreen = false))
        }
        assertEquals("HDR", VideoEnhancer.badgeLabel(VideoEnhancer.configForPreset(VideoEnhancementPreset.CINEMA_HDR), true))
        assertEquals("Vivid", VideoEnhancer.badgeLabel(VideoEnhancer.configForPreset(VideoEnhancementPreset.VIVID_CLARITY), true))
        assertEquals("Night", VideoEnhancer.badgeLabel(VideoEnhancer.configForPreset(VideoEnhancementPreset.NIGHT_OLED), true))
        assertEquals(null, VideoEnhancer.badgeLabel(VideoEnhancementConfig(), true))
    }

    @Test
    fun controller_presetTransitionsClampCustomAndToggleRestoresLastPreset() = runTest(testDispatcher) {
        val controller = controller()
        assertEquals(VideoEnhancementPreset.OFF, controller.playbackState.value.videoEnhancement.preset)

        controller.setVideoEnhancementPreset(VideoEnhancementPreset.AUTO)
        assertEquals(VideoEnhancementPreset.AUTO, controller.playbackState.value.videoEnhancement.preset)

        controller.setVideoEnhancementPreset(VideoEnhancementPreset.VIVID_CLARITY)
        assertEquals(VideoEnhancer.configForPreset(VideoEnhancementPreset.VIVID_CLARITY), controller.playbackState.value.videoEnhancement)

        // Quick toggle: on -> Off, Off -> last used preset (Vivid).
        controller.toggleVideoEnhancement()
        assertEquals(VideoEnhancementPreset.OFF, controller.playbackState.value.videoEnhancement.preset)
        controller.toggleVideoEnhancement()
        assertEquals(VideoEnhancementPreset.VIVID_CLARITY, controller.playbackState.value.videoEnhancement.preset)

        controller.setVideoEnhancementPreset(VideoEnhancementPreset.NIGHT_OLED)
        assertEquals(VideoEnhancementPreset.NIGHT_OLED, controller.playbackState.value.videoEnhancement.preset)

        // Custom starts from the preset in use (Night OLED) so the picture does not jump.
        controller.setVideoEnhancementPreset(VideoEnhancementPreset.CUSTOM)
        val custom = controller.playbackState.value.videoEnhancement
        assertEquals(VideoEnhancementPreset.CUSTOM, custom.preset)
        assertEquals(0.94f, custom.saturation, 0f)

        controller.updateCustomVideoEnhancement(contrast = 3f, saturation = 0.1f, brightness = 99f, warmth = -1f, hdrBoost = true)
        val tuned = controller.playbackState.value.videoEnhancement
        assertEquals(VideoEnhancementPreset.CUSTOM, tuned.preset)
        assertEquals(VideoEnhancer.CONTRAST_MAX, tuned.contrast, 0f)
        assertEquals(VideoEnhancer.SATURATION_MIN, tuned.saturation, 0f)
        assertEquals(VideoEnhancer.BRIGHTNESS_MAX, tuned.brightness, 0f)
        assertEquals(VideoEnhancer.WARMTH_MIN, tuned.warmth, 0f)
        assertTrue(tuned.hdrBoost)

        // Leaving Custom and coming back restores the user's tuning.
        controller.setVideoEnhancementPreset(VideoEnhancementPreset.CINEMA_HDR)
        controller.setVideoEnhancementPreset(VideoEnhancementPreset.CUSTOM)
        assertEquals(tuned, controller.playbackState.value.videoEnhancement)

        controller.resetCustomVideoEnhancement()
        assertEquals(VideoEnhancer.CUSTOM_DEFAULTS, controller.playbackState.value.videoEnhancement)

        // Toggle from a fresh Off with no history falls back to Auto.
        val fresh = controller()
        fresh.toggleVideoEnhancement()
        assertEquals(VideoEnhancementPreset.AUTO, fresh.playbackState.value.videoEnhancement.preset)
        advanceUntilIdle()
    }

    @Test
    fun controller_enhancementPersistsAcrossTrackChanges() = runTest(testDispatcher) {
        val controller = controller()
        val tracks = listOf(track(1), track(2), track(3))
        controller.playTrack(tracks[0], tracks)
        advanceUntilIdle()
        controller.setVideoEnhancementPreset(VideoEnhancementPreset.AUTO)
        controller.skipNext()
        advanceUntilIdle()
        assertEquals("vid_ve_2", controller.playbackState.value.currentTrack?.externalId)
        assertEquals(VideoEnhancementPreset.AUTO, controller.playbackState.value.videoEnhancement.preset)

        controller.updateCustomVideoEnhancement(1.3f, 1.4f, 10f, 0.05f, true)
        controller.skipNext()
        advanceUntilIdle()
        assertEquals("vid_ve_3", controller.playbackState.value.currentTrack?.externalId)
        val after = controller.playbackState.value.videoEnhancement
        assertEquals(VideoEnhancementPreset.CUSTOM, after.preset)
        assertEquals(1.3f, after.contrast, 0f)
        assertEquals(1.4f, after.saturation, 0f)
        assertTrue(after.hdrBoost)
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
