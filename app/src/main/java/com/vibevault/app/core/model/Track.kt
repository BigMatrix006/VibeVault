package com.vibevault.app.core.model

enum class TrackSource {
    YOUTUBE,
    OFFLINE_AUDIO,
    OFFLINE_VIDEO
}

data class Track(
    val id: String,
    val source: TrackSource = TrackSource.YOUTUBE,
    val externalId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val hasVideo: Boolean = true,
    val dominantColorArgb: Int? = null,
    val isLiked: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long? = null,
    val genre: String? = null
) {
    val isOffline: Boolean
        get() = source == TrackSource.OFFLINE_AUDIO || source == TrackSource.OFFLINE_VIDEO

    val isOfflineAudio: Boolean
        get() = source == TrackSource.OFFLINE_AUDIO

    val isOfflineVideo: Boolean
        get() = source == TrackSource.OFFLINE_VIDEO

    val localFilePath: String?
        get() = if (isOffline) externalId else null

    val offlineFormatLabel: String?
        get() = when (source) {
            TrackSource.OFFLINE_AUDIO -> "MP3"
            TrackSource.OFFLINE_VIDEO -> "MP4"
            TrackSource.YOUTUBE -> null
        }

    companion object {
        fun canonicalId(externalId: String): String = "yt:$externalId"
        fun canonicalId(source: TrackSource, externalId: String): String = when (source) {
            TrackSource.YOUTUBE -> "yt:$externalId"
            TrackSource.OFFLINE_AUDIO -> "offline:mp3:$externalId"
            TrackSource.OFFLINE_VIDEO -> "offline:mp4:$externalId"
        }
    }
}
