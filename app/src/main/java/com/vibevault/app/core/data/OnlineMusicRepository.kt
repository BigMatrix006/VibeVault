package com.vibevault.app.core.data

import com.vibevault.app.core.data.local.PlaybackHistoryEntity
import com.vibevault.app.core.data.local.PlaylistEntity
import com.vibevault.app.core.data.local.PlaylistTrackCrossRef
import com.vibevault.app.core.data.local.QueueItemEntity
import com.vibevault.app.core.data.local.VibeVaultDao
import com.vibevault.app.core.data.local.toDomain
import com.vibevault.app.core.data.local.toEntity
import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.network.AudiusApiClient
import com.vibevault.app.core.network.YouTubeDataApiClient
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class OnlineMusicRepository(
    private val dao: VibeVaultDao,
    private val youtubeClient: YouTubeDataApiClient,
    private val audiusClient: AudiusApiClient
) {
    fun observeLikedTracks(): Flow<List<Track>> =
        dao.observeLikedTracks().map { list -> list.map { it.toDomain() } }

    fun observeLikedTrackIds(): Flow<Set<String>> =
        dao.observeLikedTrackIds().map { it.toSet() }

    fun observeRecentlyPlayed(limit: Int = 30): Flow<List<Track>> =
        dao.observeRecentlyPlayed(limit).map { list -> list.map { it.toDomain() } }

    fun observeMostPlayed(limit: Int = 30): Flow<List<Track>> =
        dao.observeMostPlayed(limit).map { list -> list.map { it.toDomain() } }

    fun observePlaylists(): Flow<List<PlaylistSummary>> =
        dao.observePlaylistsWithCount().map { list ->
            list.map {
                PlaylistSummary(
                    id = it.id,
                    name = it.name,
                    description = it.description,
                    coverUrl = it.coverUrl,
                    trackCount = it.trackCount,
                    updatedAt = it.updatedAt
                )
            }
        }

    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        dao.observePlaylistTracks(playlistId).map { list -> list.map { it.toDomain() } }

    fun observeQueueTracks(): Flow<List<Track>> =
        dao.observeQueueTracks().map { list -> list.map { it.toDomain() } }

    suspend fun getSavedQueueOnce(): List<Track> =
        dao.getQueueTracksOnce().map { it.toDomain() }

    suspend fun saveQueue(tracks: List<Track>) {
        tracks.forEach { t ->
            if (dao.getTrackById(t.id) == null) {
                dao.upsertTrack(t.toEntity())
            }
        }
        dao.clearQueue()
        if (tracks.isNotEmpty()) {
            dao.insertQueueItems(
                tracks.mapIndexed { idx, t -> QueueItemEntity(position = idx, trackId = t.id) }
            )
        }
    }

    suspend fun searchSavedTracksFts(ftsQuery: String, limit: Int = 40): List<Track> =
        runCatching { dao.searchSavedTracksFts(ftsQuery, limit).map { it.toDomain() } }
            .getOrDefault(emptyList())

    suspend fun getTrendingAudius(limit: Int = 20): Result<List<Track>> =
        audiusClient.getTrendingTracks(limit)

    suspend fun searchOnline(
        query: String,
        filter: SearchFilter = SearchFilter.ALL
    ): List<Track> = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@coroutineScope emptyList()

        // Allow pasting any YouTube URL directly to play immediately via official IFrame Player
        YouTubeDataApiClient.directTrackFromUrl(trimmed)?.let { directTrack ->
            return@coroutineScope listOf(directTrack)
        }

        val includeYoutube = filter in setOf(SearchFilter.ALL, SearchFilter.YOUTUBE, SearchFilter.VIDEOS)
        val includeAudius = filter in setOf(SearchFilter.ALL, SearchFilter.AUDIUS, SearchFilter.ARTISTS)

        val ytDeferred = if (includeYoutube) {
            async<List<Track>> { youtubeClient.searchMusicVideos(trimmed).getOrDefault(emptyList()) }
        } else null

        val audiusDeferred = if (includeAudius) {
            async<List<Track>> { audiusClient.searchTracks(trimmed).getOrDefault(emptyList()) }
        } else null

        val ytResults = ytDeferred?.await().orEmpty()
        val audiusResults = audiusDeferred?.await().orEmpty()

        val merged = mutableListOf<Track>()
        val maxSize = maxOf(ytResults.size, audiusResults.size)
        for (i in 0 until maxSize) {
            ytResults.getOrNull(i)?.let(merged::add)
            audiusResults.getOrNull(i)?.let(merged::add)
        }
        merged
    }

    suspend fun recordPlay(track: Track) {
        val existing = dao.getTrackById(track.id)
        if (existing == null) {
            dao.upsertTrack(track.copy(playCount = 1, lastPlayedAt = System.currentTimeMillis()).toEntity())
        } else {
            dao.recordTrackPlay(track.id)
        }
        dao.insertHistory(PlaybackHistoryEntity(trackId = track.id))
    }

    suspend fun toggleLike(track: Track): Boolean {
        val existing = dao.getTrackById(track.id)
        val nextLiked = !(existing?.isLiked ?: track.isLiked)
        if (existing == null) {
            dao.upsertTrack(track.copy(isLiked = nextLiked).toEntity())
        } else {
            dao.setTrackLiked(track.id, nextLiked)
        }
        return nextLiked
    }

    suspend fun saveDominantColor(trackId: String, argb: Int) {
        dao.setDominantColor(trackId, argb)
    }

    suspend fun createPlaylist(name: String, description: String = ""): Long =
        dao.createPlaylist(PlaylistEntity(name = name.trim(), description = description.trim()))

    suspend fun deletePlaylist(playlistId: Long) {
        dao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, track: Track) {
        if (dao.getTrackById(track.id) == null) {
            dao.upsertTrack(track.toEntity())
        }
        val pos = dao.nextPlaylistPosition(playlistId)
        dao.addTrackToPlaylist(
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = track.id,
                position = pos
            )
        )
        dao.touchPlaylist(playlistId)
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        dao.removeTrackFromPlaylist(playlistId, trackId)
        dao.touchPlaylist(playlistId)
    }
}
