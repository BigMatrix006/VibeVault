package com.vibevault.app.core.playback

import com.vibevault.app.core.model.AmbientLightBucket
import com.vibevault.app.core.model.VideoEnhancementConfig
import com.vibevault.app.core.model.VideoEnhancementEngineTier
import com.vibevault.app.core.model.VideoEnhancementPreset
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure, unit-testable math for the real-time GPU Video Enhancement v2 Engine.
 *
 * - API 33+ (Android 13+): single-pass AGSL RuntimeShader (AMD FidelityFX CAS sharpening, filmic
 *   S-curve tone mapping, skin-tone-safe perceptual vibrance, OLED black-floor anchor, warmth,
 *   8-bit debanding dither, and live Before/After split wipe).
 * - API 26-32 (Android 8-12): hardware ColorMatrixColorFilter fallback (RenderEffect on API 31-32,
 *   hardware layer paint on API 26-30).
 *
 * Nothing here touches YouTube's cross-origin IFrame DOM or media streams: the enhancement is a
 * pure display-side compositor transform (Play Store & YouTube IFrame policy compliant).
 */
object VideoEnhancer {

    // v1 ColorMatrix fallback bounds (retained for API 26-32 parity & backward compatibility)
    const val CONTRAST_MIN = 0.80f
    const val CONTRAST_MAX = 1.45f
    const val SATURATION_MIN = 0.50f
    const val SATURATION_MAX = 1.60f
    const val BRIGHTNESS_MIN = -30f
    const val BRIGHTNESS_MAX = 30f
    const val WARMTH_MIN = -0.15f
    const val WARMTH_MAX = 0.20f

    // v2 AGSL shader guardrail bounds (aligned with vibevault-core configure_video_enhancement)
    const val SHARPNESS_MIN = 0.0f
    const val SHARPNESS_MAX = 1.0f
    const val FILMIC_MIN = 0.0f
    const val FILMIC_MAX = 0.80f
    const val SHADOW_LIFT_MIN = 0.0f
    const val SHADOW_LIFT_MAX = 0.15f
    const val HIGHLIGHT_ROLLOFF_MIN = 0.0f
    const val HIGHLIGHT_ROLLOFF_MAX = 0.80f
    const val VIBRANCE_MIN = -0.30f
    const val VIBRANCE_MAX = 0.50f
    const val SKIN_PROTECT_MIN = 0.0f
    const val SKIN_PROTECT_MAX = 1.0f
    const val AGSL_SATURATION_MIN = 0.50f
    const val AGSL_SATURATION_MAX = 1.30f
    const val BLACK_FLOOR_MIN = 0.0f
    const val BLACK_FLOOR_MAX = 0.02f
    const val DITHER_MIN = 0.0f
    const val DITHER_MAX = 1.0f
    const val SPLIT_MIN = 0.0f
    const val SPLIT_MAX = 1.0f

    /** Default parameters used when the user first switches to Custom or presses Reset. */
    val CUSTOM_DEFAULTS: VideoEnhancementConfig = VideoEnhancementConfig(
        preset = VideoEnhancementPreset.CUSTOM,
        contrast = 1.10f,
        saturation = 1.12f,
        brightness = 2f,
        warmth = 0.0f,
        hdrBoost = false,
        sharpness = 0.40f,
        filmicStrength = 0.25f,
        shadowLift = 0.04f,
        highlightRolloff = 0.20f,
        vibrance = 0.12f,
        skinProtect = 0.85f,
        oledBlackFloor = 0.004f,
        debandDither = 0.50f,
        ambientAdaptive = true
    )

    private val IDENTITY = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    /** Resolves which hardware rendering tier is active for the given Android API level. */
    fun resolveEngineTier(apiLevel: Int): VideoEnhancementEngineTier =
        if (apiLevel >= 33) VideoEnhancementEngineTier.AGSL_SHADER
        else VideoEnhancementEngineTier.COLOR_MATRIX_FALLBACK

