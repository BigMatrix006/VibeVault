package com.vibevault.app

import com.vibevault.app.core.model.QueueState
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.network.YouTubeDataApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreContractsTest {

    @Test
    fun canonicalTrackIds_arePrefixedBySource() {
        assertEquals("yt:abc123", Track.canonicalId(TrackSource.YOUTUBE, "abc123"))
        assertEquals("audius:999", Track.canonicalId(TrackSource.AUDIUS, "999"))
    }

    @Test
    fun youtubeIso8601Duration_parsesCorrectly() {
        assertEquals(213_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT3M33S"))
        assertEquals(3_661_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT1H1M1S"))
        assertEquals(45_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT45S"))
        assertEquals(0L, YouTubeDataApiClient.parseIso8601DurationMs("INVALID"))
    }

    @Test
    fun queueState_navigationFlags() {
        val t1 = Track("yt:1", TrackSource.YOUTUBE, "1", "Song 1", "Artist")
        val t2 = Track("audius:2", TrackSource.AUDIUS, "2", "Song 2", "Artist")
        val q = QueueState(items = listOf(t1, t2), currentIndex = 0)
        assertTrue(q.hasNext)
        assertFalse(q.hasPrevious)
        assertEquals(t1, q.currentTrack)
    }

    @Test
    fun youtubeUrlExtraction_supportsStandardShortAndMusicLinks() {
        assertEquals("dQw4w9WgXcQ", YouTubeDataApiClient.extractVideoIdFromUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeDataApiClient.extractVideoIdFromUrl("https://youtu.be/dQw4w9WgXcQ?si=test"))
        assertEquals("dQw4w9WgXcQ", YouTubeDataApiClient.extractVideoIdFromUrl("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RD"))
        assertEquals("dQw4w9WgXcQ", YouTubeDataApiClient.extractVideoIdFromUrl("https://youtube.com/shorts/dQw4w9WgXcQ"))
        val direct = YouTubeDataApiClient.directTrackFromUrl("https://youtu.be/dQw4w9WgXcQ")
        assertEquals("yt:dQw4w9WgXcQ", direct?.id)
        assertEquals(TrackSource.YOUTUBE, direct?.source)
    }
}
