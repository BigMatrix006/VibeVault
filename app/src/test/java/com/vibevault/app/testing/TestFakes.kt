package com.vibevault.app.testing

import com.vibevault.app.core.data.local.PlaybackHistoryEntity
import com.vibevault.app.core.data.local.PlaylistEntity
import com.vibevault.app.core.data.local.PlaylistTrackCrossRef
import com.vibevault.app.core.data.local.PlaylistWithCountRow
import com.vibevault.app.core.data.local.QueueItemEntity
import com.vibevault.app.core.data.local.TrackEntity
import com.vibevault.app.core.data.local.VibeVaultDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException

/**
 * In-memory stand-in for the Room DAO that mirrors the SQL semantics declared in
 * VibeVaultDao (ordering, limits, REPLACE conflict strategy, cascade on playlist delete,
 * REPLACE on duplicate playlist entries) so repository behaviour can be tested on the JVM.
 */
class InMemoryVibeVaultDao : VibeVaultDao {
    private val tracks = MutableStateFlow<Map<String, TrackEntity>>(emptyMap())
    private val playlists = MutableStateFlow<Map<Long, PlaylistEntity>>(emptyMap())
    private val playlistTracks = MutableStateFlow<List<PlaylistTrackCrossRef>>(emptyList())
    private val queue = MutableStateFlow<List<QueueItemEntity>>(emptyList())
    private var nextPlaylistId = 1L
    val history = mutableListOf<PlaybackHistoryEntity>()
    var ftsFailure: Throwable? = null
    val ftsQueries = mutableListOf<String>()

    fun trackSnapshot(): Map<String, TrackEntity> = tracks.value
    fun playlistSnapshot(): Map<Long, PlaylistEntity> = playlists.value
    fun playlistRefs(playlistId: Long): List<PlaylistTrackCrossRef> =
        playlistTracks.value.filter { it.playlistId == playlistId }.sortedBy { it.position }

    override suspend fun upsertTrack(track: TrackEntity) {
        tracks.value = tracks.value + (track.id to track)
    }

    override suspend fun upsertTracks(tracks: List<TrackEntity>) = tracks.forEach { upsertTrack(it) }

    override suspend fun getTrackById(trackId: String): TrackEntity? = tracks.value[trackId]

    override fun observeLikedTracks(): Flow<List<TrackEntity>> = tracks.map { m ->
        m.values.filter { it.isLiked }
            .sortedWith(compareByDescending<TrackEntity> { it.lastPlayedAt ?: Long.MIN_VALUE }.thenBy { it.title })
    }

    override fun observeLikedTrackIds(): Flow<List<String>> =
        tracks.map { m -> m.values.filter { it.isLiked }.map { it.id } }

    override fun observeRecentlyPlayed(limit: Int): Flow<List<TrackEntity>> = tracks.map { m ->
        m.values.filter { it.lastPlayedAt != null }.sortedByDescending { it.lastPlayedAt }.take(limit)
    }

    override fun observeMostPlayed(limit: Int): Flow<List<TrackEntity>> = tracks.map { m ->
        m.values.filter { it.playCount > 0 }
            .sortedWith(compareByDescending<TrackEntity> { it.playCount }.thenByDescending { it.lastPlayedAt ?: 0L })
            .take(limit)
    }

    override suspend fun searchSavedTracksFts(ftsQuery: String, limit: Int): List<TrackEntity> {
        ftsQueries += ftsQuery
        ftsFailure?.let { throw it }
        val prefixes = ftsQuery.split(" ").filter { it.isNotBlank() }.map { it.removeSuffix("*").lowercase() }
        if (prefixes.isEmpty()) return emptyList()
        return tracks.value.values.filter { t ->
            val words = (t.title + " " + t.artist + " " + (t.album ?: "") + " " + (t.genre ?: ""))
                .lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
            prefixes.all { p -> words.any { it.startsWith(p) } }
        }.sortedWith(compareByDescending<TrackEntity> { it.playCount }.thenBy { it.title }).take(limit)
    }

    override suspend fun setTrackLiked(trackId: String, liked: Boolean) {
        tracks.value[trackId]?.let { tracks.value = tracks.value + (trackId to it.copy(isLiked = liked)) }
    }

    override suspend fun setDominantColor(trackId: String, argb: Int) {
        tracks.value[trackId]?.let { tracks.value = tracks.value + (trackId to it.copy(dominantColorArgb = argb)) }
    }

    override suspend fun recordTrackPlay(trackId: String, playedAt: Long) {
        tracks.value[trackId]?.let {
            tracks.value = tracks.value + (trackId to it.copy(playCount = it.playCount + 1, lastPlayedAt = playedAt))
        }
    }

    override suspend fun insertHistory(entry: PlaybackHistoryEntity) {
        history += entry
    }

    override suspend fun createPlaylist(playlist: PlaylistEntity): Long {
        val id = if (playlist.id == 0L) nextPlaylistId++ else playlist.id
        playlists.value = playlists.value + (id to playlist.copy(id = id))
        return id
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        playlists.value = playlists.value - playlistId
        playlistTracks.value = playlistTracks.value.filterNot { it.playlistId == playlistId } // ON DELETE CASCADE
    }