    /** Fixed calibrated parameters for a preset. CUSTOM keeps its own user-tuned (clamped) values. */
    fun configForPreset(preset: VideoEnhancementPreset): VideoEnhancementConfig = when (preset) {
        VideoEnhancementPreset.AUTO -> VideoEnhancementConfig(
            preset = VideoEnhancementPreset.AUTO,
            ambientAdaptive = true
        )
        VideoEnhancementPreset.OFF -> VideoEnhancementConfig(
            preset = VideoEnhancementPreset.OFF,
            ambientAdaptive = true
        )
        VideoEnhancementPreset.CINEMA_HDR -> VideoEnhancementConfig(
            preset = preset,
            contrast = 1.18f,
            saturation = 1.16f,
            brightness = 6f,
            warmth = 0.04f,
            hdrBoost = true,
            sharpness = 0.45f,
            filmicStrength = 0.35f,
            shadowLift = 0.06f,
            highlightRolloff = 0.25f,
            vibrance = 0.18f,
            skinProtect = 0.85f,
            oledBlackFloor = 0.006f,
            debandDither = 0.50f,
            ambientAdaptive = true
        )
        VideoEnhancementPreset.VIVID_CLARITY -> VideoEnhancementConfig(
            preset = preset,
            contrast = 1.24f,
            saturation = 1.30f,
            brightness = 4f,
            warmth = 0.0f,
            hdrBoost = true,
            sharpness = 0.60f,
            filmicStrength = 0.40f,
            shadowLift = 0.04f,
            highlightRolloff = 0.30f,
            vibrance = 0.30f,
            skinProtect = 0.90f,
            oledBlackFloor = 0.004f,
            debandDither = 0.50f,
            ambientAdaptive = true
        )
        VideoEnhancementPreset.NIGHT_OLED -> VideoEnhancementConfig(
            preset = preset,
            contrast = 1.10f,
            saturation = 0.94f,
            brightness = -10f,
            warmth = 0.10f,
            hdrBoost = false,
            sharpness = 0.30f,
            filmicStrength = 0.20f,
            shadowLift = 0.03f,
            highlightRolloff = 0.20f,
            vibrance = 0.05f,
            skinProtect = 0.95f,
            oledBlackFloor = 0.010f,
            debandDither = 0.60f,
            ambientAdaptive = true
        )
        VideoEnhancementPreset.CONCERT_LIVE -> VideoEnhancementConfig(
            preset = preset,
            contrast = 1.20f,
            saturation = 1.20f,
            brightness = 4f,
            warmth = 0.0f,
            hdrBoost = true,
            sharpness = 0.65f,
            filmicStrength = 0.45f,
            shadowLift = 0.08f,
            highlightRolloff = 0.45f,
            vibrance = 0.28f,
            skinProtect = 0.95f,
            oledBlackFloor = 0.008f,
            debandDither = 0.60f,
            ambientAdaptive = true
        )
        VideoEnhancementPreset.CUSTOM -> CUSTOM_DEFAULTS
    }

    /** Clamps every tunable parameter into its supported guardrail range (NaN/Inf falls back to neutral). */
    fun clamp(config: VideoEnhancementConfig): VideoEnhancementConfig = config.copy(
        contrast = clampRange(config.contrast, CONTRAST_MIN, CONTRAST_MAX, 1.0f),
        saturation = clampRange(config.saturation, SATURATION_MIN, SATURATION_MAX, 1.0f),
        brightness = clampRange(config.brightness, BRIGHTNESS_MIN, BRIGHTNESS_MAX, 0.0f),
        warmth = clampRange(config.warmth, WARMTH_MIN, WARMTH_MAX, 0.0f),
        sharpness = clampRange(config.sharpness, SHARPNESS_MIN, SHARPNESS_MAX, 0.0f),
        filmicStrength = clampRange(config.filmicStrength, FILMIC_MIN, FILMIC_MAX, 0.0f),
        shadowLift = clampRange(config.shadowLift, SHADOW_LIFT_MIN, SHADOW_LIFT_MAX, 0.0f),
        highlightRolloff = clampRange(config.highlightRolloff, HIGHLIGHT_ROLLOFF_MIN, HIGHLIGHT_ROLLOFF_MAX, 0.0f),
        vibrance = clampRange(config.vibrance, VIBRANCE_MIN, VIBRANCE_MAX, 0.0f),
        skinProtect = clampRange(config.skinProtect, SKIN_PROTECT_MIN, SKIN_PROTECT_MAX, 0.85f),
        oledBlackFloor = clampRange(config.oledBlackFloor, BLACK_FLOOR_MIN, BLACK_FLOOR_MAX, 0.0f),
        debandDither = clampRange(config.debandDither, DITHER_MIN, DITHER_MAX, 0.0f),
        splitPosition = clampRange(config.splitPosition, SPLIT_MIN, SPLIT_MAX, 0.0f)
    )

