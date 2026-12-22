package com.vibevault.app.core.model

enum class PlaybackMode {
    VIDEO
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
