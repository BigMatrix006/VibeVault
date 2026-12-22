package com.vibevault.app.core.playback

import com.vibevault.app.core.model.VideoEnhancementConfig
import com.vibevault.app.core.model.VideoEnhancementPreset

/**
 * Pure, unit-testable math for the real-time GPU Video Enhancement Engine.
 *
 * Produces the exact 20-element 4x5 color matrix that Android applies through a hardware
 * ColorMatrixColorFilter (RenderEffect on API 31+, a hardware layer paint on API 26-30) over the
 * official YouTubePlayerView. Nothing here touches YouTube's cross-origin IFrame DOM or the stream:
 * the enhancement is a compositor color transform only (cross-origin safe, Play Store compliant).
 *
 * Matrix composition order (applied to each pixel): saturation -> contrast + brightness -> warmth.
 * Coefficients match android.graphics.ColorMatrix (saturation luminance weights 0.213 / 0.715 / 0.072).
 */
object VideoEnhancer {

    const val CONTRAST_MIN = 0.80f
    const val CONTRAST_MAX = 1.45f
    const val SATURATION_MIN = 0.50f
    const val SATURATION_MAX = 1.60f
    const val BRIGHTNESS_MIN = -30f
    const val BRIGHTNESS_MAX = 30f
    const val WARMTH_MIN = -0.15f
    const val WARMTH_MAX = 0.20f

    /** Default parameters used when the user first switches to Custom or presses Reset. */
    val CUSTOM_DEFAULTS: VideoEnhancementConfig = VideoEnhancementConfig(
        preset = VideoEnhancementPreset.CUSTOM,
        contrast = 1.10f,
        saturation = 1.12f,
        brightness = 2f,
        warmth = 0.0f,
        hdrBoost = false
    )

    private val IDENTITY = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )

    /** Fixed parameters for a preset. CUSTOM keeps its own user-tuned (clamped) values. */
    fun configForPreset(preset: VideoEnhancementPreset): VideoEnhancementConfig = when (preset) {
        VideoEnhancementPreset.AUTO -> VideoEnhancementConfig(preset = VideoEnhancementPreset.AUTO)
        VideoEnhancementPreset.OFF -> VideoEnhancementConfig(preset = VideoEnhancementPreset.OFF)
        VideoEnhancementPreset.CINEMA_HDR -> VideoEnhancementConfig(
            preset = preset, contrast = 1.18f, saturation = 1.16f, brightness = 6f, warmth = 0.04f, hdrBoost = true
        )
        VideoEnhancementPreset.VIVID_CLARITY -> VideoEnhancementConfig(
            preset = preset, contrast = 1.24f, saturation = 1.30f, brightness = 4f, warmth = 0.0f, hdrBoost = true
        )
        VideoEnhancementPreset.NIGHT_OLED -> VideoEnhancementConfig(
            preset = preset, contrast = 1.10f, saturation = 0.94f, brightness = -10f, warmth = 0.10f, hdrBoost = false
        )
        VideoEnhancementPreset.CUSTOM -> CUSTOM_DEFAULTS
    }

    /** Clamps every tunable parameter into its supported range (NaN falls back to neutral). */
    fun clamp(config: VideoEnhancementConfig): VideoEnhancementConfig = config.copy(
        contrast = clampRange(config.contrast, CONTRAST_MIN, CONTRAST_MAX, 1.0f),
        saturation = clampRange(config.saturation, SATURATION_MIN, SATURATION_MAX, 1.0f),
        brightness = clampRange(config.brightness, BRIGHTNESS_MIN, BRIGHTNESS_MAX, 0.0f),
        warmth = clampRange(config.warmth, WARMTH_MIN, WARMTH_MAX, 0.0f)
    )

    private fun clampRange(value: Float, min: Float, max: Float, fallback: Float): Float =
        if (value.isNaN()) fallback else value.coerceIn(min, max)

    /**
     * Resolves what is actually rendered right now.
     * - Fixed presets always use their canonical parameters.
     * - CUSTOM uses its clamped user values.
     * - AUTO applies Cinema HDR (+ HDR screen boost) while watching in the expanded / full-screen
     *   player, and stays neutral (Off) while minimized in the Mini-Player.
     */
    fun effectiveConfig(config: VideoEnhancementConfig, fullScreen: Boolean): VideoEnhancementConfig =
        when (config.preset) {
            VideoEnhancementPreset.AUTO ->
                if (fullScreen) configForPreset(VideoEnhancementPreset.CINEMA_HDR).copy(preset = VideoEnhancementPreset.AUTO)
                else configForPreset(VideoEnhancementPreset.OFF).copy(preset = VideoEnhancementPreset.AUTO)
            VideoEnhancementPreset.CUSTOM -> clamp(config).copy(preset = VideoEnhancementPreset.CUSTOM)
            else -> configForPreset(config.preset)
        }

    /** True when the effective enhancement changes nothing on screen (neutral color + no HDR boost). */
    fun isEffectivelyActive(config: VideoEnhancementConfig, fullScreen: Boolean): Boolean {
        val effective = effectiveConfig(config, fullScreen)
        return !isIdentity(effective) || effective.hdrBoost
    }

    /** Short badge for the quality pill while enhancement is live, or null when neutral. */
    fun badgeLabel(config: VideoEnhancementConfig, fullScreen: Boolean): String? {
        if (!isEffectivelyActive(config, fullScreen)) return null
        return when (config.preset) {
            VideoEnhancementPreset.AUTO -> "Auto HDR"
            VideoEnhancementPreset.CINEMA_HDR -> "HDR"
            VideoEnhancementPreset.VIVID_CLARITY -> "Vivid"
            VideoEnhancementPreset.NIGHT_OLED -> "Night"
            VideoEnhancementPreset.CUSTOM -> if (effectiveConfig(config, fullScreen).hdrBoost) "Custom HDR" else "Custom"
            VideoEnhancementPreset.OFF -> null
        }
    }

    /** True when [config]'s own parameters produce the identity matrix and no HDR boost. */
    fun isIdentity(config: VideoEnhancementConfig): Boolean {
        if (config.hdrBoost) return false
        val m = buildColorMatrixArray(config)
        return m.indices.all { kotlin.math.abs(m[it] - IDENTITY[it]) < 1e-4f }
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

    /** Color matrix for the effective (resolved) enhancement in the given player mode. */
    fun buildEffectiveColorMatrixArray(config: VideoEnhancementConfig, fullScreen: Boolean): FloatArray {
        val effective = effectiveConfig(config, fullScreen)
        // Resolved AUTO carries Cinema HDR / neutral parameters; evaluate them by parameters, not preset.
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
