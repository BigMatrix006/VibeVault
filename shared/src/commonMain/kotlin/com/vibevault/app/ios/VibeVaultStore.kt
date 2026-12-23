package com.vibevault.app.ios

import com.vibevault.app.core.model.DiscoveryUiState
import com.vibevault.app.core.model.PlaybackMode
import com.vibevault.app.core.model.PlaybackState
import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.QueueState
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.SearchUiState
import com.vibevault.app.core.model.SmartMix
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.playback.PlayerDisplayMode
import com.vibevault.app.core.playback.PlayerDisplayModeTransitions
import com.vibevault.app.feature.playlists.PlaylistQueueCoordinator
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Shared iPhone session: Home discovery, Search, Library vault, and Now Playing queue.
 * All mutations go through this store so SwiftUI stays bound to Kotlin models.
 */
internal expect fun platformNowMs(): Long

class VibeVaultStore internal constructor(
    private val clock: () -> Long
) {
    constructor() : this(clock = { platformNowMs() })

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    var selectedTab: Int = 0
        private set
    var playerDisplayMode: PlayerDisplayMode = PlayerDisplayMode.MINI
        private set
    var discovery: DiscoveryUiState = DiscoveryUiState()
        private set
    var search: SearchUiState = SearchUiState()
        private set
    var playback: PlaybackState = PlaybackState()
        private set
    var queue: QueueState = QueueState()
        private set

    private val liked = LinkedHashMap<String, Track>()
    private val recentlyPlayed = LinkedHashMap<String, Track>()
    private val playlists = LinkedHashMap<Long, MoodVault>()
    private var nextPlaylistId: Long = 1L
    private var featured: List<Track> = FeaturedCatalog.tracks

    fun snapshot(): VibeVaultSnapshot = VibeVaultSnapshot(
        selectedTab = selectedTab,
        playerDisplayMode = playerDisplayMode,
        discovery = discovery,
        search = search,
        playback = playback,
        queue = queue,
        likedTracks = liked.values.toList(),
        playlists = playlistSummaries(),
        featuredTracks = featured
    )

    fun selectTab(index: Int) {
        selectedTab = index.coerceIn(0, 2)
    }

    fun setFeatured(tracks: List<Track>) {
        featured = tracks.ifEmpty { FeaturedCatalog.tracks }
        rebuildDiscovery()
    }

    fun setDiscoveryLoading(loading: Boolean, error: String? = null) {
        discovery = discovery.copy(isLoading = loading, error = error)
    }

    fun applyTrending(tracks: List<Track>) {
        featured = tracks.ifEmpty { featured }
        rebuildDiscovery(trending = tracks)
    }

    fun setSearchQuery(query: String) {
        search = search.copy(query = query, error = null)
        if (query.isBlank()) {
            search = search.copy(results = emptyList(), suggestions = suggestionPool(), isLoading = false)
        } else {
            search = search.copy(suggestions = suggestionsFor(query))
        }
    }

    fun setSearchFilter(filter: SearchFilter) {
        search = search.copy(activeFilter = filter)
        val filtered = filterTracks(search.results, filter)
        search = search.copy(results = filtered)
    }

    fun setSearchLoading(loading: Boolean) {
        search = search.copy(isLoading = loading, error = if (loading) null else search.error)
    }

    fun applySearchResults(results: List<Track>, error: String? = null) {
        search = search.copy(
            results = filterTracks(results, search.activeFilter),
            isLoading = false,
            error = error
        )
    }

    fun searchLocal(query: String): List<Track> {
        val vaultHits = (liked.values + recentlyPlayed.values + playlists.values.flatMap { it.tracks })
            .distinctBy { it.id }
            .filter { matches(it, query) }
        val featuredHits = FeaturedCatalog.search(query)
        return (vaultHits + featuredHits).distinctBy { it.id }
    }

    fun play(track: Track, contextQueue: List<Track> = listOf(track)) {
        val items = contextQueue.ifEmpty { listOf(track) }.distinctBy { it.id }
        val index = items.indexOfFirst { it.id == track.id }.let { if (it < 0) 0 else it }
        queue = QueueState(items = items, currentIndex = index)
        val playing = items[index]
        playback = playback.copy(
            currentTrack = playing,
            isPlaying = true,
            isBuffering = true,
            positionMs = 0L,
            durationMs = playing.durationMs,
            playbackMode = PlaybackMode.VIDEO,
            hasVideoTrack = playing.hasVideo,
            errorMessage = null
        )
        playerDisplayMode = PlayerDisplayModeTransitions.onTrackSelected()
        rememberPlayed(playing)
        rebuildDiscovery()
    }

    fun togglePlayPause() {
        if (playback.currentTrack == null) return
        playback = playback.copy(isPlaying = !playback.isPlaying, isBuffering = false)
    }

    fun setPlaying(playing: Boolean) {
        if (playback.currentTrack == null) return
        playback = playback.copy(isPlaying = playing)
    }

    fun setBuffering(buffering: Boolean) {
        playback = playback.copy(isBuffering = buffering)
    }

    fun setProgress(positionMs: Long, durationMs: Long) {
        playback = playback.copy(
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            isBuffering = false
        )
    }

    fun setPlaybackError(message: String?) {
        playback = playback.copy(errorMessage = message, isBuffering = false, isPlaying = false)
    }

    fun skipNext() {
        val items = queue.items
        if (items.isEmpty()) return
        val nextIndex = when {
            playback.repeatMode == RepeatMode.ONE -> queue.currentIndex
            queue.currentIndex < items.lastIndex -> queue.currentIndex + 1
            playback.repeatMode == RepeatMode.ALL -> 0
            else -> return
        }
        play(items[nextIndex], items)
    }

    fun skipPrevious() {
        val items = queue.items
        if (items.isEmpty()) return
        if (playback.positionMs > 3_000L) {
            playback = playback.copy(positionMs = 0L)
            return
        }
        val prevIndex = when {
            queue.currentIndex > 0 -> queue.currentIndex - 1
            playback.repeatMode == RepeatMode.ALL -> items.lastIndex
            else -> 0
        }
        play(items[prevIndex], items)
    }

    fun cycleRepeat() {
        val next = when (playback.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        playback = playback.copy(repeatMode = next)
    }

    fun toggleShuffle() {
        val enabled = !playback.shuffleEnabled
        playback = playback.copy(shuffleEnabled = enabled)
        if (enabled && queue.items.size > 1) {
            val current = queue.currentTrack
            val shuffled = queue.items.shuffled()
            val index = current?.let { track -> shuffled.indexOfFirst { it.id == track.id } } ?: 0
            queue = QueueState(items = shuffled, currentIndex = index.coerceAtLeast(0))
        }
    }

    fun expandPlayer() {
        if (playback.currentTrack != null) {
            playerDisplayMode = PlayerDisplayModeTransitions.onExpandMini()
        }
    }

    fun collapsePlayer() {
        playerDisplayMode = PlayerDisplayModeTransitions.onCollapseNowPlaying()
    }

    fun enterFullScreen() {
        if (playback.currentTrack != null) {
            playerDisplayMode = PlayerDisplayModeTransitions.onEnterFullScreen()
        }
    }

    fun exitFullScreen() {
        playerDisplayMode = PlayerDisplayModeTransitions.onExitFullScreen()
    }

    fun onBack(): Boolean {
        val next = PlayerDisplayModeTransitions.onBack(playerDisplayMode) ?: return false
        playerDisplayMode = next
        return true
    }

    fun toggleLike(track: Track) {
        if (liked.containsKey(track.id)) {
            liked.remove(track.id)
        } else {
            liked[track.id] = track.copy(isLiked = true)
        }
        refreshLikedFlags()
        rebuildDiscovery()
    }

    fun isLiked(trackId: String): Boolean = liked.containsKey(trackId)

    fun createPlaylist(rawName: String): String? {
        return when (val result = PlaylistQueueCoordinator.validatePlaylistName(rawName)) {
            is PlaylistQueueCoordinator.ValidationResult.Invalid -> result.reason
            is PlaylistQueueCoordinator.ValidationResult.Valid -> {
                val id = nextPlaylistId++
                playlists[id] = MoodVault(
                    id = id,
                    name = result.sanitizedName,
                    tracks = emptyList(),
                    updatedAt = clock()
                )
                null
            }
        }
    }

    fun deletePlaylist(id: Long) {
        playlists.remove(id)
        rebuildDiscovery()
    }

    fun addTrackToPlaylist(playlistId: Long, track: Track): Boolean {
        val vault = playlists[playlistId] ?: return false
        val incoming = PlaylistQueueCoordinator.filterNewTracksForPlaylist(vault.tracks, listOf(track))
        if (incoming.isEmpty()) return false
        playlists[playlistId] = vault.copy(tracks = vault.tracks + incoming, updatedAt = clock())
        rebuildDiscovery()
        return true
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        val vault = playlists[playlistId] ?: return
        playlists[playlistId] = vault.copy(
            tracks = vault.tracks.filterNot { it.id == trackId },
            updatedAt = clock()
        )
        rebuildDiscovery()
    }

    fun playlistTracks(playlistId: Long): List<Track> = playlists[playlistId]?.tracks.orEmpty()

    fun playPlaylist(playlistId: Long) {
        val tracks = playlistTracks(playlistId)
        val first = tracks.firstOrNull() ?: return
        play(first, tracks)
    }

    fun exportLibraryJson(): String {
        val payload = LibraryPayload(
            liked = liked.values.toList(),
            recentlyPlayed = recentlyPlayed.values.toList(),
            playlists = playlists.values.toList(),
            nextPlaylistId = nextPlaylistId
        )
        return json.encodeToString(payload)
    }

    fun importLibraryJson(raw: String) {
        if (raw.isBlank()) return
        val payload = runCatching { json.decodeFromString<LibraryPayload>(raw) }.getOrNull() ?: return
        liked.clear()
        payload.liked.forEach { liked[it.id] = it.copy(isLiked = true) }
        recentlyPlayed.clear()
        payload.recentlyPlayed.forEach { recentlyPlayed[it.id] = it }
        playlists.clear()
        payload.playlists.forEach { playlists[it.id] = it }
        nextPlaylistId = payload.nextPlaylistId.coerceAtLeast((playlists.keys.maxOrNull() ?: 0L) + 1L)
        refreshLikedFlags()
        rebuildDiscovery()
    }

    init {
        rebuildDiscovery()
        search = search.copy(suggestions = suggestionPool())
    }

    private fun rebuildDiscovery(trending: List<Track> = featured) {
        val likedTracks = liked.values.toList()
        val recent = recentlyPlayed.values.toList().asReversed()
        val mixes = buildList {
            if (likedTracks.isNotEmpty()) {
                add(SmartMix("mix:your_vault", "Your Vault Mix", "Tracks you saved", likedTracks))
            }
            if (recent.isNotEmpty()) {
                add(SmartMix("mix:recent", "Recently Played", "Jump back in", recent.take(12)))
            }
            playlists.values.filter { it.tracks.size >= 2 }.forEach { vault ->
                add(SmartMix("mix:playlist_${vault.id}", vault.name, "${vault.tracks.size} tracks", vault.tracks))
            }
        }
        discovery = DiscoveryUiState(
            quickPicks = (likedTracks + recent + trending).distinctBy { it.id }.take(12),
            trendingMusic = trending,
            videoPicks = trending.filter { it.hasVideo }.take(12),
            recentlyPlayed = recent,
            smartMixes = mixes,
            isLoading = false,
            error = null
        )
    }

    private fun rememberPlayed(track: Track) {
        recentlyPlayed.remove(track.id)
        recentlyPlayed[track.id] = track.copy(
            playCount = track.playCount + 1,
            lastPlayedAt = clock(),
            isLiked = liked.containsKey(track.id)
        )
        while (recentlyPlayed.size > 40) {
            val oldest = recentlyPlayed.keys.first()
            recentlyPlayed.remove(oldest)
        }
    }

    private fun refreshLikedFlags() {
        fun Track.flagged() = copy(isLiked = liked.containsKey(id))
        val refreshedRecent = recentlyPlayed.mapValues { (_, track) -> track.flagged() }
        recentlyPlayed.clear()
        recentlyPlayed.putAll(refreshedRecent)
        queue = queue.copy(items = queue.items.map { it.flagged() })
        playback = playback.copy(currentTrack = playback.currentTrack?.flagged())
        search = search.copy(results = search.results.map { it.flagged() })
    }

    private fun playlistSummaries(): List<PlaylistSummary> = playlists.values.map { vault ->
        PlaylistSummary(
            id = vault.id,
            name = vault.name,
            description = vault.description,
            coverUrl = vault.tracks.firstOrNull()?.artworkUrl,
            trackCount = vault.tracks.size,
            updatedAt = vault.updatedAt
        )
    }

    private fun filterTracks(tracks: List<Track>, filter: SearchFilter): List<Track> = when (filter) {
        SearchFilter.ALL -> tracks
        SearchFilter.SONGS -> tracks.filter { it.durationMs == 0L || it.durationMs <= 12 * 60_000L }
        SearchFilter.VIDEOS -> tracks.filter { it.hasVideo }
        SearchFilter.ARTISTS -> tracks.distinctBy { it.artist.lowercase() }
    }

    private fun matches(track: Track, query: String): Boolean {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return false
        return track.title.lowercase().contains(needle) ||
            track.artist.lowercase().contains(needle) ||
            track.externalId.equals(needle, ignoreCase = true)
    }

    private fun suggestionPool(): List<String> =
        (liked.values + recentlyPlayed.values + featured)
            .flatMap { listOf(it.title, it.artist) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(8)

    private fun suggestionsFor(query: String): List<String> {
        val needle = query.trim().lowercase()
        return suggestionPool().filter { it.lowercase().contains(needle) }.take(8)
    }
}

data class VibeVaultSnapshot(
    val selectedTab: Int,
    val playerDisplayMode: PlayerDisplayMode,
    val discovery: DiscoveryUiState,
    val search: SearchUiState,
    val playback: PlaybackState,
    val queue: QueueState,
    val likedTracks: List<Track>,
    val playlists: List<PlaylistSummary>,
    val featuredTracks: List<Track>
)

@Serializable
private data class MoodVault(
    val id: Long,
    val name: String,
    val description: String = "",
    val tracks: List<Track> = emptyList(),
    val updatedAt: Long = 0L
)

@Serializable
private data class LibraryPayload(
    val liked: List<Track> = emptyList(),
    val recentlyPlayed: List<Track> = emptyList(),
    val playlists: List<MoodVault> = emptyList(),
    val nextPlaylistId: Long = 1L
)
