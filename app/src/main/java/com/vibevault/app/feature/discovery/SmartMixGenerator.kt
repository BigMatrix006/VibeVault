package com.vibevault.app.feature.discovery

import com.vibevault.app.core.model.DiscoveryUiState
import com.vibevault.app.core.model.SmartMix
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource

/**
 * Generates dynamic, Spotify-grade smart mixes and discovery shelves
 * strictly from online YouTube + Audius tracks and Room listening history.
 */
object SmartMixGenerator {

    fun buildDiscoveryState(
        likedTracks: List<Track>,
        recentlyPlayed: List<Track>,
        mostPlayed: List<Track>,
        trendingAudius: List<Track>,
        youtubeVideoPicks: List<Track> = emptyList(),
        isLoading: Boolean = false,
        error: String? = null
    ): DiscoveryUiState {
        val quickPicks = buildQuickPicks(likedTracks, recentlyPlayed, trendingAudius, youtubeVideoPicks)
        val videoPicks = buildVideoPicks(youtubeVideoPicks, likedTracks, recentlyPlayed)
        val smartMixes = generateSmartMixes(
            likedTracks = likedTracks,
            recentlyPlayed = recentlyPlayed,
            mostPlayed = mostPlayed,
            trendingAudius = trendingAudius,
            youtubeVideoPicks = videoPicks
        )
        return DiscoveryUiState(
            quickPicks = quickPicks,
            trendingAudius = trendingAudius,
            videoPicks = videoPicks,
            recentlyPlayed = recentlyPlayed.take(20),
            smartMixes = smartMixes,
            isLoading = isLoading,
            error = error
        )
    }

    fun generateSmartMixes(
        likedTracks: List<Track>,
        recentlyPlayed: List<Track>,
        mostPlayed: List<Track>,
        trendingAudius: List<Track>,
        youtubeVideoPicks: List<Track> = emptyList()
    ): List<SmartMix> {
        val mixes = mutableListOf<SmartMix>()

        // 1. Daily Vibe Mix: balanced blend of likes, recents, and trending with artist diversity
        val dailyPool = diversifyArtists(
            deduplicateById(likedTracks.take(8) + recentlyPlayed.take(8) + trendingAudius.take(12) + youtubeVideoPicks.take(8))
        ).take(20)
        if (dailyPool.isNotEmpty()) {
            mixes += SmartMix(
                id = "mix:daily_vibe",
                title = "Your Vault Mix",
                subtitle = "Your Vaulted Vibes blended with fresh discoveries",
                tracks = dailyPool
            )
        }

        // 2. Heavy Rotation: top played tracks sorted by playCount then recency
        val heavyRotation = mostPlayed
            .filter { it.playCount > 0 }
            .sortedWith(compareByDescending<Track> { it.playCount }.thenByDescending { it.lastPlayedAt ?: 0L })
            .take(20)
        if (heavyRotation.isNotEmpty()) {
            mixes += SmartMix(
                id = "mix:heavy_rotation",
                title = "Vaulted Heavy Rotation",
                subtitle = "The vibes you treasure and replay most",
                tracks = heavyRotation
            )
        }

        // 3. Audius Background Mix: 100% Audius tracks for uninterrupted background + EQ listening
        val audiusPool = diversifyArtists(
            deduplicateById(
                (likedTracks + recentlyPlayed + trendingAudius).filter { it.source == TrackSource.AUDIUS }
            )
        ).take(25)
        if (audiusPool.isNotEmpty()) {
            mixes += SmartMix(
                id = "mix:audius_background",
                title = "Endless Audio Vault",
                subtitle = "Background-ready Audius vibes with live EQ",
                tracks = audiusPool
            )
        }

        // 4. Music Video Spotlight: YouTube visual picks
        val videoPool = diversifyArtists(
            deduplicateById(
                (youtubeVideoPicks + likedTracks + recentlyPlayed).filter {
                    it.source == TrackSource.YOUTUBE && it.hasVideo
                }
            )
        ).take(20)
        if (videoPool.isNotEmpty()) {
            mixes += SmartMix(
                id = "mix:video_spotlight",
                title = "Video Vault Spotlight",
                subtitle = "Treasured music videos right inside your Vault",
                tracks = videoPool
            )
        }

        // 5. Top Genre Radio: auto-built from most frequent genre across catalog
        val catalog = deduplicateById(likedTracks + recentlyPlayed + mostPlayed + trendingAudius + youtubeVideoPicks)
        val topGenreEntry = catalog
            .mapNotNull { track -> track.genre?.trim()?.takeIf { it.isNotEmpty() }?.let { it to track } }
            .groupBy({ it.first.lowercase() }, { it.second })
            .maxByOrNull { it.value.size }

        if (topGenreEntry != null && topGenreEntry.value.size >= 3) {
            val displayGenre = topGenreEntry.value.first().genre!!.trim()
            mixes += SmartMix(
                id = "mix:genre_${topGenreEntry.key.replace(Regex("[^a-z0-9]+"), "_")}",
                title = "$displayGenre Mood Vault",
                subtitle = "Curated $displayGenre vibes for your Vault",
                tracks = diversifyArtists(topGenreEntry.value).take(20)
            )
        }

        return mixes
    }

    /**
     * Reorders tracks to avoid consecutive songs by the same artist whenever alternatives exist.
     */
    fun diversifyArtists(tracks: List<Track>): List<Track> {
        if (tracks.size <= 2) return tracks
        val remaining = tracks.toMutableList()
        val result = mutableListOf<Track>()
        while (remaining.isNotEmpty()) {
            val lastArtist = result.lastOrNull()?.artist?.trim()?.lowercase()
            val nextIdx = remaining.indexOfFirst { it.artist.trim().lowercase() != lastArtist }
            val chosenIdx = if (nextIdx >= 0) nextIdx else 0
            result += remaining.removeAt(chosenIdx)
        }
        return result
    }

    private fun buildQuickPicks(
        likedTracks: List<Track>,
        recentlyPlayed: List<Track>,
        trendingAudius: List<Track>,
        youtubeVideoPicks: List<Track>
    ): List<Track> {
        val merged = deduplicateById(
            likedTracks.take(4) +
                recentlyPlayed.take(4) +
                youtubeVideoPicks.take(4) +
                trendingAudius.take(8)
        )
        return diversifyArtists(merged).take(12)
    }

    private fun buildVideoPicks(
        youtubeVideoPicks: List<Track>,
        likedTracks: List<Track>,
        recentlyPlayed: List<Track>
    ): List<Track> {
        val videos = deduplicateById(
            youtubeVideoPicks +
                likedTracks.filter { it.source == TrackSource.YOUTUBE } +
                recentlyPlayed.filter { it.source == TrackSource.YOUTUBE }
        ).filter { it.source == TrackSource.YOUTUBE && it.hasVideo }
        return diversifyArtists(videos).take(15)
    }

    private fun deduplicateById(tracks: List<Track>): List<Track> {
        val seen = LinkedHashSet<String>(tracks.size)
        return tracks.filter { seen.add(it.id) }
    }
}
