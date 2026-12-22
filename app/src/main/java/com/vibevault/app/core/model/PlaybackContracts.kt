package com.vibevault.app.core.model

enum class PlaybackMode {
    VIDEO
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
