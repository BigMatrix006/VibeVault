package com.vibevault.app

import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.data.local.toEntity
import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.feature.search.SearchRankingEngine
import com.vibevault.app.testing.FakeYouTubeApi
import com.vibevault.app.testing.InMemoryVibeVaultDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * Repository tests using an in-memory DAO that mirrors the Room SQL semantics and a
 * scriptable fake YouTube Data API v3 served through an OkHttp interceptor.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OnlineMusicRepositoryTest {

    private lateinit var dao: InMemoryVibeVaultDao
    private lateinit var api: FakeYouTubeApi
    private lateinit var repo: OnlineMusicRepository

    private fun track(
        id: String,
        title: String = "Title " + id,
        artist: String = "Artist " + id,
        liked: Boolean = false,
        plays: Int = 0,
        lastPlayedAt: Long? = null
    ) = Track(
        id = "yt:" + id, source = TrackSource.YOUTUBE, externalId = id, title = title, artist = artist,
        isLiked = liked, playCount = plays, lastPlayedAt = lastPlayedAt
    )

    private fun buildRepo(apiKey: String = "TESTKEY") = OnlineMusicRepository(
        dao,
        YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(api).build(), apiKeyProvider = { apiKey })
    )

    @Before
    fun setUp() {
        dao = InMemoryVibeVaultDao()
        api = FakeYouTubeApi()
        repo = buildRepo()
    }

    // ---------- Search ----------

    @Test
    fun searchOnline_blankQueryReturnsEmptyWithoutNetwork() = runBlocking {
        for (q in listOf("", "   ", "\n\t")) {
            val r = repo.searchOnline(q)
            assertTrue(r.isSuccess)
            assertTrue(r.getOrThrow().isEmpty())
        }
        assertTrue(api.requestedUrls.isEmpty())
    }

    @Test
    fun searchOnline_shapesQueryPerFilter() = runBlocking {
        val expected = mapOf(
            SearchFilter.ALL to "daft punk",
            SearchFilter.SONGS to "daft punk official audio",
            SearchFilter.VIDEOS to "daft punk official music video",
            SearchFilter.ARTISTS to "daft punk topic"
        )
        for ((filter, q) in expected) {
            repo.searchOnline("  daft punk ", filter).getOrThrow()
            assertEquals(q, api.searchRequests().last().queryParameter("q"))
        }
        assertEquals(4, api.searchRequests().size)
    }

    @Test
    fun searchOnline_mapsResultsWithDurationsAndCanonicalIds() = runBlocking {
        api.searchItems = listOf(
            FakeYouTubeApi.FakeVideo("aaaaaaaaaaa", "One More Time", "Daft Punk", "PT5M20S"),
            FakeYouTubeApi.FakeVideo("bbbbbbbbbbb", "Around the World", "Daft Punk", "PT7M9S")
        )
        val out = repo.searchOnline("daft punk").getOrThrow()
        assertEquals(listOf("yt:aaaaaaaaaaa", "yt:bbbbbbbbbbb"), out.map { it.id })
        assertEquals(listOf(320_000L, 429_000L), out.map { it.durationMs })
        assertTrue(out.all { it.source == TrackSource.YOUTUBE && it.hasVideo })
    }

    @Test
    fun searchOnline_quotaAndServerErrorsSurfaceAsFailures() = runBlocking {
        for (code in listOf(403, 429, 500)) {
            api.searchStatus = code
            val r = repo.searchOnline("anything")
            assertTrue("HTTP " + code + " should fail", r.isFailure)
            assertTrue(r.exceptionOrNull()!!.message!!.contains("HTTP " + code))
        }
    }

    @Test
    fun searchOnline_networkFailureSurfacesAsFailureNotCrash() = runBlocking {
        api.networkFailure = IOException("offline")
        val r = repo.searchOnline("anything")
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull() is IOException)
    }

    @Test
    fun searchOnline_missingKeyFailsWithHelpfulMessage() = runBlocking {
        val noKey = buildRepo(apiKey = "")
        assertFalse(noKey.hasYouTubeApiKey())
        val r = noKey.searchOnline("song")
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("paste any YouTube link"))
        assertTrue(api.requestedUrls.isEmpty())
    }

    @Test
    fun searchOnline_pastedLinksResolveDirectlyWithoutApiKeyOrNetwork() = runBlocking {
        val noKey = buildRepo(apiKey = "")
        val id = "dQw4w9WgXcQ"
        val links = listOf(
            "https://www.youtube.com/watch?v=" + id,
            "https://youtu.be/" + id,
            "https://music.youtube.com/watch?v=" + id,
            "https://www.youtube.com/shorts/" + id,
            "https://www.youtube.com/embed/" + id
        )
        for (link in links) {
            val out = noKey.searchOnline(link).getOrThrow()
            assertEquals(link, 1, out.size)
            assertEquals("yt:" + id, out.single().id)
        }
        assertTrue("Pasted links must not consume API quota", api.requestedUrls.isEmpty())
    }

    @Test
    fun searchOnline_invalidLinkFallsThroughToApiSearch() = runBlocking {
        repo.searchOnline("https://example.com/not-youtube").getOrThrow()
        assertEquals(1, api.searchRequests().size)
    }

    @Test
    fun searchSavedTracksFts_findsVaultTracksAndSwallowsDaoErrors() = runBlocking {
        dao.upsertTrack(track("1", "Midnight City", "M83", plays = 3).toEntity())
        dao.upsertTrack(track("2", "Midnight Memories", "One Direction").toEntity())
        dao.upsertTrack(track("3", "Starboy", "The Weeknd").toEntity())

        val hits = repo.searchSavedTracksFts(SearchRankingEngine.buildSafeFtsQuery("midnight"))
        assertEquals(listOf("yt:1", "yt:2"), hits.map { it.id })
        assertEquals("midnight*", dao.ftsQueries.last())

        dao.ftsFailure = IllegalStateException("fts corrupt")
        assertTrue(repo.searchSavedTracksFts("midnight*").isEmpty())
    }

    // ---------- Trending ----------

    @Test
    fun getTrendingMusic_successMissingKeyAndFailure() = runBlocking {
        api.trendingItems = listOf(FakeYouTubeApi.FakeVideo("tttttttttt1", "Hit", "Star", "PT2M5S"))
        val ok = repo.getTrendingMusic(24).getOrThrow()
        assertEquals("yt:tttttttttt1", ok.single().id)
        assertEquals(125_000L, ok.single().durationMs)
        assertEquals("24", api.requestedUrls.last().queryParameter("maxResults"))

        val noKey = buildRepo(apiKey = " ")
        assertTrue(noKey.getTrendingMusic().isFailure)

        api.trendingStatus = 500
        assertTrue(repo.getTrendingMusic().isFailure)

        api.trendingStatus = 200
        api.networkFailure = IOException("offline")
        assertTrue(repo.getTrendingMusic().isFailure)
    }

    @Test
    fun trendingResults_doNotOverwriteVaultStateUntilPlayed() = runBlocking {
        dao.upsertTrack(track("tttttttttt1", "Hit", "Star", liked = true, plays = 9).toEntity())
        api.trendingItems = listOf(FakeYouTubeApi.FakeVideo("tttttttttt1", "Hit", "Star"))
        repo.getTrendingMusic().getOrThrow()
        val stored = dao.getTrackById("yt:tttttttttt1")!!
        assertTrue(stored.isLiked)
        assertEquals(9, stored.playCount)
    }

    // ---------- Likes ----------

    @Test
    fun toggleLike_insertsNewTrackThenFlipsExistingRow() = runBlocking {
        val t = track("1")
        assertTrue(repo.toggleLike(t))
        assertTrue(dao.getTrackById("yt:1")!!.isLiked)
        assertEquals(setOf("yt:1"), repo.observeLikedTrackIds().first())

        assertFalse(repo.toggleLike(t)) // argument still says isLiked=false, DB state wins
        assertFalse(dao.getTrackById("yt:1")!!.isLiked)
        assertTrue(repo.observeLikedTracks().first().isEmpty())
    }

    @Test
    fun toggleLike_respectsIncomingLikedFlagWhenTrackNotStored() = runBlocking {
        assertFalse(repo.toggleLike(track("9", liked = true)))
        assertFalse(dao.getTrackById("yt:9")!!.isLiked)
    }

    @Test
    fun toggleLike_preservesPlayCountAndMetadata() = runBlocking {
        dao.upsertTrack(track("1", "Keep", "Me", plays = 4, lastPlayedAt = 77L).toEntity())
        repo.toggleLike(track("1"))
        val stored = dao.getTrackById("yt:1")!!
        assertTrue(stored.isLiked)
        assertEquals(4, stored.playCount)
        assertEquals(77L, stored.lastPlayedAt)
        assertEquals("Keep", stored.title)
    }

    // ---------- Plays / history ----------

    @Test
    fun recordPlay_newTrackStartsAtOneAndExistingIncrements() = runBlocking {
        val t = track("1")
        repo.recordPlay(t)
        var stored = dao.getTrackById("yt:1")!!
        assertEquals(1, stored.playCount)
        assertNotNull(stored.lastPlayedAt)

        repo.recordPlay(t)
        repo.recordPlay(t)
        stored = dao.getTrackById("yt:1")!!
        assertEquals(3, stored.playCount)
        assertEquals(3, dao.history.size)
        assertTrue(dao.history.all { it.trackId == "yt:1" })
    }

    @Test
    fun recordPlay_doesNotResetLikedState() = runBlocking {
        repo.toggleLike(track("1"))
        repo.recordPlay(track("1"))
        assertTrue(dao.getTrackById("yt:1")!!.isLiked)
    }

    @Test
    fun observeRecentlyPlayedAndMostPlayed_followDaoOrderingAndLimits() = runBlocking {
        dao.upsertTrack(track("a", plays = 2, lastPlayedAt = 300L).toEntity())
        dao.upsertTrack(track("b", plays = 9, lastPlayedAt = 100L).toEntity())
        dao.upsertTrack(track("c", plays = 5, lastPlayedAt = 200L).toEntity())
        dao.upsertTrack(track("never", plays = 0).toEntity())

        assertEquals(listOf("yt:a", "yt:c", "yt:b"), repo.observeRecentlyPlayed().first().map { it.id })
        assertEquals(listOf("yt:a", "yt:c"), repo.observeRecentlyPlayed(2).first().map { it.id })
        assertEquals(listOf("yt:b", "yt:c", "yt:a"), repo.observeMostPlayed().first().map { it.id })
    }

    @Test
    fun saveDominantColor_updatesStoredTrackOnly() = runBlocking {
        repo.saveDominantColor("yt:missing", 0xFF112233.toInt())
        assertNull(dao.getTrackById("yt:missing"))
        dao.upsertTrack(track("1").toEntity())
        repo.saveDominantColor("yt:1", 0xFF112233.toInt())
        assertEquals(0xFF112233.toInt(), dao.getTrackById("yt:1")!!.dominantColorArgb)
    }

    // ---------- Playlists ----------

    @Test
    fun createPlaylist_trimsNameAndDescriptionAndAppearsInSummaries() = runBlocking {
        val id = repo.createPlaylist("  Night Drive  ", "  late vibes ")
        val summary = repo.observePlaylists().first().single()
        assertEquals(id, summary.id)
        assertEquals("Night Drive", summary.name)
        assertEquals("late vibes", summary.description)
        assertEquals(0, summary.trackCount)
    }

    @Test
    fun addTrackToPlaylist_appendsInOrderStoresTrackAndCounts() = runBlocking {
        val id = repo.createPlaylist("Mix")
        repo.addTrackToPlaylist(id, track("1"))
        repo.addTrackToPlaylist(id, track("2"))
        repo.addTrackToPlaylist(id, track("3"))
        assertEquals(listOf("yt:1", "yt:2", "yt:3"), repo.observePlaylistTracks(id).first().map { it.id })
        assertEquals(listOf(0, 1, 2), dao.playlistRefs(id).map { it.position })
        assertEquals(3, repo.observePlaylists().first().single().trackCount)
        assertNotNull(dao.getTrackById("yt:2"))
    }

    @Test
    fun addTrackToPlaylist_doesNotOverwriteExistingVaultMetadata() = runBlocking {
        dao.upsertTrack(track("1", "Stored", "Artist", liked = true, plays = 6).toEntity())
        val id = repo.createPlaylist("Mix")
        repo.addTrackToPlaylist(id, track("1", "Fresh copy", "Artist"))
        val stored = dao.getTrackById("yt:1")!!
        assertEquals("Stored", stored.title)
        assertTrue(stored.isLiked)
        assertEquals(6, stored.playCount)
    }

    @Test
    fun addTrackToPlaylist_duplicateAddKeepsSingleEntryButMovesItToEnd() = runBlocking {
        val id = repo.createPlaylist("Mix")
        repo.addTrackToPlaylist(id, track("1"))
        repo.addTrackToPlaylist(id, track("2"))
        repo.addTrackToPlaylist(id, track("1"))
        val ids = repo.observePlaylistTracks(id).first().map { it.id }
        assertEquals("Duplicate adds must never create two rows", 2, ids.size)
        assertEquals(listOf("yt:2", "yt:1"), ids)
    }

    @Test
    fun removeTrackFromPlaylist_removesOnlyThatEntryAndKeepsTrackInVault() = runBlocking {
        val id = repo.createPlaylist("Mix")
        val other = repo.createPlaylist("Other")
        repo.addTrackToPlaylist(id, track("1"))
        repo.addTrackToPlaylist(id, track("2"))
        repo.addTrackToPlaylist(other, track("1"))

        repo.removeTrackFromPlaylist(id, "yt:1")
        assertEquals(listOf("yt:2"), repo.observePlaylistTracks(id).first().map { it.id })
        assertEquals(listOf("yt:1"), repo.observePlaylistTracks(other).first().map { it.id })
        assertNotNull(dao.getTrackById("yt:1"))

        repo.addTrackToPlaylist(id, track("3"))
        assertEquals("Positions continue after removals without collision", listOf("yt:2", "yt:3"),
            repo.observePlaylistTracks(id).first().map { it.id })
    }

    @Test
    fun deletePlaylist_removesPlaylistAndItsEntriesOnly() = runBlocking {
        val a = repo.createPlaylist("A")
        val b = repo.createPlaylist("B")
        repo.addTrackToPlaylist(a, track("1"))
        repo.addTrackToPlaylist(b, track("1"))
        repo.deletePlaylist(a)
        assertEquals(listOf(b), repo.observePlaylists().first().map { it.id })
        assertTrue(dao.playlistRefs(a).isEmpty())
        assertEquals(1, dao.playlistRefs(b).size)
        assertNotNull(dao.getTrackById("yt:1"))
    }

    @Test
    fun playlistMutations_touchUpdatedAt() = runBlocking {
        // Deterministic: no wall-clock sleeps. touchPlaylist stamps updatedAt, so it must never go
        // backwards across mutations and must stay at or after the playlist creation timestamp.
        val id = repo.createPlaylist("A")
        val created = dao.playlistSnapshot()[id]!!.updatedAt
        repo.addTrackToPlaylist(id, track("1"))
        val afterAdd = dao.playlistSnapshot()[id]!!.updatedAt
        assertTrue(afterAdd >= created)
        assertEquals(listOf("yt:1"), repo.observePlaylistTracks(id).first().map { it.id })
        repo.removeTrackFromPlaylist(id, "yt:1")
        val afterRemove = dao.playlistSnapshot()[id]!!.updatedAt
        assertTrue(afterRemove >= afterAdd)
        assertTrue(repo.observePlaylistTracks(id).first().isEmpty())
    }

    // ---------- Queue persistence ----------

    @Test
    fun saveQueue_persistsOrderAndRoundTrips() = runBlocking {
        repo.saveQueue(listOf(track("3"), track("1"), track("2")))
        assertEquals(listOf("yt:3", "yt:1", "yt:2"), repo.getSavedQueueOnce().map { it.id })
        assertEquals(listOf("yt:3", "yt:1", "yt:2"), repo.observeQueueTracks().first().map { it.id })
    }

    @Test
    fun saveQueue_replacingWithShorterQueueDropsOldTailAndEmptyClears() = runBlocking {
        repo.saveQueue(listOf(track("1"), track("2"), track("3")))
        repo.saveQueue(listOf(track("3"), track("2")))
        assertEquals(listOf("yt:3", "yt:2"), repo.getSavedQueueOnce().map { it.id })
        repo.saveQueue(emptyList())
        assertTrue(repo.getSavedQueueOnce().isEmpty())
    }

    @Test
    fun saveQueue_doesNotOverwriteExistingVaultRows() = runBlocking {
        dao.upsertTrack(track("1", "Vault title", "A", liked = true, plays = 8).toEntity())
        repo.saveQueue(listOf(track("1", "Queue copy", "A")))
        val stored = dao.getTrackById("yt:1")!!
        assertEquals("Vault title", stored.title)
        assertTrue(stored.isLiked)
        assertEquals(8, stored.playCount)
    }

    @Test
    fun savedQueue_isRestoredByFreshPlaybackController() = runBlocking {
        repo.saveQueue(listOf(track("2"), track("1")))
        kotlinx.coroutines.Dispatchers.setMain(kotlinx.coroutines.test.UnconfinedTestDispatcher())
        try {
            val controller = com.vibevault.app.core.playback.PlaybackController(repo)
            assertEquals(listOf("yt:2", "yt:1"), controller.queueState.value.items.map { it.id })
            assertEquals(0, controller.queueState.value.currentIndex)
            assertNull("Restoring the queue must not auto-play", controller.playbackState.value.currentTrack)
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }
}
