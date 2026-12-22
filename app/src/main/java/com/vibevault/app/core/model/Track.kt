package com.vibevault.app.core.model

enum class TrackSource {
    YOUTUBE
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
    companion object {
        fun canonicalId(externalId: String): String = "yt:$externalId"
        fun canonicalId(source: TrackSource, externalId: String): String = "yt:$externalId"
    }
}
