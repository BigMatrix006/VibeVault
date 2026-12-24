package com.vibevault.app.core.discovery

import com.vibevault.app.core.model.Track

/**
 * Reorders tracks so consecutive songs avoid the same artist, preferring a two-artist gap
 * when alternatives exist. Shared by Similar Vibes and Smart Mix generation.
 */
object ArtistDiversifier {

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
}
