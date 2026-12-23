package com.vibevault.app.core.model

enum class PlaybackMode {
    VIDEO,
    AUDIO
}

/**
 * Video quality preference / live stream quality for the official YouTube IFrame player.
 *
 * [iframeQuality] is the exact quality string used by YouTube's IFrame Player API
 * (setPlaybackQuality / setPlaybackQualityRange and the onPlaybackQualityChange event).
 */
enum class VideoQuality(
    val iframeQuality: String,
    val label: String,
    val shortLabel: String
) {
    AUTO("default", "Auto (Recommended)", "Auto"),
    HIGH_RES("highres", "4K / Highest", "4K"),
    HD1440("hd1440", "1440p QHD", "1440p"),
    HD1080("hd1080", "1080p HD", "1080p"),
    HD720("hd720", "720p HD", "720p"),
    LARGE_480("large", "480p", "480p"),
    MEDIUM_360("medium", "360p", "360p"),
    SMALL_240("small", "240p", "240p");

    companion object {
        /**
         * Qualities offered in the Video Quality menu, highest manual tier first after Auto
         * (240p is reported by YouTube but not offered). YouTube serves the closest available
         * stream at or below a requested tier.
         */
        val MENU_OPTIONS: List<VideoQuality> = listOf(AUTO, HIGH_RES, HD1440, HD1080, HD720, LARGE_480, MEDIUM_360)

        /** Maps a raw YouTube IFrame quality string (e.g. "hd720", "large") to a [VideoQuality]. */
        fun fromIframeQuality(raw: String?): VideoQuality = when (raw?.trim()?.lowercase()) {
            "highres" -> HIGH_RES
            "hd1440" -> HD1440
            "hd1080" -> HD1080
            "hd720" -> HD720
            "large" -> LARGE_480
            "medium" -> MEDIUM_360
            "small", "tiny" -> SMALL_240
            else -> AUTO
        }
    }
}

/**
 * Hardware rendering tier for Video Enhancement v2.
 * - [AGSL_SHADER]: Android 13+ (API 33+) single-pass AGSL RuntimeShader (CAS + filmic HDR + skin-safe vibrance).
 * - [COLOR_MATRIX_FALLBACK]: Android 8-12 (API 26-32) ColorMatrixColorFilter fallback.
 */
enum class VideoEnhancementEngineTier(val badgeLabel: String) {
    AGSL_SHADER("AGSL HDR"),
    COLOR_MATRIX_FALLBACK("Color Matrix")
}

/**
 * Ambient light bucket derived from the zero-permission Sensor.TYPE_LIGHT sensor.
 */
enum class AmbientLightBucket(val label: String) {
    DARK_ROOM("Dark Room"),
    INDOOR("Indoor"),
    BRIGHT("Bright")
}

/**
 * Real-time GPU Video Enhancement presets applied as a single-pass AGSL RuntimeShader on API 33+
 * (and a hardware ColorMatrixColorFilter fallback on API 26-32) over YouTubePlayerView and the
 * offline TextureView (never touching YouTube's cross-origin IFrame DOM or stream).
 */
enum class VideoEnhancementPreset(val label: String, val shortLabel: String) {
    /** Cinema HDR while watching in the expanded / full-screen player; neutral while minimized. */
    AUTO("Auto", "Auto"),
    OFF("Off", "Off"),
    CINEMA_HDR("Cinema HDR", "HDR"),
    VIVID_CLARITY("Vivid", "Vivid"),
    NIGHT_OLED("Night OLED", "Night"),
    CONCERT_LIVE("Concert Live", "Concert"),
    CUSTOM("Custom", "Custom");

    companion object {
        /** Chip order in the Video Enhance section: Auto first, then Off and curated presets. */
        val MENU_OPTIONS: List<VideoEnhancementPreset> = listOf(
            AUTO, OFF, CINEMA_HDR, VIVID_CLARITY, NIGHT_OLED, CONCERT_LIVE, CUSTOM
        )

        /** Curated preset pills shown beneath the 3-way Off | Auto | On mode bar. */
        val CURATED_PRESETS: List<VideoEnhancementPreset> = listOf(
            CINEMA_HDR, VIVID_CLARITY, NIGHT_OLED, CONCERT_LIVE, CUSTOM
        )
    }
}

/**
 * Video enhancement v2 configuration.
 *
 * Carries both the v2 single-pass AGSL shader parameters (CAS sharpness, filmic S-curve tone
 * mapping, shadow lift, highlight roll-off, skin-tone-safe vibrance, OLED black-floor anchor,
 * debanding dither, ambient-light adaptive toggle, live Before/After compare & split wipe) and
 * the v1 ColorMatrix fallback fields for API 26-32 parity.
 */
data class VideoEnhancementConfig(
    val preset: VideoEnhancementPreset = VideoEnhancementPreset.OFF,
    val contrast: Float = 1.0f,
    val saturation: Float = 1.0f,
    val brightness: Float = 0.0f,
    val warmth: Float = 0.0f,
    val hdrBoost: Boolean = false,
    val sharpness: Float = 0.0f,
    val filmicStrength: Float = 0.0f,
    val shadowLift: Float = 0.0f,
    val highlightRolloff: Float = 0.0f,
    val vibrance: Float = 0.0f,
    val skinProtect: Float = 0.85f,
    val oledBlackFloor: Float = 0.0f,
    val debandDither: Float = 0.0f,
    val ambientAdaptive: Boolean = true,
    val compareOriginal: Boolean = false,
    val splitPosition: Float = 0.0f
)

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

data class PlaybackState(
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackMode: PlaybackMode = PlaybackMode.VIDEO,
    val hasVideoTrack: Boolean = true,
    val videoAspectRatio: Float = 16f / 9f,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val audioLevels: List<Float> = emptyList(),
    val playbackSpeed: Float = 1.0f,
    val sleepTimerRemainingMs: Long? = null,
    val sleepTimerEndOfTrack: Boolean = false,
    val preferredQuality: VideoQuality = VideoQuality.AUTO,
    val activeQuality: VideoQuality = VideoQuality.AUTO,
    val videoEnhancement: VideoEnhancementConfig = VideoEnhancementConfig(),
    val errorMessage: String? = null
)

data class QueueState(
    val items: List<Track> = emptyList(),
    val currentIndex: Int = -1
) {
    val currentTrack: Track? get() = items.getOrNull(currentIndex)
    val hasNext: Boolean get() = items.isNotEmpty() && currentIndex in 0 until (items.size - 1)
    val hasPrevious: Boolean get() = items.isNotEmpty() && currentIndex > 0
}
