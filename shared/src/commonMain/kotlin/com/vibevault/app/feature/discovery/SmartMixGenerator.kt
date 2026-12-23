package com.vibevault.app.feature.discovery

import com.vibevault.app.core.model.DiscoveryUiState
import com.vibevault.app.core.model.SmartMix
import com.vibevault.app.core.model.Track

/**
 * Generates dynamic, Spotify-grade Mood & Vibe Vault mixes strictly from
 * official YouTube music/video tracks and Room listening history.
 */
object SmartMixGenerator {

    private const val MAX_GENRE_MOOD_VAULTS = 2
    private const val MIN_TRACKS_FOR_GENRE_VAULT = 3

    fun buildDiscoveryState(
        likedTracks: List<Track>,
        recentlyPlayed: List<Track>,
        mostPlayed: List<Track>,
        trendingMusic: List<Track>,
        youtubeVideoPicks: List<Track> = emptyList(),
        isLoading: Boolean = false,
        error: String? = null
    ): DiscoveryUiState {
        val quickPicks = buildQuickPicks(likedTracks, recentlyPlayed, trendingMusic, youtubeVideoPicks)
        val videoPicks = buildVideoPicks(youtubeVideoPicks, trendingMusic, likedTracks, recentlyPlayed)
        val smartMixes = generateSmartMixes(
            likedTracks = likedTracks,
            recentlyPlayed = recentlyPlayed,
            mostPlayed = mostPlayed,
            trendingMusic = trendingMusic,
            youtubeVideoPicks = videoPicks
        )
        return DiscoveryUiState(
            quickPicks = quickPicks,
            trendingMusic = trendingMusic,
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
        trendingMusic: List<Track>,
        youtubeVideoPicks: List<Track> = emptyList()
    ): List<SmartMix> {
        val mixes = mutableListOf<SmartMix>()

        // 1. Your Vault Mix: personalized blend of Vaulted Vibes, recents, and trending YouTube picks
        val dailyPool = diversifyArtists(
            deduplicateById(
                likedTracks.take(8) +
                    recentlyPlayed.take(8) +
                    trendingMusic.take(12) +
                    youtubeVideoPicks.take(8)
            )
        ).take(20)
        if (dailyPool.isNotEmpty()) {
            mixes += SmartMix(
                id = "mix:your_vault",
                title = "Your Vault Mix",
                subtitle = "Your Vaulted Vibes blended with fresh YouTube picks",
                tracks = dailyPool
            )
        }

        // 2. Vaulted Heavy Rotation: top replayed tracks sorted by playCount then recency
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

        // 3. Video Vault Spotlight: curated music videos to watch right inside your Vault
        val videoPool = diversifyArtists(
            deduplicateById(
                (youtubeVideoPicks + trendingMusic + likedTracks + recentlyPlayed).filter { it.hasVideo }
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

        // 4. Fresh Vault Discovery: trending tracks the user hasn't played yet
        val playedIds = (likedTracks + recentlyPlayed + mostPlayed).mapTo(HashSet()) { it.id }
        val freshDiscoveries = diversifyArtists(
            deduplicateById(trendingMusic.filter { it.id !in playedIds })
        ).take(20)
        if (freshDiscoveries.isNotEmpty()) {
            mixes += SmartMix(
                id = "mix:fresh_discoveries",
                title = "Fresh YouTube Discoveries",
                subtitle = "New music videos you haven't vaulted yet",
                tracks = freshDiscoveries
            )
        }

        // 5. Top Genre Mood Vaults: up to 2 auto-curated Mood Vaults from most frequent genres (>= 3 tracks each)
        val catalog = deduplicateById(likedTracks + recentlyPlayed + mostPlayed + trendingMusic + youtubeVideoPicks)
        val topGenres = catalog
            .mapNotNull { track -> track.genre?.trim()?.takeIf { it.isNotEmpty() }?.let { it to track } }
            .groupBy({ it.first.lowercase() }, { it.second })
            .entries
            .filter { it.value.size >= MIN_TRACKS_FOR_GENRE_VAULT }
            .sortedWith(compareByDescending<Map.Entry<String, List<Track>>> { it.value.size }.thenBy { it.key })
            .take(MAX_GENRE_MOOD_VAULTS)

        for (genreEntry in topGenres) {
            val displayGenre = genreEntry.value.first().genre!!.trim()
            val sanitizedKey = genreEntry.key.replace(Regex("[^a-z0-9]+"), "_").trim('_')
            mixes += SmartMix(
                id = "mix:genre_$sanitizedKey",
                title = "$displayGenre Mood Vault",
                subtitle = "Curated $displayGenre vibes for your Vault",
                tracks = diversifyArtists(genreEntry.value).take(20)
            )
        }

        return mixes
    }

    /**
     * Reorders tracks to avoid consecutive songs by the same artist (and prefers spacing beyond
     * the previous two artists when alternatives exist) so mixes never feel repetitive.
     */
    fun diversifyArtists(tracks: List<Track>): List<Track> {
        if (tracks.size <= 2) return tracks
        val remaining = tracks.toMutableList()
        val result = mutableListOf<Track>()
        while (remaining.isNotEmpty()) {
            val lastArtist = result.lastOrNull()?.artist?.trim()?.lowercase()
            val secondLastArtist = if (result.size >= 2) {
                result[result.size - 2].artist.trim().lowercase()
            } else {
                null
            }
            val wideSpacedIdx = remaining.indexOfFirst {
                val a = it.artist.trim().lowercase()
                a != lastArtist && a != secondLastArtist
            }
            val nextIdx = if (wideSpacedIdx >= 0) {
                wideSpacedIdx
            } else {
                remaining.indexOfFirst { it.artist.trim().lowercase() != lastArtist }
            }
            val chosenIdx = if (nextIdx >= 0) nextIdx else 0
            result += remaining.removeAt(chosenIdx)
        }
        return result
    }

    private fun buildQuickPicks(
        likedTracks: List<Track>,
        recentlyPlayed: List<Track>,
        trendingMusic: List<Track>,
        youtubeVideoPicks: List<Track>
    ): List<Track> {
        val merged = deduplicateById(
            likedTracks.take(4) +
                recentlyPlayed.take(4) +
                youtubeVideoPicks.take(4) +
                trendingMusic.take(8)
        )
        return diversifyArtists(merged).take(12)
    }

    private fun buildVideoPicks(
        youtubeVideoPicks: List<Track>,
        trendingMusic: List<Track>,
        likedTracks: List<Track>,
        recentlyPlayed: List<Track>
    ): List<Track> {
        val videos = deduplicateById(
            youtubeVideoPicks + trendingMusic + likedTracks + recentlyPlayed
        ).filter { it.hasVideo }
        return diversifyArtists(videos).take(15)
    }

    private fun deduplicateById(tracks: List<Track>): List<Track> {
        val seen = LinkedHashSet<String>(tracks.size)
        return tracks.filter { seen.add(it.id) }
    }
}
