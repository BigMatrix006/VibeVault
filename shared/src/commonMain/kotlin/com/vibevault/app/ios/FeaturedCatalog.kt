package com.vibevault.app.ios

import com.vibevault.app.core.model.Track

/**
 * Official YouTube music videos used for Home discovery when a Data API key is not configured.
 * Every entry is a real public video ID with its published title and channel.
 */
object FeaturedCatalog {
    val tracks: List<Track> = listOf(
        Track.youtube("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", 213_000L, genre = "Pop"),
        Track.youtube("kJQP7kiw5Fk", "Despacito", "Luis Fonsi ft. Daddy Yankee", 282_000L, genre = "Pop"),
        Track.youtube("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen Official", 359_000L, genre = "Rock"),
        Track.youtube("9bZkp7q19f0", "Gangnam Style", "officialpsy", 252_000L, genre = "Pop"),
        Track.youtube("OPf0YbXqDm0", "Uptown Funk", "Mark Ronson ft. Bruno Mars", 270_000L, genre = "Pop"),
        Track.youtube("JGwWNGJdvx8", "Shape of You", "Ed Sheeran", 263_000L, genre = "Pop"),
        Track.youtube("hT_nvWreIhg", "Counting Stars", "OneRepublic", 257_000L, genre = "Pop"),
        Track.youtube("CevxZvSJLk8", "Roar", "Katy Perry", 269_000L, genre = "Pop"),
        Track.youtube("YQHsXMglC9A", "Hello", "Adele", 367_000L, genre = "Pop"),
        Track.youtube("60ItHLz5WEA", "Faded", "Alan Walker", 212_000L, genre = "Electronic"),
        Track.youtube("RgKAFK5djSk", "See You Again", "Wiz Khalifa ft. Charlie Puth", 229_000L, genre = "Hip Hop"),
        Track.youtube("lp-EO5I60KA", "Thinking Out Loud", "Ed Sheeran", 281_000L, genre = "Pop")
    )

    fun search(query: String): List<Track> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return tracks
        return tracks.filter { track ->
            track.title.lowercase().contains(needle) ||
                track.artist.lowercase().contains(needle) ||
                (track.genre?.lowercase()?.contains(needle) == true) ||
                track.externalId.equals(needle, ignoreCase = true)
        }
    }
}
