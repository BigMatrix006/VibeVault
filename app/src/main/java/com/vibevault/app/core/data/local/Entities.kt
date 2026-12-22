package com.vibevault.app.core.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val source: String,
    val externalId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val streamUrl: String? = null,
    val hasVideo: Boolean = false,
    val dominantColorArgb: Int? = null,
    val isLiked: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long? = null,
    val genre: String? = null
)

@Fts4(contentEntity = TrackEntity::class)
@Entity(tableName = "tracks_fts")
data class TrackFtsEntity(
    val title: String,
    val artist: String,
    val album: String?,
    val genre: String?
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val coverUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("playlistId"), Index("trackId")]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: String,
    val position: Int,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playback_history",
    indices = [Index("trackId"), Index("playedAt")]
)
data class PlaybackHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: String,
    val playedAt: Long = System.currentTimeMillis(),
    val listenedMs: Long = 0L
)

@Entity(tableName = "dsp_presets")
data class DspPresetEntity(
    @PrimaryKey val name: String,
    val bandLevelsCsv: String,
    val bassBoostStrength: Int = 0,
    val loudnessGainMb: Int = 0
)


@Entity(
    tableName = "queue_items",
    indices = [Index("position")]
)
data class QueueItemEntity(
    @PrimaryKey val position: Int,
    val trackId: String,
    val addedAt: Long = System.currentTimeMillis()
)

fun TrackEntity.toDomain(): Track = Track(
    id = id,
    source = runCatching { TrackSource.valueOf(source) }.getOrDefault(TrackSource.AUDIUS),
    externalId = externalId,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUrl = artworkUrl,
    streamUrl = streamUrl,
    hasVideo = hasVideo,
    dominantColorArgb = dominantColorArgb,
    isLiked = isLiked,
    playCount = playCount,
    lastPlayedAt = lastPlayedAt,
    genre = genre
)

fun Track.toEntity(): TrackEntity = TrackEntity(
    id = id,
    source = source.name,
    externalId = externalId,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUrl = artworkUrl,
    streamUrl = streamUrl,
    hasVideo = hasVideo,
    dominantColorArgb = dominantColorArgb,
    isLiked = isLiked,
    playCount = playCount,
    lastPlayedAt = lastPlayedAt,
    genre = genre
)