    private fun clampRange(value: Float, minVal: Float, maxVal: Float, fallback: Float): Float =
        if (!value.isFinite()) fallback else value.coerceIn(minVal, maxVal)

    /**
     * Resolves what is actually rendered right now.
     * - Fixed presets use their canonical calibrated parameters while preserving user flags
     *   (ambientAdaptive, compareOriginal, splitPosition).
     * - CUSTOM uses its clamped user values.
     * - AUTO applies Cinema HDR (+ HDR screen boost) while watching in the expanded / full-screen
     *   player, and stays neutral (Off) while minimized in the Mini-Player.
     */
    fun effectiveConfig(config: VideoEnhancementConfig, fullScreen: Boolean): VideoEnhancementConfig =
        when (config.preset) {
            VideoEnhancementPreset.AUTO -> {
                val base = if (fullScreen) configForPreset(VideoEnhancementPreset.CINEMA_HDR)
                else configForPreset(VideoEnhancementPreset.OFF)
                base.copy(
                    preset = VideoEnhancementPreset.AUTO,
                    ambientAdaptive = config.ambientAdaptive,
                    compareOriginal = config.compareOriginal,
                    splitPosition = clampRange(config.splitPosition, SPLIT_MIN, SPLIT_MAX, 0.0f)
                )
            }
            VideoEnhancementPreset.CUSTOM -> clamp(config).copy(preset = VideoEnhancementPreset.CUSTOM)
            else -> configForPreset(config.preset).copy(
                ambientAdaptive = config.ambientAdaptive,
                compareOriginal = config.compareOriginal,
                splitPosition = clampRange(config.splitPosition, SPLIT_MIN, SPLIT_MAX, 0.0f)
            )
        }

    /** True when the effective enhancement changes nothing on screen (neutral color + no HDR boost). */
    fun isEffectivelyActive(config: VideoEnhancementConfig, fullScreen: Boolean): Boolean {
        val effective = effectiveConfig(config, fullScreen)
        return !isIdentity(effective) || effective.hdrBoost
    }

    /**
     * True when the view should clear its RenderEffect completely (0.0 ms GPU cost, bit-exact identity).
     * Occurs when enhancement is inactive OR when Compare Original is active without an intermediate split wipe.
     */
    fun shouldBypassRenderEffect(config: VideoEnhancementConfig, fullScreen: Boolean): Boolean {
        if (!isEffectivelyActive(config, fullScreen)) return true
        val split = clampRange(config.splitPosition, SPLIT_MIN, SPLIT_MAX, 0.0f)
        return config.compareOriginal && (split <= 0.001f || split >= 0.999f)
    }

    /** Short badge for the quality pill while enhancement is live, or null when neutral. */
    fun badgeLabel(config: VideoEnhancementConfig, fullScreen: Boolean): String? {
        if (!isEffectivelyActive(config, fullScreen)) return null
        if (config.compareOriginal && config.splitPosition <= 0.001f) return "Original"
        return when (config.preset) {
            VideoEnhancementPreset.AUTO -> "Auto HDR"
            VideoEnhancementPreset.CINEMA_HDR -> "HDR"
            VideoEnhancementPreset.VIVID_CLARITY -> "Vivid"
            VideoEnhancementPreset.NIGHT_OLED -> "Night"
            VideoEnhancementPreset.CONCERT_LIVE -> "Concert"
            VideoEnhancementPreset.CUSTOM -> if (effectiveConfig(config, fullScreen).hdrBoost) "Custom HDR" else "Custom"
            VideoEnhancementPreset.OFF -> null
        }
    }

    /** True when [config]'s own parameters produce the identity transform and no HDR boost. */
    fun isIdentity(config: VideoEnhancementConfig): Boolean {
        if (config.hdrBoost) return false
        val c = clamp(config)
        val hasV2 = c.sharpness > 1e-4f || c.filmicStrength > 1e-4f || c.shadowLift > 1e-4f ||
            c.highlightRolloff > 1e-4f || abs(c.vibrance) > 1e-4f || c.oledBlackFloor > 1e-5f ||
            c.debandDither > 1e-4f
        if (hasV2) return false
        val m = buildColorMatrixArray(config)
        return m.indices.all { abs(m[it] - IDENTITY[it]) < 1e-4f }
    }

