package com.vibevault.app.core.model

enum class TrackSource {
    YOUTUBE,
    AUDIUS
}

data class Track(
    val id: String,
    val source: TrackSource,
    val externalId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val streamUrl: String? = null,
    val hasVideo: Boolean = source == TrackSource.YOUTUBE,
    val dominantColorArgb: Int? = null,
    val isLiked: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long? = null,
    val genre: String? = null
) {
    companion object {
        fun canonicalId(source: TrackSource, externalId: String): String = when (source) {
            TrackSource.YOUTUBE -> "yt:$externalId"
            TrackSource.AUDIUS -> "audius:$externalId"
        }
    }
}
