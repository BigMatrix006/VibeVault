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
import com.vibevault.app.core.location.DeviceRegion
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
    private val trendingCache = java.util.concurrent.ConcurrentHashMap<String, TrendingEntry>()

    fun hasYouTubeApiKey(): Boolean = youtubeClient.hasConfiguredApiKey()

    fun observeLikedTracks(): Flow<List<Track>> =
        dao.observeLikedTracks().map { list -> list.map { it.toDomain() } }

    fun observeLikedTrackIds(): Flow<Set<String>> =
        dao.observeLikedTrackIds().map { it.toSet() }

    fun observeRecentlyPlayed(limit: Int = 30): Flow<List<Track>> =
        dao.observeRecentlyPlayed(limit).map { list -> list.map { it.toDomain() } }

    fun observeMostPlayed(limit: Int = 30): Flow<List<Track>> =
        dao.observeMostPlayed(limit).map { list -> list.map { it.toDomain() } }

    fun observeOfflineTracks(): Flow<List<Track>> =
        dao.observeOfflineTracks().map { list -> list.map { it.toDomain() } }

    suspend fun upsertOfflineTrack(track: Track) {
        dao.upsertTrack(track.toEntity())
    }

    suspend fun deleteTrack(trackId: String) {
        dao.removeTrackFromQueue(trackId)
        dao.deleteTrackById(trackId)
    }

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
        dao.replaceQueue(
            tracks.mapIndexed { idx, t -> QueueItemEntity(position = idx, trackId = t.id) }
        )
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
    suspend fun getTrendingMusic(
        limit: Int = 20,
        forceRefresh: Boolean = false,
        regionCode: String = DEFAULT_REGION
    ): Result<List<Track>> {
        val region = regionCode.trim().uppercase().ifEmpty { DEFAULT_REGION }
        val cacheKey = region + "|" + limit
        if (!forceRefresh) {
            trendingCache[cacheKey]?.let { entry ->
                if (clock() - entry.cachedAtMs <= trendingTtlMs) return Result.success(entry.tracks)
                trendingCache.remove(cacheKey, entry)
            }
        }
        val result = youtubeClient.getTrendingMusicVideos(limit, region)
        result.onSuccess { tracks ->
            if (tracks.isNotEmpty()) trendingCache[cacheKey] = TrendingEntry(tracks, clock())
        }
        return result
    }

    /**
     * Instant "Top Hits in <City/Country>" for the device region:
     * 1) YouTube mostPopular music chart for [region].countryCode,
     * 2) localized search "Top music hits <countryName>" when that chart is empty / unavailable (404),
     * 3) the global US chart as the last resort.
     */
    suspend fun getLocalTopHits(
        region: DeviceRegion,
        limit: Int = 20,
        forceRefresh: Boolean = false
    ): LocalTopHits {
        val regional = getTrendingMusic(limit, forceRefresh, region.countryCode)
        regional.getOrNull()?.takeIf { it.isNotEmpty() }?.let {
            return LocalTopHits(it, region.topHitsTitle, region.countryCode, LocalTopHits.Source.REGIONAL_CHART)
        }
        val searched = youtubeClient.searchMusicVideos(region.localSearchQuery, limit).getOrNull().orEmpty()
        if (searched.isNotEmpty()) {
            return LocalTopHits(searched, region.topHitsTitle, region.countryCode, LocalTopHits.Source.LOCALIZED_SEARCH)
        }
        if (region.countryCode != DEFAULT_REGION) {
            val global = getTrendingMusic(limit, forceRefresh, DEFAULT_REGION).getOrNull().orEmpty()
            if (global.isNotEmpty()) {
                return LocalTopHits(global, region.topHitsTitle, DEFAULT_REGION, LocalTopHits.Source.GLOBAL_CHART)
            }
        }
        return LocalTopHits(emptyList(), region.topHitsTitle, region.countryCode, LocalTopHits.Source.NONE)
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

        // Allow pasting any YouTube URL directly to play immediately with zero network latency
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


    /**
     * Optional non-blocking enrichment for a pasted YouTube URL when an API key is configured.
     */
    suspend fun enrichDirectUrlTrack(url: String): Track? {
        val direct = YouTubeDataApiClient.directTrackFromUrl(url) ?: return null
        if (!youtubeClient.hasConfiguredApiKey()) return direct
        return youtubeClient.getVideoMetadataBatch(listOf(direct.externalId))
            .getOrNull()?.get(direct.externalId) ?: direct
    }

    /**
     * Pre-warms upcoming queue tracks: warms thumbnail URLs into the shared HTTP cache and
     * batch-enriches any tracks missing duration or real metadata. Never throws.
     */
    suspend fun preWarmTracks(tracks: List<Track>): List<Track> {
        if (tracks.isEmpty()) return emptyList()
        val onlineTracks = tracks.filterNot { it.isOffline }
        if (onlineTracks.isEmpty()) return tracks
        val urls = onlineTracks.mapNotNull { it.artworkUrl?.takeIf { u -> u.startsWith("https://") } }
        if (urls.isNotEmpty()) {
            runCatching { youtubeClient.preWarmThumbnailUrls(urls) }
        }
        val needsMetadata = onlineTracks.filter { it.durationMs <= 0L || it.title.startsWith("YouTube Video (") }
        if (needsMetadata.isEmpty() || !youtubeClient.hasConfiguredApiKey()) return tracks
        val enrichedMap = youtubeClient.getVideoMetadataBatch(needsMetadata.map { it.externalId })
            .getOrDefault(emptyMap())
        if (enrichedMap.isEmpty()) return tracks
        return tracks.map { track ->
            val rich = enrichedMap[track.externalId]
            if (rich != null) {
                val merged = track.copy(
                    title = rich.title,
                    artist = rich.artist,
                    durationMs = if (rich.durationMs > 0L) rich.durationMs else track.durationMs,
                    artworkUrl = rich.artworkUrl ?: track.artworkUrl
                )
                if (dao.getTrackById(merged.id) != null) {
                    runCatching { dao.upsertTrack(merged.toEntity()) }
                }
                merged
            } else {
                track
            }
        }
    }

    companion object {
        /** Trending charts refresh at most every 10 minutes unless force-refreshed. */
        const val TRENDING_TTL_MS: Long = 10 * 60 * 1000L
        const val DEFAULT_REGION = "US"
    }
}

/** Result of [OnlineMusicRepository.getLocalTopHits] with the chart source that served it. */
data class LocalTopHits(
    val tracks: List<Track>,
    val title: String,
    val servedRegionCode: String,
    val source: Source
) {
    enum class Source { REGIONAL_CHART, LOCALIZED_SEARCH, GLOBAL_CHART, NONE }
}
