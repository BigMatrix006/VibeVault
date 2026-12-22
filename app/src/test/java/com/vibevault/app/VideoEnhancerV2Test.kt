package com.vibevault.app

import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.data.local.PlaybackHistoryEntity
import com.vibevault.app.core.data.local.PlaylistEntity
import com.vibevault.app.core.data.local.PlaylistTrackCrossRef
import com.vibevault.app.core.data.local.PlaylistWithCountRow
import com.vibevault.app.core.data.local.QueueItemEntity
import com.vibevault.app.core.data.local.TrackEntity
import com.vibevault.app.core.data.local.VibeVaultDao
import com.vibevault.app.core.model.AmbientLightBucket
import com.vibevault.app.core.model.VideoEnhancementConfig
import com.vibevault.app.core.model.VideoEnhancementEngineTier
import com.vibevault.app.core.model.VideoEnhancementPreset
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.playback.AmbientLightSmoother
import com.vibevault.app.core.playback.PlaybackController
import com.vibevault.app.core.playback.VideoEnhancementShader
import com.vibevault.app.core.playback.VideoEnhancementUniforms
import com.vibevault.app.core.playback.VideoEnhancer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Perceptual QA, calibration, ambient-light stability, and API 26-35 tier verification suite
 * for VibeVault Video Enhancement v2 (AGSL RuntimeShader + CAS + filmic HDR + skin-safe vibrance).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VideoEnhancerV2Test {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun allActiveConfigs(): List<Pair<String, VideoEnhancementConfig>> = listOf(
        "AUTO" to VideoEnhancer.configForPreset(VideoEnhancementPreset.AUTO),
        "CINEMA_HDR" to VideoEnhancer.configForPreset(VideoEnhancementPreset.CINEMA_HDR),
        "VIVID_CLARITY" to VideoEnhancer.configForPreset(VideoEnhancementPreset.VIVID_CLARITY),
        "NIGHT_OLED" to VideoEnhancer.configForPreset(VideoEnhancementPreset.NIGHT_OLED),
        "CONCERT_LIVE" to VideoEnhancer.configForPreset(VideoEnhancementPreset.CONCERT_LIVE),
        "CUSTOM_DEFAULT" to VideoEnhancer.CUSTOM_DEFAULTS,
        "CUSTOM_MAX_CORNER" to VideoEnhancer.clamp(
            VideoEnhancementConfig(
                preset = VideoEnhancementPreset.CUSTOM,
                sharpness = 1.0f,
                filmicStrength = 0.80f,
                shadowLift = 0.15f,
                highlightRolloff = 0.80f,
                vibrance = 0.50f,
                skinProtect = 0.85f,
                saturation = 1.30f,
                oledBlackFloor = 0.02f,
                debandDither = 1.0f,
                warmth = 0.20f,
                hdrBoost = true
            )
        ),
        "CUSTOM_MIN_CORNER" to VideoEnhancer.clamp(
            VideoEnhancementConfig(
                preset = VideoEnhancementPreset.CUSTOM,
                sharpness = 0.0f,
                filmicStrength = 0.0f,
                shadowLift = 0.0f,
                highlightRolloff = 0.0f,
                vibrance = -0.30f,
                skinProtect = 0.85f,
                saturation = 0.50f,
                oledBlackFloor = 0.0f,
                debandDither = 0.0f,
                warmth = -0.15f,
                hdrBoost = false
            )
        )
    )

    private fun luma(rgb: FloatArray): Float =
        0.2126f * rgb[0] + 0.7152f * rgb[1] + 0.0722f * rgb[2]

    private fun rgbToHueDeg(rgb: FloatArray): Float {
        val r = rgb[0].coerceIn(0f, 1f)
        val g = rgb[1].coerceIn(0f, 1f)
        val b = rgb[2].coerceIn(0f, 1f)
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        if (d <= 1e-6f) return 0f
        val h = when (mx) {
            r -> ((g - b) / d) % 6f
            g -> ((b - r) / d) + 2f
            else -> ((r - g) / d) + 4f
        } * 60f
        return if (h < 0f) h + 360f else h
    }

    private fun hueDeltaDeg(h1: Float, h2: Float): Float {
        var d = abs(h1 - h2) % 360f
        if (d > 180f) d = 360f - d
        return d
    }

    private fun hsvSaturation(rgb: FloatArray): Float {
        val mx = max(rgb[0], max(rgb[1], rgb[2]))
        val mn = min(rgb[0], min(rgb[1], rgb[2]))
        return if (mx <= 1e-6f) 0f else (mx - mn) / mx
    }

    @Test
    fun allPresetsAndExtremeCorners_haveZeroHighlightClippingAndPositiveSlope() {
        for ((name, cfg) in allActiveConfigs()) {
            val uniforms = VideoEnhancer.buildUniforms(cfg, fullScreen = true, ambientLux = 200f)
            val out88 = VideoEnhancer.evaluatePixelV2(0.88f, 0.88f, 0.88f, uniforms)
            val out92 = VideoEnhancer.evaluatePixelV2(0.92f, 0.92f, 0.90f, uniforms)
            val out98 = VideoEnhancer.evaluatePixelV2(0.98f, 0.98f, 0.98f, uniforms)
            val stage = VideoEnhancer.evaluatePixelV2(1.00f, 0.97f, 0.85f, uniforms)

            for (patch in listOf(out88, out92, out98, stage)) {
                assertTrue(name + " has non-finite or out-of-range channel", patch.all { it.isFinite() && it in 0f..1f })
            }
            assertTrue(
                name + " highlight slope not strictly positive: luma(0.98)=" + luma(out98) + " <= luma(0.92)=" + luma(out92),
                luma(out98) > luma(out92)
            )
            assertTrue(
                name + " clipped highlight 0.92: max=" + out92.max(),
                out92.max() < 0.9995f
            )
            assertTrue(
                name + " clipped near_white 0.98: max=" + out98.max(),
                out98.max() < 0.9995f
            )
        }
    }

    @Test
    fun allPresets_preserveTrueOledBlackAndMonotonicNearBlackShadowSteps() {
        val shadowSteps = floatArrayOf(0.02f, 0.04f, 0.06f, 0.08f)
        for ((name, cfg) in allActiveConfigs()) {
            val uniforms = VideoEnhancer.buildUniforms(cfg, fullScreen = true, ambientLux = 10f)
            val black = VideoEnhancer.evaluatePixelV2(0f, 0f, 0f, uniforms)
            assertTrue(
                name + " lifted true OLED black: " + black.contentToString(),
                black.max() <= 0.004f
            )

            val lumas = shadowSteps.map { step ->
                val out = VideoEnhancer.evaluatePixelV2(step, step, step, uniforms)
                assertTrue(name + " non-finite shadow", out.all { it.isFinite() && it in 0f..1f })
                luma(out)
            }
            assertTrue(
                name + " near-black shadow steps not strictly increasing: " + lumas,
                lumas[0] < lumas[1] && lumas[1] < lumas[2] && lumas[2] < lumas[3]
            )
            assertTrue(name + " crushed 0.06 vs 0.02", lumas[2] > lumas[0] && lumas[0] >= 0f)
        }
    }

    @Test
    fun allPresets_protectFitzpatrickSkinTonesOneThroughSix() {
        val skinSwatches = listOf(
            "Fitzpatrick_I" to floatArrayOf(0.95f, 0.80f, 0.72f),
            "Fitzpatrick_II" to floatArrayOf(0.94f, 0.76f, 0.65f),
            "Fitzpatrick_III" to floatArrayOf(0.84f, 0.65f, 0.52f),
            "Fitzpatrick_IV" to floatArrayOf(0.78f, 0.57f, 0.45f),
            "Fitzpatrick_V" to floatArrayOf(0.60f, 0.41f, 0.31f),
            "Fitzpatrick_VI" to floatArrayOf(0.45f, 0.30f, 0.24f)
        )

        val calibratedPresets = listOf(
            VideoEnhancementPreset.AUTO,
            VideoEnhancementPreset.CINEMA_HDR,
            VideoEnhancementPreset.VIVID_CLARITY,
            VideoEnhancementPreset.NIGHT_OLED,
            VideoEnhancementPreset.CONCERT_LIVE,
            VideoEnhancementPreset.CUSTOM
        )

        for (preset in calibratedPresets) {
            val uniforms = VideoEnhancer.buildUniforms(
                VideoEnhancer.configForPreset(preset),
                fullScreen = true,
                ambientLux = 150f
            )
            for ((swatchName, input) in skinSwatches) {
                val out = VideoEnhancer.evaluatePixelV2(input[0], input[1], input[2], uniforms)
                val dh = hueDeltaDeg(rgbToHueDeg(input), rgbToHueDeg(out))
                val satIn = hsvSaturation(input)
                val satOut = hsvSaturation(out)
                val satLiftPct = if (satIn > 1e-4f) ((satOut - satIn) / satIn) * 100f else 0f

                assertTrue(
                    preset.name + " / " + swatchName + " shifted hue too far: dH=" + dh + " deg",
                    dh <= 4.0f
                )
                assertTrue(
                    preset.name + " / " + swatchName + " boosted skin saturation too far: +" + satLiftPct + "%",
                    satLiftPct <= 20.0f
                )
            }
        }
    }

    @Test
    fun ambientLuxScaling_isMonotonicBoundedAndHandlesJitterAndMissingSensor() {
        val cinema = VideoEnhancer.configForPreset(VideoEnhancementPreset.CINEMA_HDR)
        val luxSamples = floatArrayOf(0f, 5f, 25f, 150f, 500f, 2000f, 10000f, 50000f)

        var prevBrightness = -1f
        var prevFilmic = -1f
        for (lux in luxSamples) {
            val b = VideoEnhancer.ambientBrightnessTarget(cinema, fullScreen = true, ambientLux = lux)!!
            val u = VideoEnhancer.buildUniforms(cinema, fullScreen = true, ambientLux = lux)
            assertTrue("brightness out of [0.35, 0.95]: " + b + " at " + lux + " lux", b in 0.35f..0.95f)
            assertTrue("filmic out of bounds at " + lux + " lux", u.filmicStrength in VideoEnhancer.FILMIC_MIN..VideoEnhancer.FILMIC_MAX)
            assertTrue("vibrance out of bounds at " + lux + " lux", u.vibrance in VideoEnhancer.VIBRANCE_MIN..VideoEnhancer.VIBRANCE_MAX)
            assertTrue("brightness not monotonic at " + lux + " lux", b >= prevBrightness)
            assertTrue("filmic not monotonic at " + lux + " lux", u.filmicStrength >= prevFilmic)
            prevBrightness = b
            prevFilmic = u.filmicStrength
        }

        assertNull(VideoEnhancer.ambientLightBucket(null))
        val fallbackBrightness = VideoEnhancer.ambientBrightnessTarget(cinema, fullScreen = true, ambientLux = null)
        assertEquals(0.85f, fallbackBrightness!!, 1e-4f)

        val smoother = AmbientLightSmoother(alpha = 0.25f)
        val (_, b1) = smoother.update(10f)!!
        assertEquals(AmbientLightBucket.DARK_ROOM, b1)
        val (_, b2) = smoother.update(26f)!!
        assertEquals(AmbientLightBucket.DARK_ROOM, b2)
        var latest = b2
        repeat(15) { latest = smoother.update(1200f)!!.second }
        assertEquals(AmbientLightBucket.BRIGHT, latest)
    }

    @Test
    fun offAndCompareOriginal_bypassEffectWithExactIdentity() {
        val off = VideoEnhancer.configForPreset(VideoEnhancementPreset.OFF)
        assertTrue(VideoEnhancer.shouldBypassRenderEffect(off, fullScreen = true))
        assertEquals(VideoEnhancementUniforms(), VideoEnhancer.buildUniforms(off, fullScreen = true))

        val cinema = VideoEnhancer.configForPreset(VideoEnhancementPreset.CINEMA_HDR)
        val compareFull = cinema.copy(compareOriginal = true, splitPosition = 0f)
        assertTrue(VideoEnhancer.shouldBypassRenderEffect(compareFull, fullScreen = true))
        assertEquals(VideoEnhancementUniforms(), VideoEnhancer.buildUniforms(compareFull, fullScreen = true))
        assertEquals("Original", VideoEnhancer.badgeLabel(compareFull, fullScreen = true))

        val splitCompare = cinema.copy(compareOriginal = true, splitPosition = 0.5f)
        assertFalse(VideoEnhancer.shouldBypassRenderEffect(splitCompare, fullScreen = true))
        val splitUniforms = VideoEnhancer.buildUniforms(splitCompare, fullScreen = true)
        assertEquals(0.5f, splitUniforms.splitX, 1e-4f)
    }

    @Test
    fun api26To35TierSelectionAndClamping_areSafe() {
        for (api in 26..32) {
            assertEquals(VideoEnhancementEngineTier.COLOR_MATRIX_FALLBACK, VideoEnhancer.resolveEngineTier(api))
            assertEquals("Color Matrix", VideoEnhancer.resolveEngineTier(api).badgeLabel)
        }
        for (api in 33..35) {
            assertEquals(VideoEnhancementEngineTier.AGSL_SHADER, VideoEnhancer.resolveEngineTier(api))
            assertEquals("AGSL HDR", VideoEnhancer.resolveEngineTier(api).badgeLabel)
        }

        val clamped = VideoEnhancer.clamp(
            VideoEnhancementConfig(
                preset = VideoEnhancementPreset.CUSTOM,
                sharpness = Float.POSITIVE_INFINITY,
                filmicStrength = Float.NaN,
                vibrance = -99f,
                oledBlackFloor = 5f,
                splitPosition = 2.5f
            )
        )
        assertEquals(0f, clamped.sharpness, 0f)
        assertEquals(0f, clamped.filmicStrength, 0f)
        assertEquals(VideoEnhancer.VIBRANCE_MIN, clamped.vibrance, 0f)
        assertEquals(VideoEnhancer.BLACK_FLOOR_MAX, clamped.oledBlackFloor, 0f)
        assertEquals(1f, clamped.splitPosition, 0f)
    }

    @Test
    fun agslShaderSource_containsAllRequiredSinglePassStages() {
        val src = VideoEnhancementShader.AGSL_SOURCE
        assertTrue(src.contains("uniform shader content;"))
        assertTrue(src.contains("uSplitX"))
        assertTrue(src.contains("mix(8.0, 5.0"))
        assertTrue(src.contains("skinMaskYCbCr"))
        assertTrue(src.contains("uBlackFloor"))
        assertTrue(src.contains("uDither"))
        assertTrue(src.contains("softKnee"))
    }

    @Test
    fun playbackControllerV2_handlesConcertLiveCustomV2AmbientCompareAndPersistence() {
        val persisted = mutableListOf<VideoEnhancementConfig>()
        val repo = OnlineMusicRepository(
            dao = FakeV2Dao(),
            youtubeClient = YouTubeDataApiClient(OkHttpClient(), apiKeyProvider = { "" }, ioDispatcher = testDispatcher)
        )
        val controller = PlaybackController(
            repository = repo,
            bufferingTimeoutMs = 0L,
            autoRetryDelayMs = 0L,
            ioDispatcher = testDispatcher,
            onVideoEnhancementChanged = { persisted.add(it) }
        )

        controller.setVideoEnhancementPreset(VideoEnhancementPreset.CONCERT_LIVE)
        assertEquals(VideoEnhancementPreset.CONCERT_LIVE, controller.playbackState.value.videoEnhancement.preset)
        assertEquals("Concert", VideoEnhancer.badgeLabel(controller.playbackState.value.videoEnhancement, true))

        controller.updateCustomVideoEnhancementV2(
            sharpness = 0.72f,
            vibrance = 0.25f,
            filmicStrength = 0.42f,
            warmth = 0.05f,
            hdrBoost = true
        )
        val custom = controller.playbackState.value.videoEnhancement
        assertEquals(VideoEnhancementPreset.CUSTOM, custom.preset)
        assertEquals(0.72f, custom.sharpness, 1e-4f)
        assertEquals(0.25f, custom.vibrance, 1e-4f)
        assertEquals(0.42f, custom.filmicStrength, 1e-4f)

        controller.setVideoEnhancementAmbientAdaptive(false)
        assertFalse(controller.playbackState.value.videoEnhancement.ambientAdaptive)

        controller.setVideoEnhancementCompareOriginal(true, 0.5f)
        assertTrue(controller.playbackState.value.videoEnhancement.compareOriginal)
        assertEquals(0.5f, controller.playbackState.value.videoEnhancement.splitPosition, 1e-4f)

        controller.setVideoEnhancementSplitPosition(0.75f)
        assertEquals(0.75f, controller.playbackState.value.videoEnhancement.splitPosition, 1e-4f)

        assertTrue("Expected persistence callbacks to fire", persisted.size >= 3)
    }

    private class FakeV2Dao : VibeVaultDao {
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