    override suspend fun touchPlaylist(playlistId: Long, updatedAt: Long) {
        playlists.value[playlistId]?.let { playlists.value = playlists.value + (playlistId to it.copy(updatedAt = updatedAt)) }
    }

    override fun observePlaylistsWithCount(): Flow<List<PlaylistWithCountRow>> =
        kotlinx.coroutines.flow.combine(playlists, playlistTracks) { ps, refs ->
                ps.values.sortedByDescending { it.updatedAt }.map { p ->
                    PlaylistWithCountRow(
                        id = p.id, name = p.name, description = p.description, coverUrl = p.coverUrl,
                        updatedAt = p.updatedAt, trackCount = refs.count { it.playlistId == p.id }
                    )
                }
            }

    override suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef) {
        // REPLACE on composite primary key (playlistId, trackId)
        playlistTracks.value = playlistTracks.value.filterNot { it.playlistId == ref.playlistId && it.trackId == ref.trackId } + ref
    }

    override suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        playlistTracks.value = playlistTracks.value.filterNot { it.playlistId == playlistId && it.trackId == trackId }
    }

    override suspend fun nextPlaylistPosition(playlistId: Long): Int =
        (playlistTracks.value.filter { it.playlistId == playlistId }.maxOfOrNull { it.position } ?: -1) + 1

    override fun observePlaylistTracks(playlistId: Long): Flow<List<TrackEntity>> =
        kotlinx.coroutines.flow.combine(playlistTracks, tracks) { refs, ts ->
            refs.filter { it.playlistId == playlistId }.sortedBy { it.position }.mapNotNull { ts[it.trackId] }
        }

    override suspend fun clearQueue() {
        queue.value = emptyList()
    }

    override suspend fun insertQueueItems(items: List<QueueItemEntity>) {
        val byPos = queue.value.associateBy { it.position }.toMutableMap()
        items.forEach { byPos[it.position] = it }
        queue.value = byPos.values.sortedBy { it.position }
    }

    override fun observeQueueTracks(): Flow<List<TrackEntity>> =
        kotlinx.coroutines.flow.combine(queue, tracks) { q, ts -> q.sortedBy { it.position }.mapNotNull { ts[it.trackId] } }

    override suspend fun getQueueTracksOnce(): List<TrackEntity> =
        queue.value.sortedBy { it.position }.mapNotNull { tracks.value[it.trackId] }

    override fun observeOfflineTracks(): Flow<List<TrackEntity>> = tracks.map { m ->
        m.values.filter { it.source == "OFFLINE_AUDIO" || it.source == "OFFLINE_VIDEO" }
            .sortedWith(compareByDescending<TrackEntity> { it.lastPlayedAt ?: Long.MIN_VALUE }.thenBy { it.title })
    }

    override suspend fun deleteTrackById(trackId: String) {
        tracks.value = tracks.value - trackId
        playlistTracks.value = playlistTracks.value.filterNot { it.trackId == trackId }
    }

    override suspend fun removeTrackFromQueue(trackId: String) {
        queue.value = queue.value.filterNot { it.trackId == trackId }
    }
}

/** Scriptable fake YouTube Data API v3 served through an OkHttp interceptor. */
class FakeYouTubeApi : Interceptor {
    val requestedUrls = mutableListOf<HttpUrl>()
    var searchStatus = 200
    var trendingStatus = 200
    var networkFailure: IOException? = null
    var searchItems: List<FakeVideo> = emptyList()
    var trendingItems: List<FakeVideo> = emptyList()

    data class FakeVideo(val id: String, val title: String, val channel: String, val duration: String = "PT3M0S")

    fun searchRequests(): List<HttpUrl> = requestedUrls.filter { it.encodedPath == "/youtube/v3/search" }

    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        requestedUrls += url
        networkFailure?.let { throw it }
        val (code, body) = when (url.encodedPath) {
            "/youtube/v3/search" -> searchStatus to searchJson(searchItems)
            "/youtube/v3/videos" -> if (url.queryParameter("chart") != null) {
                trendingStatus to videosJson(trendingItems)
            } else {
                200 to videosJson(searchItems + trendingItems)
            }
            else -> 404 to "{}"
        }
        return Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("\"", "\\\"")

    private fun searchJson(items: List<FakeVideo>) = items.joinToString(",", "{\"items\":[", "]}") { v ->
        "{\"id\":{\"kind\":\"youtube#video\",\"videoId\":\"" + v.id + "\"},\"snippet\":{\"title\":\"" + esc(v.title) +
            "\",\"channelTitle\":\"" + esc(v.channel) + "\",\"thumbnails\":{\"high\":{\"url\":\"https://i.ytimg.com/" + v.id + "/hq.jpg\"}}}}"
    }

    private fun videosJson(items: List<FakeVideo>) = items.distinctBy { it.id }.joinToString(",", "{\"items\":[", "]}") { v ->
        "{\"id\":\"" + v.id + "\",\"snippet\":{\"title\":\"" + esc(v.title) + "\",\"channelTitle\":\"" + esc(v.channel) +
            "\",\"thumbnails\":{\"high\":{\"url\":\"https://i.ytimg.com/" + v.id + "/hq.jpg\"}}},\"contentDetails\":{\"duration\":\"" +
            v.duration + "\"}}"
    }
}