    /**
     * Normalizes ambient lux (0..10000+ lux) to [0.0, 1.0] logarithmically (matching vibevault-core).
     */
    fun normalizedAmbientLight(ambientLux: Float): Float {
        if (!ambientLux.isFinite() || ambientLux <= 0f) return 0f
        return (ln(1.0 + ambientLux.toDouble()) / ln(1001.0)).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Classifies ambient lux into Dark Room / Indoor / Bright with hysteresis against sensor jitter.
     */
    fun ambientLightBucket(lux: Float?, previous: AmbientLightBucket? = null): AmbientLightBucket? {
        if (lux == null || !lux.isFinite() || lux < 0f) return null
        return when (previous) {
            AmbientLightBucket.DARK_ROOM -> when {
                lux >= 400f -> AmbientLightBucket.BRIGHT
                lux >= 32f -> AmbientLightBucket.INDOOR
                else -> AmbientLightBucket.DARK_ROOM
            }
            AmbientLightBucket.BRIGHT -> when {
                lux < 20f -> AmbientLightBucket.DARK_ROOM
                lux < 300f -> AmbientLightBucket.INDOOR
                else -> AmbientLightBucket.BRIGHT
            }
            AmbientLightBucket.INDOOR -> when {
                lux < 20f -> AmbientLightBucket.DARK_ROOM
                lux >= 400f -> AmbientLightBucket.BRIGHT
                else -> AmbientLightBucket.INDOOR
            }
            null -> when {
                lux < 25f -> AmbientLightBucket.DARK_ROOM
                lux >= 350f -> AmbientLightBucket.BRIGHT
                else -> AmbientLightBucket.INDOOR
            }
        }
    }

    /**
     * Ambient-adapted window brightness target (null when no brightness override should be applied).
     * Always bounded in [0.35, 0.95] so dark rooms aren't blinding and bright rooms stay legible.
     */
    fun ambientBrightnessTarget(
        config: VideoEnhancementConfig,
        fullScreen: Boolean,
        ambientLux: Float?
    ): Float? {
        if (!fullScreen) return null
        val effective = effectiveConfig(config, fullScreen = true)
        if (!effective.hdrBoost || shouldBypassRenderEffect(config, fullScreen = true)) return null
        if (!effective.ambientAdaptive || ambientLux == null || !ambientLux.isFinite()) {
            return when (effective.preset) {
                VideoEnhancementPreset.VIVID_CLARITY -> 0.88f
                VideoEnhancementPreset.CINEMA_HDR,
                VideoEnhancementPreset.AUTO,
                VideoEnhancementPreset.CONCERT_LIVE -> 0.85f
                else -> 0.92f
            }
        }
        val a = normalizedAmbientLight(ambientLux)
        return (0.35f + 0.60f * a).coerceIn(0.35f, 0.95f)
    }

    /**
     * Builds the calibrated AGSL shader uniform payload for the active preset/custom config and
     * optional ambient light reading. Matches vibevault-core's `configure_video_enhancement` presets.
     */
    fun buildUniforms(
        config: VideoEnhancementConfig,
        fullScreen: Boolean,
        ambientLux: Float? = null
    ): VideoEnhancementUniforms {
        if (shouldBypassRenderEffect(config, fullScreen)) {
            return VideoEnhancementUniforms()
        }
        val eff = effectiveConfig(config, fullScreen)
        val agslSat = when (eff.preset) {
            VideoEnhancementPreset.CINEMA_HDR, VideoEnhancementPreset.AUTO -> 1.04f
            VideoEnhancementPreset.VIVID_CLARITY -> 1.06f
            VideoEnhancementPreset.NIGHT_OLED -> 0.96f
            VideoEnhancementPreset.CONCERT_LIVE -> 1.05f
            VideoEnhancementPreset.CUSTOM -> (1.0f + (eff.saturation - 1.0f) * 0.25f)
                .coerceIn(AGSL_SATURATION_MIN, AGSL_SATURATION_MAX)
            VideoEnhancementPreset.OFF -> 1.0f
        }
        val agslWarmth = when (eff.preset) {
            VideoEnhancementPreset.CINEMA_HDR, VideoEnhancementPreset.AUTO -> 0.03f
            VideoEnhancementPreset.NIGHT_OLED -> 0.06f
            else -> eff.warmth.coerceIn(WARMTH_MIN, WARMTH_MAX)
        }

        var filmic = eff.filmicStrength.coerceIn(FILMIC_MIN, FILMIC_MAX)
        var vibrance = eff.vibrance.coerceIn(VIBRANCE_MIN, VIBRANCE_MAX)
        if (eff.ambientAdaptive && ambientLux != null && ambientLux.isFinite()) {
            val a = normalizedAmbientLight(ambientLux)
            val trim = (a - 0.5f) * 0.10f
            filmic = (filmic + trim * 0.5f).coerceIn(FILMIC_MIN, FILMIC_MAX)
            vibrance = (vibrance + trim * 0.3f).coerceIn(VIBRANCE_MIN, VIBRANCE_MAX)
        }

        val splitX = if (eff.compareOriginal) {
            eff.splitPosition.coerceIn(SPLIT_MIN, SPLIT_MAX)
        } else {
            0.0f
        }

        return VideoEnhancementUniforms(
            sharpness = eff.sharpness.coerceIn(SHARPNESS_MIN, SHARPNESS_MAX),
            filmicStrength = filmic,
            shadowLift = eff.shadowLift.coerceIn(SHADOW_LIFT_MIN, SHADOW_LIFT_MAX),
            highlightRolloff = eff.highlightRolloff.coerceIn(HIGHLIGHT_ROLLOFF_MIN, HIGHLIGHT_ROLLOFF_MAX),
            vibrance = vibrance,
            skinProtect = eff.skinProtect.coerceIn(SKIN_PROTECT_MIN, SKIN_PROTECT_MAX),
            saturation = agslSat,
            blackFloor = eff.oledBlackFloor.coerceIn(BLACK_FLOOR_MIN, BLACK_FLOOR_MAX),
            dither = eff.debandDither.coerceIn(DITHER_MIN, DITHER_MAX),
            warmth = agslWarmth,
            splitX = splitX
        )
    }

    /**
     * Pure-Kotlin JVM reference evaluator mirroring the EXACT AGSL shader math (tone mapping,
     * OLED black-floor anchor, YCbCr skin-tone protection, perceptual vibrance, warmth, soft knee).
     * Used by deterministic perceptual QA unit tests across all presets and Fitzpatrick I-VI swatches.
     */
    fun evaluatePixelV2(
        r: Float,
        g: Float,
        b: Float,
        uniforms: VideoEnhancementUniforms
    ): FloatArray {
        val c0 = floatArrayOf(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
        val y = luma709(c0[0], c0[1], c0[2])
        if (y <= 1e-6f) return floatArrayOf(0f, 0f, 0f)

        val s = y * y * (3f - 2f * y)
        var y2 = y + (s - y) * uniforms.filmicStrength
        val om = 1f - y
        y2 += uniforms.shadowLift * y * om * om * om * 3f
        if (uniforms.highlightRolloff > 0f && y2 > 0.75f) {
            val t = ((y2 - 0.75f) / 0.25f).coerceIn(0f, 1f)
            y2 = 0.75f + 0.25f * (1f - (1f - t).toDouble().pow(1.0 + uniforms.highlightRolloff.toDouble()).toFloat())
        }
        if (uniforms.blackFloor > 0f) {
            y2 = max(y2 - uniforms.blackFloor, 0f) / max(1f - uniforms.blackFloor, 1e-4f)
        }
        y2 = y2.coerceIn(0f, 1f)

        val ratio = y2 / y
        var cr = c0[0] * ratio
        var cg = c0[1] * ratio
        var cb = c0[2] * ratio

        val skin = skinMaskYCbCr(c0[0], c0[1], c0[2])
        val mx = max(cr, max(cg, cb))
        val mn = min(cr, min(cg, cb))
        val sat = if (mx <= 1e-6f) 0f else (mx - mn) / mx
        val gain = uniforms.saturation * (1f + uniforms.vibrance * (1f - sat) * (1f - skin * uniforms.skinProtect))
        val yb = luma709(cr, cg, cb)
        cr = yb + (cr - yb) * gain
        cg = yb + (cg - yb) * gain
        cb = yb + (cb - yb) * gain

        val wShift = uniforms.warmth * (1f - 0.7f * skin)
        cr *= (1f + wShift)
        cb *= (1f - wShift)

        return applySoftKnee(cr, cg, cb)
    }

    private fun luma709(r: Float, g: Float, b: Float): Float =
        0.2126f * r + 0.7152f * g + 0.0722f * b

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    internal fun skinMaskYCbCr(r: Float, g: Float, b: Float): Float {
        val cb = -0.1146f * r - 0.3854f * g + 0.5000f * b
        val cr = 0.5000f * r - 0.4542f * g - 0.0458f * b
        val mb = smoothstep(-0.20f, -0.14f, cb) * (1f - smoothstep(0.0f, 0.05f, cb))
        val mr = smoothstep(0.0f, 0.03f, cr) * (1f - smoothstep(0.20f, 0.26f, cr))
        return mb * mr
    }

    private fun applySoftKnee(r: Float, g: Float, b: Float): FloatArray {
        var pr = max(r, 0f)
        var pg = max(g, 0f)
        var pb = max(b, 0f)
        val mx = max(pr, max(pg, pb))
        if (mx > 0.90f) {
            val compressed = 0.90f + 0.095f * (1f - exp((-(mx - 0.90f) / 0.14f).toDouble()).toFloat())
            val scale = compressed / mx
            pr *= scale
            pg *= scale
            pb *= scale
        }
        return floatArrayOf(pr.coerceIn(0f, 1f), pg.coerceIn(0f, 1f), pb.coerceIn(0f, 1f))
    }

    /**
     * Builds the 20-element ColorMatrix for [config]'s own parameters (no AUTO resolution).
     * OFF returns the identity matrix; AUTO is resolved by [buildEffectiveColorMatrixArray].
     */
    fun buildColorMatrixArray(config: VideoEnhancementConfig): FloatArray {
        if (config.preset == VideoEnhancementPreset.OFF) {
            return IDENTITY.copyOf()
        }
        val c = clamp(config)
        val saturation = saturationMatrix(c.saturation)
        val contrast = contrastBrightnessMatrix(c.contrast, c.brightness)
        val warmth = warmthMatrix(c.warmth)
        return multiply(warmth, multiply(contrast, saturation))
    }

    /** Color matrix for the effective (resolved) enhancement in the given player mode (API 26-32 fallback). */
    fun buildEffectiveColorMatrixArray(config: VideoEnhancementConfig, fullScreen: Boolean): FloatArray {
        if (shouldBypassRenderEffect(config, fullScreen)) {
            return IDENTITY.copyOf()
        }
        val effective = effectiveConfig(config, fullScreen)
        return if (effective.preset == VideoEnhancementPreset.AUTO) {
            buildColorMatrixArray(effective.copy(preset = VideoEnhancementPreset.CUSTOM))
        } else {
            buildColorMatrixArray(effective)
        }
    }

    private fun saturationMatrix(s: Float): FloatArray {
        val inv = 1f - s
        val r = 0.213f * inv
        val g = 0.715f * inv
        val b = 0.072f * inv
        return floatArrayOf(
            r + s, g, b, 0f, 0f,
            r, g + s, b, 0f, 0f,
            r, g, b + s, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    }

    private fun contrastBrightnessMatrix(contrast: Float, brightness: Float): FloatArray {
        val translate = 128f * (1f - contrast) + brightness
        return floatArrayOf(
            contrast, 0f, 0f, 0f, translate,
            0f, contrast, 0f, 0f, translate,
            0f, 0f, contrast, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    }

    private fun warmthMatrix(warmth: Float): FloatArray = floatArrayOf(
        1f + warmth, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f - warmth, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    /** Returns a x b for 4x5 color matrices (b applied first, then a). */
    private fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(20)
        for (row in 0 until 4) {
            for (col in 0 until 5) {
                var sum = 0f
                for (k in 0 until 4) {
                    sum += a[row * 5 + k] * b[k * 5 + col]
                }
                if (col == 4) sum += a[row * 5 + 4]
                out[row * 5 + col] = sum
            }
        }
        return out
    }
}

/**
 * Pure-Kotlin EMA smoother + hysteresis classifier for Sensor.TYPE_LIGHT readings.
 * Prevents room-light jitter from flickering brightness or ambient buckets.
 */
class AmbientLightSmoother(private val alpha: Float = 0.25f) {
    private var smoothedLux: Float? = null
    private var currentBucket: AmbientLightBucket? = null

    fun update(rawLux: Float): Pair<Float, AmbientLightBucket>? {
        if (!rawLux.isFinite() || rawLux < 0f) return null
        val prev = smoothedLux
        val next = if (prev == null) rawLux else prev + alpha * (rawLux - prev)
        smoothedLux = next
        val bucket = VideoEnhancer.ambientLightBucket(next, currentBucket) ?: return null
        currentBucket = bucket
        return next to bucket
    }

    fun reset() {
        smoothedLux = null
        currentBucket = null
    }
}
