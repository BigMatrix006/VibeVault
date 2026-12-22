package com.vibevault.app.core.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class PlaylistWithCountRow(
    val id: Long,
    val name: String,
    val description: String,
    val coverUrl: String?,
    val updatedAt: Long,
    val trackCount: Int
)

@Dao
interface VibeVaultDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: TrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Query("SELECT * FROM tracks WHERE id = :trackId LIMIT 1")
    suspend fun getTrackById(trackId: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE isLiked = 1 ORDER BY lastPlayedAt DESC, title ASC")
    fun observeLikedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT id FROM tracks WHERE isLiked = 1")
    fun observeLikedTrackIds(): Flow<List<String>>

    @Query("SELECT * FROM tracks WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecentlyPlayed(limit: Int = 30): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE playCount > 0 ORDER BY playCount DESC, lastPlayedAt DESC LIMIT :limit")
    fun observeMostPlayed(limit: Int = 30): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT tracks.* FROM tracks
        JOIN tracks_fts ON tracks.rowid = tracks_fts.rowid
        WHERE tracks_fts MATCH :ftsQuery
        ORDER BY tracks.playCount DESC, tracks.title ASC
        LIMIT :limit
        """
    )
    suspend fun searchSavedTracksFts(ftsQuery: String, limit: Int = 40): List<TrackEntity>

    @Query("UPDATE tracks SET isLiked = :liked WHERE id = :trackId")
    suspend fun setTrackLiked(trackId: String, liked: Boolean)

    @Query("UPDATE tracks SET dominantColorArgb = :argb WHERE id = :trackId")
    suspend fun setDominantColor(trackId: String, argb: Int)

    @Query("UPDATE tracks SET playCount = playCount + 1, lastPlayedAt = :playedAt WHERE id = :trackId")
    suspend fun recordTrackPlay(trackId: String, playedAt: Long = System.currentTimeMillis())

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: PlaybackHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun createPlaylist(playlist: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("UPDATE playlists SET updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: Long, updatedAt: Long = System.currentTimeMillis())

    @Query(
        """
        SELECT p.id, p.name, p.description, p.coverUrl, p.updatedAt,
               COUNT(pt.trackId) AS trackCount
        FROM playlists p
        LEFT JOIN playlist_tracks pt ON p.id = pt.playlistId
        GROUP BY p.id
        ORDER BY p.updatedAt DESC
        """
    )
    fun observePlaylistsWithCount(): Flow<List<PlaylistWithCountRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun nextPlaylistPosition(playlistId: Long): Int

    @Query(
        """
        SELECT tracks.* FROM tracks
        INNER JOIN playlist_tracks ON tracks.id = playlist_tracks.trackId
        WHERE playlist_tracks.playlistId = :playlistId
        ORDER BY playlist_tracks.position ASC
        """
    )
    fun observePlaylistTracks(playlistId: Long): Flow<List<TrackEntity>>

    @Query("DELETE FROM queue_items")
    suspend fun clearQueue()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueueItems(items: List<QueueItemEntity>)

    @Transaction
    suspend fun replaceQueue(items: List<QueueItemEntity>) {
        clearQueue()
        if (items.isNotEmpty()) {
            insertQueueItems(items)
        }
    }

    @Query(
        """
        SELECT tracks.* FROM tracks
        INNER JOIN queue_items ON tracks.id = queue_items.trackId
        ORDER BY queue_items.position ASC
        """
    )
    fun observeQueueTracks(): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT tracks.* FROM tracks
        INNER JOIN queue_items ON tracks.id = queue_items.trackId
        ORDER BY queue_items.position ASC
        """
    )
    suspend fun getQueueTracksOnce(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE source IN ('OFFLINE_AUDIO', 'OFFLINE_VIDEO') ORDER BY lastPlayedAt DESC, title ASC")
    fun observeOfflineTracks(): Flow<List<TrackEntity>>

    @Query("DELETE FROM tracks WHERE id = :trackId")
    suspend fun deleteTrackById(trackId: String)

    @Query("DELETE FROM queue_items WHERE trackId = :trackId")
    suspend fun removeTrackFromQueue(trackId: String)
}
