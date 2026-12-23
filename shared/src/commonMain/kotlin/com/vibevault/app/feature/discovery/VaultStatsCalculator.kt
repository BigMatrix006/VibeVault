package com.vibevault.app.feature.discovery

import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.Track

/**
 * Real, zero-fake-data analytics aggregated strictly from persisted Room Vault tracks and playlists.
 */
data class ArtistVaultStat(
    val artist: String,
    val trackCount: Int,
    val totalPlays: Int,
    val totalDurationMs: Long
)

data class GenreVaultStat(
    val genre: String,
    val trackCount: Int
)

data class VaultStats(
    val totalVibes: Int = 0,
    val likedVibes: Int = 0,
    val playlistCount: Int = 0,
    val totalPlays: Int = 0,
    val totalDurationMs: Long = 0L,
    val topArtists: List<ArtistVaultStat> = emptyList(),
    val topGenres: List<GenreVaultStat> = emptyList()
)

object VaultStatsCalculator {

    /**
     * Computes real Vault statistics from Room-backed [vaultTracks] (e.g. liked + recently played +
     * playlist tracks) and [playlists]. Deduplicates tracks by canonical ID and never invents data.
     */
    fun compute(
        vaultTracks: List<Track>,
        playlists: List<PlaylistSummary> = emptyList(),
        topArtistLimit: Int = 5,
        topGenreLimit: Int = 5
    ): VaultStats {
        if (vaultTracks.isEmpty()) {
            return VaultStats(playlistCount = playlists.size)
        }

        val uniqueById = LinkedHashMap<String, Track>(vaultTracks.size)
        for (track in vaultTracks) {
            val existing = uniqueById[track.id]
            if (existing == null) {
                uniqueById[track.id] = track
            } else {
                uniqueById[track.id] = existing.copy(
                    isLiked = existing.isLiked || track.isLiked,
                    playCount = maxOf(existing.playCount, track.playCount),
                    durationMs = maxOf(existing.durationMs, track.durationMs),
                    genre = existing.genre ?: track.genre
                )
            }
        }

        val tracks = uniqueById.values.toList()
        val likedCount = tracks.count { it.isLiked }
        val totalPlays = tracks.sumOf { it.playCount.coerceAtLeast(0) }
        val totalDurationMs = tracks.sumOf { it.durationMs.coerceAtLeast(0L) }

        val topArtists = tracks
            .mapNotNull { t -> t.artist.trim().takeIf { it.isNotEmpty() }?.let { it to t } }
            .groupBy({ it.first.lowercase() }, { it.second })
            .values
            .map { group ->
                ArtistVaultStat(
                    artist = group.first().artist.trim(),
                    trackCount = group.size,
                    totalPlays = group.sumOf { it.playCount.coerceAtLeast(0) },
                    totalDurationMs = group.sumOf { it.durationMs.coerceAtLeast(0L) }
                )
            }
            .sortedWith(
                compareByDescending<ArtistVaultStat> { it.totalPlays }
                    .thenByDescending { it.trackCount }
                    .thenBy { it.artist.lowercase() }
            )
            .take(topArtistLimit.coerceAtLeast(0))

        val topGenres = tracks
            .mapNotNull { t -> t.genre?.trim()?.takeIf { it.isNotEmpty() }?.let { it to t } }
            .groupBy({ it.first.lowercase() }, { it.second })
            .values
            .map { group ->
                GenreVaultStat(
                    genre = group.first().genre!!.trim(),
                    trackCount = group.size
                )
            }
            .sortedWith(
                compareByDescending<GenreVaultStat> { it.trackCount }
                    .thenBy { it.genre.lowercase() }
            )
            .take(topGenreLimit.coerceAtLeast(0))

        return VaultStats(
            totalVibes = tracks.size,
            likedVibes = likedCount,
            playlistCount = playlists.size,
            totalPlays = totalPlays,
            totalDurationMs = totalDurationMs,
            topArtists = topArtists,
            topGenres = topGenres
        )
    }
}
