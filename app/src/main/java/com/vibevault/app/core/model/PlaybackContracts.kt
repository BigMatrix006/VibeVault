package com.vibevault.app.core.model

enum class PlaybackMode {
    AUDIO,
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
    val playbackMode: PlaybackMode = PlaybackMode.AUDIO,
    val hasVideoTrack: Boolean = false,
    val videoAspectRatio: Float = 16f / 9f,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val audioLevels: List<Float> = emptyList(),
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

data class DspState(
    val enabled: Boolean = false,
    val presetName: String = "Flat",
    val bandLevelsMb: List<Int> = List(5) { 0 },
    val bassBoostStrength: Int = 0,
    val loudnessGainMb: Int = 0,
    val supported: Boolean = true
)
