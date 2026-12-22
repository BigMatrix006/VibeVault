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
import com.vibevault.app.core.network.YouTubeDataApiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class OnlineMusicRepository(
    private val dao: VibeVaultDao,
    private val youtubeClient: YouTubeDataApiClient,
    private val trendingTtlMs: Long = TRENDING_TTL_MS,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private data class TrendingEntry(val tracks: List<Track>, val cachedAtMs: Long)

    // In-memory TTL cache for YouTube trending charts keyed by requested limit.
    private val trendingCache = java.util.concurrent.ConcurrentHashMap<Int, TrendingEntry>()

    fun hasYouTubeApiKey(): Boolean = youtubeClient.hasConfiguredApiKey()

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

    /**
     * Trending music with an in-memory TTL fast path: reopening Home or switching tabs returns
     * the cached chart instantly without re-hitting YouTube Data API v3 (also saves quota).
     * Pass [forceRefresh] = true (e.g. user taps Refresh) to bypass the cache.
     * Failures are never cached.
     */
    suspend fun getTrendingMusic(limit: Int = 20, forceRefresh: Boolean = false): Result<List<Track>> {
        if (!forceRefresh) {
            trendingCache[limit]?.let { entry ->
                if (clock() - entry.cachedAtMs <= trendingTtlMs) return Result.success(entry.tracks)
                trendingCache.remove(limit, entry)
            }
        }
        val result = youtubeClient.getTrendingMusicVideos(limit)
        result.onSuccess { tracks ->
            if (tracks.isNotEmpty()) trendingCache[limit] = TrendingEntry(tracks, clock())
        }
        return result
    }

    /** Drops all cached trending charts (e.g. after the API key changes). */
    fun invalidateTrendingCache() {
        trendingCache.clear()
    }

    suspend fun searchOnline(
        query: String,
        filter: SearchFilter = SearchFilter.ALL
    ): Result<List<Track>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Result.success(emptyList())

        // Allow pasting any YouTube URL directly to play immediately via official IFrame Player
        YouTubeDataApiClient.directTrackFromUrl(trimmed)?.let { directTrack ->
            return Result.success(listOf(directTrack))
        }

        val shapedQuery = when (filter) {
            SearchFilter.ALL -> trimmed
            SearchFilter.SONGS -> "$trimmed official audio"
            SearchFilter.VIDEOS -> "$trimmed official music video"
            SearchFilter.ARTISTS -> "$trimmed topic"
        }
        return youtubeClient.searchMusicVideos(shapedQuery)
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

    companion object {
        /** Trending charts refresh at most every 10 minutes unless force-refreshed. */
        const val TRENDING_TTL_MS: Long = 10 * 60 * 1000L
    }
}
