package com.vibevault.app.core.playback

import android.content.SharedPreferences
import androidx.core.content.edit
import com.vibevault.app.core.model.VideoEnhancementConfig
import com.vibevault.app.core.model.VideoEnhancementPreset

/**
 * Persists the user's Video Enhancement v2 configuration in SharedPreferences.
 * Transient Before/After compare & split-wipe states are intentionally NOT persisted across restarts.
 */
object VideoEnhancementPrefs {
    private const val KEY_PRESET = "ve2_preset"
    private const val KEY_CONTRAST = "ve2_contrast"
    private const val KEY_SATURATION = "ve2_saturation"
    private const val KEY_BRIGHTNESS = "ve2_brightness"
    private const val KEY_WARMTH = "ve2_warmth"
    private const val KEY_HDR_BOOST = "ve2_hdr_boost"
    private const val KEY_SHARPNESS = "ve2_sharpness"
    private const val KEY_FILMIC = "ve2_filmic"
    private const val KEY_SHADOW_LIFT = "ve2_shadow_lift"
    private const val KEY_HIGHLIGHT_ROLLOFF = "ve2_highlight_rolloff"
    private const val KEY_VIBRANCE = "ve2_vibrance"
    private const val KEY_SKIN_PROTECT = "ve2_skin_protect"
    private const val KEY_BLACK_FLOOR = "ve2_black_floor"
    private const val KEY_DITHER = "ve2_dither"
    private const val KEY_AMBIENT_ADAPTIVE = "ve2_ambient_adaptive"

    fun load(prefs: SharedPreferences): VideoEnhancementConfig {
        val rawPreset = prefs.getString(KEY_PRESET, null) ?: return VideoEnhancementConfig()
        val preset = runCatching { VideoEnhancementPreset.valueOf(rawPreset) }
            .getOrDefault(VideoEnhancementPreset.OFF)
        val ambientAdaptive = prefs.getBoolean(KEY_AMBIENT_ADAPTIVE, true)
        if (preset != VideoEnhancementPreset.CUSTOM) {
            return VideoEnhancer.configForPreset(preset).copy(ambientAdaptive = ambientAdaptive)
        }
        val d = VideoEnhancer.CUSTOM_DEFAULTS
        return VideoEnhancer.clamp(
            VideoEnhancementConfig(
                preset = VideoEnhancementPreset.CUSTOM,
                contrast = prefs.getFloat(KEY_CONTRAST, d.contrast),
                saturation = prefs.getFloat(KEY_SATURATION, d.saturation),
                brightness = prefs.getFloat(KEY_BRIGHTNESS, d.brightness),
                warmth = prefs.getFloat(KEY_WARMTH, d.warmth),
                hdrBoost = prefs.getBoolean(KEY_HDR_BOOST, d.hdrBoost),
                sharpness = prefs.getFloat(KEY_SHARPNESS, d.sharpness),
                filmicStrength = prefs.getFloat(KEY_FILMIC, d.filmicStrength),
                shadowLift = prefs.getFloat(KEY_SHADOW_LIFT, d.shadowLift),
                highlightRolloff = prefs.getFloat(KEY_HIGHLIGHT_ROLLOFF, d.highlightRolloff),
                vibrance = prefs.getFloat(KEY_VIBRANCE, d.vibrance),
                skinProtect = prefs.getFloat(KEY_SKIN_PROTECT, d.skinProtect),
                oledBlackFloor = prefs.getFloat(KEY_BLACK_FLOOR, d.oledBlackFloor),
                debandDither = prefs.getFloat(KEY_DITHER, d.debandDither),
                ambientAdaptive = ambientAdaptive
            )
        )
    }

    fun save(prefs: SharedPreferences, config: VideoEnhancementConfig) {
        val c = VideoEnhancer.clamp(config)
        prefs.edit {
            putString(KEY_PRESET, c.preset.name)
            putFloat(KEY_CONTRAST, c.contrast)
            putFloat(KEY_SATURATION, c.saturation)
            putFloat(KEY_BRIGHTNESS, c.brightness)
            putFloat(KEY_WARMTH, c.warmth)
            putBoolean(KEY_HDR_BOOST, c.hdrBoost)
            putFloat(KEY_SHARPNESS, c.sharpness)
            putFloat(KEY_FILMIC, c.filmicStrength)
            putFloat(KEY_SHADOW_LIFT, c.shadowLift)
            putFloat(KEY_HIGHLIGHT_ROLLOFF, c.highlightRolloff)
            putFloat(KEY_VIBRANCE, c.vibrance)
            putFloat(KEY_SKIN_PROTECT, c.skinProtect)
            putFloat(KEY_BLACK_FLOOR, c.oledBlackFloor)
            putFloat(KEY_DITHER, c.debandDither)
            putBoolean(KEY_AMBIENT_ADAPTIVE, c.ambientAdaptive)
        }
    }
}
