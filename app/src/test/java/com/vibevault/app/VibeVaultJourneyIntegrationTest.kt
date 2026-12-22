package com.vibevault.app

import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.BooleanProvider
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.YouTubePlayerListener
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.data.local.toEntity
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.playback.PlaybackController
import com.vibevault.app.feature.discovery.SmartMixGenerator
import com.vibevault.app.feature.playlists.PlaylistQueueCoordinator
import com.vibevault.app.feature.search.SearchCache
import com.vibevault.app.feature.search.SearchRankingEngine
import com.vibevault.app.testing.FakeYouTubeApi
import com.vibevault.app.testing.InMemoryVibeVaultDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * End-to-end journeys wiring the real repository, playback controller, playlist coordinator,
 * smart-mix generator, search ranking and search cache together, mirroring the orchestration
 * that VibeVaultApp performs for search (cache -> repository -> rank with liked Vault tracks).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VibeVaultJourneyIntegrationTest {

    private lateinit var dao: InMemoryVibeVaultDao
    private lateinit var api: FakeYouTubeApi
    private lateinit var repo: OnlineMusicRepository
    private lateinit var controller: PlaybackController
    private lateinit var player: JourneyPlayer
    private val cache = SearchCache()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        dao = InMemoryVibeVaultDao()
        api = FakeYouTubeApi()
        repo = OnlineMusicRepository(dao, YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(api).build(), apiKeyProvider = { "K" }))
        controller = PlaybackController(repo)
        player = JourneyPlayer()
        controller.youtubeBridge.listener.onReady(player)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Mirrors VibeVaultApp's unified search effect. Returns ranked results and the error message, if any. */
    private suspend fun unifiedSearch(query: String, filter: SearchFilter): Pair<List<Track>, String?> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList<Track>() to null
        cache.get(q, filter)?.let { return it to null }
        val result = repo.searchOnline(q, filter)
        val liked = repo.observeLikedTracks().first()
        val ranked = SearchRankingEngine.rankAndFilter(q, filter, result.getOrNull().orEmpty(), liked)
        val error = result.exceptionOrNull()?.message
        if (error == null) cache.put(q, filter, ranked)
        return ranked to error
    }

    private fun state(s: PlayerConstants.PlayerState) = controller.youtubeBridge.listener.onStateChange(player, s)

    @Test
    fun journey_searchPlayLikePlaylistReorderShuffleRepeatAndSmartMixes() = runBlocking {
        api.searchItems = listOf(
            FakeYouTubeApi.FakeVideo("aaaaaaaaaa1", "Midnight City (Official Video)", "M83", "PT4M3S"),
            FakeYouTubeApi.FakeVideo("aaaaaaaaaa2", "Midnight City", "M83", "PT4M3S"),
            FakeYouTubeApi.FakeVideo("aaaaaaaaaa3", "Midnight", "Coldplay", "PT4M54S"),
            FakeYouTubeApi.FakeVideo("aaaaaaaaaa4", "Outro", "M83", "PT4M20S")
        )

        // 1. Search (cache miss -> API -> ranked), exact title first.
        val (results, error) = unifiedSearch("Midnight City", SearchFilter.ALL)
        assertNull(error)
        assertEquals("yt:aaaaaaaaaa2", results.first().id)
        assertEquals(4, results.size)
        val callsAfterMiss = api.searchRequests().size

        // 2. Same search again is served from cache without another API call (case/space-insensitive).
        val (cached, _) = unifiedSearch("  midnight city ", SearchFilter.ALL)
        assertEquals(results, cached)
        assertEquals(callsAfterMiss, api.searchRequests().size)

        // 3. Play a result with the result list as queue.
        val chosen = results.first()
        controller.playTrack(chosen, results)
        assertEquals(chosen.externalId, player.loaded.last())
        state(PlayerConstants.PlayerState.PLAYING)
        assertTrue(controller.playbackState.value.isPlaying)
        assertEquals(1, dao.getTrackById(chosen.id)!!.playCount)

        // 4. Like the playing track; liked state syncs into playback + queue.
        assertTrue(repo.toggleLike(chosen))
        assertTrue(controller.playbackState.value.currentTrack!!.isLiked)
        assertTrue(controller.queueState.value.items.first { it.id == chosen.id }.isLiked)

        // 5. Add three tracks to a validated custom playlist.
        val name = PlaylistQueueCoordinator.validatePlaylistName("  Night   Drive ")
        assertTrue(name is PlaylistQueueCoordinator.ValidationResult.Valid)
        val playlistId = repo.createPlaylist((name as PlaylistQueueCoordinator.ValidationResult.Valid).sanitizedName)
        val toAdd = PlaylistQueueCoordinator.filterNewTracksForPlaylist(emptyList(), results.take(3) + results[0])
        assertEquals(3, toAdd.size)
        toAdd.forEach { repo.addTrackToPlaylist(playlistId, it) }
        var playlistTracks = repo.observePlaylistTracks(playlistId).first()
        assertEquals(3, playlistTracks.size)
        val summary = repo.observePlaylists().first().single()
        assertEquals("Night Drive", summary.name)
        assertEquals(3, summary.trackCount)

        // 6. Reorder playlist (domain reorder; persistence of custom order is not implemented in the repository).
        playlistTracks = PlaylistQueueCoordinator.reorderTracks(playlistTracks, 2, 0)
        assertEquals(toAdd[2].id, playlistTracks.first().id)

        // 7. Play playlist with shuffle + repeat ALL and walk through every item once.
        controller.playTrack(playlistTracks.first(), playlistTracks)
        controller.toggleShuffle()
        controller.cycleRepeatMode()
        assertEquals(RepeatMode.ALL, controller.playbackState.value.repeatMode)
        val visited = mutableSetOf(controller.queueState.value.currentIndex)
        repeat(2) {
            state(PlayerConstants.PlayerState.ENDED)
            visited += controller.queueState.value.currentIndex
        }
        assertEquals(setOf(0, 1, 2), visited)

        // 8. Smart mixes & recently played reflect the listening session.
        val liked = repo.observeLikedTracks().first()
        val recent = repo.observeRecentlyPlayed().first()
        val most = repo.observeMostPlayed().first()
        assertEquals(listOf(chosen.id), liked.map { it.id })
        assertTrue(recent.isNotEmpty())
        assertTrue(recent.all { it.lastPlayedAt != null })
        assertTrue(most.all { it.playCount > 0 })

        api.trendingItems = listOf(
            FakeYouTubeApi.FakeVideo("tttttttttt1", "Fresh Hit", "Newcomer"),
            FakeYouTubeApi.FakeVideo(chosen.externalId, chosen.title, chosen.artist)
        )
        val trending = repo.getTrendingMusic(24).getOrThrow()
        val discovery = SmartMixGenerator.buildDiscoveryState(liked, recent, most, trending)
        val mixIds = discovery.smartMixes.map { it.id }
        assertTrue("mix:your_vault" in mixIds)
        assertTrue("mix:heavy_rotation" in mixIds)
        val fresh = discovery.smartMixes.first { it.id == "mix:fresh_discoveries" }
        assertEquals(listOf("yt:tttttttttt1"), fresh.tracks.map { it.id })
        assertEquals(chosen.id, discovery.smartMixes.first { it.id == "mix:heavy_rotation" }.tracks.first().id)
        assertEquals(recent, discovery.recentlyPlayed)

        // 9. Queue persisted for next launch.
        assertEquals(controller.queueState.value.items.map { it.id }, repo.getSavedQueueOnce().map { it.id })
    }

    @Test
    fun journey_errorRecoveryFromQuotaFailureToPlayerErrorAndResume() = runBlocking {
        // Vault already has a liked track that matches the query.
        val vaultTrack = Track("yt:vvvvvvvvvv1", com.vibevault.app.core.model.TrackSource.YOUTUBE, "vvvvvvvvvv1", "Levitating", "Dua Lipa", isLiked = true)
        dao.upsertTrack(vaultTrack.toEntity()) // already vaulted & liked

        // 1. Quota exceeded: error surfaced, but liked Vault matches still appear (graceful fallback).
        api.searchStatus = 403
        val (fallback, error) = unifiedSearch("Levitating", SearchFilter.ALL)
        assertNotNull(error)
        assertTrue(error!!.contains("HTTP 403"))
        assertEquals(listOf(vaultTrack.id), fallback.map { it.id })
        assertNull("Failed searches must not be cached", cache.get("Levitating", SearchFilter.ALL))

        // 2. Network failure behaves the same way.
        api.searchStatus = 200
        api.networkFailure = IOException("offline")
        val (offline, offlineError) = unifiedSearch("Levitating", SearchFilter.SONGS)
        assertNotNull(offlineError)
        assertEquals(listOf(vaultTrack.id), offline.map { it.id })
        api.networkFailure = null

        // 3. Recovery: API healthy again -> live results merged with Vault state.
        api.searchItems = listOf(
            FakeYouTubeApi.FakeVideo("vvvvvvvvvv1", "Levitating", "Dua Lipa"),
            FakeYouTubeApi.FakeVideo("vvvvvvvvvv2", "Levitating (Live)", "Dua Lipa"),
            FakeYouTubeApi.FakeVideo("vvvvvvvvvv3", "Levitating Remix", "Dua Lipa")
        )
        val (recovered, recoveredError) = unifiedSearch("Levitating", SearchFilter.ALL)
        assertNull(recoveredError)
        assertEquals(3, recovered.size)
        val merged = recovered.first { it.id == vaultTrack.id }
        assertTrue("Liked state from Vault is preserved in merged results", merged.isLiked)

        // 4. Play, then the player reports an error on a bad video.
        controller.playTrack(recovered[0], recovered)
        state(PlayerConstants.PlayerState.PLAYING)
        controller.youtubeBridge.listener.onError(player, PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER)
        assertNotNull(controller.playbackState.value.errorMessage)
        assertFalse(controller.playbackState.value.isPlaying)

        // 5. Skip to next track clears the error and loads the next video.
        val before = controller.queueState.value.currentIndex
        controller.skipNext()
        assertEquals(before + 1, controller.queueState.value.currentIndex)
        assertNull(controller.playbackState.value.errorMessage)
        assertEquals(controller.queueState.value.currentTrack!!.externalId, player.loaded.last())

        // 6. Clean playback resumes.
        state(PlayerConstants.PlayerState.BUFFERING)
        assertTrue(controller.playbackState.value.isBuffering)
        state(PlayerConstants.PlayerState.PLAYING)
        assertTrue(controller.playbackState.value.isPlaying)
        assertEquals(12, controller.playbackState.value.audioLevels.size)
    }

    @Test
    fun journey_pastedLinkPlaysDirectlyAndIsRecordedInHistory() = runBlocking {
        val (results, error) = unifiedSearch("https://youtu.be/dQw4w9WgXcQ", SearchFilter.ALL)
        assertNull(error)
        assertEquals(1, results.size)
        assertTrue(api.requestedUrls.isEmpty())

        controller.playTrack(results.single(), results)
        assertEquals("dQw4w9WgXcQ", player.loaded.last())
        assertEquals("yt:dQw4w9WgXcQ", controller.playbackState.value.currentTrack?.id)
        assertEquals(1, dao.history.size)
        assertEquals(listOf("yt:dQw4w9WgXcQ"), repo.observeRecentlyPlayed().first().map { it.id })
    }

    @Test
    fun journey_queueEditsPersistAcrossControllerRecreation() = runBlocking {
        val tracks = (1..4).map { Track("yt:q" + it, com.vibevault.app.core.model.TrackSource.YOUTUBE, "q" + it, "Song " + it, "Artist") }
        controller.playTrack(tracks[0], tracks)
        controller.addToQueue(tracks[0].copy(id = "yt:q5", externalId = "q5"))
        controller.removeFromQueue(1)
        controller.reorderQueue(3, 0)
        val expected = controller.queueState.value.items.map { it.id }
        assertEquals(listOf("yt:q5", "yt:q1", "yt:q3", "yt:q4"), expected)

        val relaunched = PlaybackController(repo)
        assertEquals(expected, relaunched.queueState.value.items.map { it.id })
    }

    @Test
    fun journey_unlikeRemovesTrackFromLikedFeedAndVaultMixStillBuilds() = runBlocking {
        val t = Track("yt:llllllllll1", com.vibevault.app.core.model.TrackSource.YOUTUBE, "llllllllll1", "Liked", "Artist")
        assertTrue(repo.toggleLike(t))
        controller.playTrack(t)
        assertEquals(1, repo.observeLikedTracks().first().size)
        assertFalse(repo.toggleLike(t))
        assertTrue(repo.observeLikedTracks().first().isEmpty())

        val recent = repo.observeRecentlyPlayed().first()
        val mixes = SmartMixGenerator.generateSmartMixes(emptyList(), recent, repo.observeMostPlayed().first(), emptyList())
        assertTrue(mixes.any { it.id == "mix:your_vault" })
        assertFalse(controller.playbackState.value.currentTrack!!.isLiked)
    }
}

private class JourneyPlayer : YouTubePlayer {
    val loaded = mutableListOf<String>()
    override fun loadVideo(videoId: String, startSeconds: Float) { loaded += videoId }
    override fun cueVideo(videoId: String, startSeconds: Float) {}
    override fun play() {}
    override fun pause() {}
    override fun nextVideo() {}
    override fun previousVideo() {}
    override fun playVideoAt(index: Int) {}
    override fun setLoop(loop: Boolean) {}
    override fun setShuffle(shuffle: Boolean) {}
    override fun mute() {}
    override fun unMute() {}
    override fun setVolume(volumePercent: Int) {}
    override fun seekTo(time: Float) {}
    override fun setPlaybackRate(playbackRate: PlayerConstants.PlaybackRate) {}
    override fun isMutedAsync(callback: BooleanProvider) { callback.accept(false) }
    override fun addListener(listener: YouTubePlayerListener): Boolean = true
    override fun removeListener(listener: YouTubePlayerListener): Boolean = true
}
