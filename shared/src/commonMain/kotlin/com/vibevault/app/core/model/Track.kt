package com.vibevault.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class TrackSource {
    YOUTUBE,
    OFFLINE_AUDIO,
    OFFLINE_VIDEO
}

@Serializable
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

    /**
     * Canonical public URL that can be shared or copied, or null when the track has no shareable link.
     * YouTube tracks with a well-formed 11-character video ID return https://www.youtube.com/watch?v=<id>;
     * offline MP3 / MP4 files live only on this device, so they return null (no dead Copy Link buttons).
     */
    fun shareableUrl(): String? {
        if (source != TrackSource.YOUTUBE) return null
        val videoId = externalId.trim()
        if (!YOUTUBE_VIDEO_ID.matches(videoId)) return null
        return "https://www.youtube.com/watch?v=$videoId"
    }

    val offlineFormatLabel: String?
        get() = when (source) {
            TrackSource.OFFLINE_AUDIO -> "MP3"
            TrackSource.OFFLINE_VIDEO -> "MP4"
            TrackSource.YOUTUBE -> null
        }

    companion object {
        private val YOUTUBE_VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")

        fun canonicalId(externalId: String): String = "yt:$externalId"
        fun canonicalId(source: TrackSource, externalId: String): String = when (source) {
            TrackSource.YOUTUBE -> "yt:$externalId"
            TrackSource.OFFLINE_AUDIO -> "offline:mp3:$externalId"
            TrackSource.OFFLINE_VIDEO -> "offline:mp4:$externalId"
        }

        fun youtube(
            externalId: String,
            title: String,
            artist: String,
            durationMs: Long = 0L,
            artworkUrl: String? = null,
            album: String? = null,
            genre: String? = null
        ): Track = Track(
            id = canonicalId(TrackSource.YOUTUBE, externalId),
            source = TrackSource.YOUTUBE,
            externalId = externalId,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artworkUrl = artworkUrl ?: "https://i.ytimg.com/vi/$externalId/hqdefault.jpg",
            hasVideo = true,
            genre = genre
        )
    }
}
