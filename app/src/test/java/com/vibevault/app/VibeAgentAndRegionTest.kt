package com.vibevault.app

import com.vibevault.app.core.agent.AgentMemoryStore
import com.vibevault.app.core.agent.AgentMessage
import com.vibevault.app.core.agent.AgentMusicSources
import com.vibevault.app.core.agent.AgentIntent
import com.vibevault.app.core.agent.InMemoryAccountPointer
import com.vibevault.app.core.agent.VibeAgentEngine
import com.vibevault.app.core.data.LocalTopHits
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.location.DeviceRegion
import com.vibevault.app.core.location.DeviceRegionResolver
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.testing.FakeYouTubeApi
import com.vibevault.app.testing.InMemoryVibeVaultDao
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VibeAgentAndRegionTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun yt(id: String, title: String, artist: String, plays: Int = 0, liked: Boolean = false) = Track(
        id = "yt:" + id, source = TrackSource.YOUTUBE, externalId = id, title = title, artist = artist,
        playCount = plays, isLiked = liked
    )

    private fun offline(name: String, title: String, artist: String) = Track(
        id = "offline:mp3:" + name, source = TrackSource.OFFLINE_AUDIO, externalId = "/data/" + name,
        title = title, artist = artist, hasVideo = false
    )

    private fun store(pointer: InMemoryAccountPointer = InMemoryAccountPointer()) =
        AgentMemoryStore(File(tmp.root, "agent_memory"), pointer)

    private val albania = DeviceRegion("AL", "Albania", "Tirana")

    private class FakeSources(
        val youtube: Map<String, List<Track>> = emptyMap(),
        val offline: List<Track> = emptyList(),
        val vault: List<Track> = emptyList(),
        val local: List<Track> = emptyList()
    ) : AgentMusicSources {
        val youtubeQueries = mutableListOf<String>()
        val localRegions = mutableListOf<DeviceRegion>()
        override suspend fun searchYouTube(query: String): List<Track> {
            youtubeQueries += query
            return youtube.entries.firstOrNull { query.contains(it.key, ignoreCase = true) }?.value
                ?: youtube["*"].orEmpty()
        }
        override suspend fun offlineTracks(): List<Track> = offline
        override suspend fun vaultTracks(): List<Track> = vault
        override suspend fun localTopHits(region: DeviceRegion): List<Track> {
            localRegions += region
            return local
        }
    }

    // ---------------- DeviceRegionResolver ----------------

    @Test
    fun timeZoneEuropeTiraneResolvesAlbaniaAndTirana() {
        val r = DeviceRegionResolver.resolveFromSignals(null, "", "", "Europe/Tirane")
        assertEquals("AL", r.countryCode)
        assertEquals("Albania", r.countryName)
        assertEquals("Tirana", r.cityName)
        assertEquals("Top Hits in Tirana", r.topHitsTitle)
        assertEquals("AL • Tirana", r.pillLabel)
    }

    @Test
    fun timeZoneNewYorkResolvesUnitedStates() {
        val r = DeviceRegionResolver.resolveFromSignals(null, null, null, "America/New_York")
        assertEquals("US", r.countryCode)
        assertEquals("United States", r.countryName)
        assertEquals("New York", r.cityName)
    }

    @Test
    fun networkIsoWinsOverSimLocaleAndTimeZone() {
        val r = DeviceRegionResolver.resolveFromSignals("al", "IT", "DE", "Europe/Tirane")
        assertEquals("AL", r.countryCode)
        assertEquals("Tirana", r.cityName)
        val sim = DeviceRegionResolver.resolveFromSignals("", "gr", "DE", "Europe/Athens")
        assertEquals("GR", sim.countryCode)
        assertEquals("Greece", sim.countryName)
        assertEquals("Athens", sim.cityName)
    }

    @Test
    fun localeFallbackAndMismatchedTimeZoneCity() {
        val locale = DeviceRegionResolver.resolveFromSignals(null, null, "fr", "Europe/Paris")
        assertEquals("FR", locale.countryCode)
        assertEquals("France", locale.countryName)
        assertEquals("Paris", locale.cityName)
        // Travelling: SIM says Germany while the time zone is Tirane -> German country, no wrong city.
        val mismatch = DeviceRegionResolver.resolveFromSignals(null, "DE", null, "Europe/Tirane")
        assertEquals("DE", mismatch.countryCode)
        assertEquals("Germany", mismatch.countryName)
        assertEquals(null, mismatch.cityName)
        assertEquals("Top Hits in Germany", mismatch.topHitsTitle)
    }

    @Test
    fun invalidSignalsFallBackSafely() {
        val unknownZone = DeviceRegionResolver.resolveFromSignals("XYZ", "1", "  ", "Europe/Ljubljana")
        assertEquals("SI", unknownZone.countryCode)
        assertEquals("Ljubljana", unknownZone.cityName)
        val nothing = DeviceRegionResolver.resolveFromSignals(null, null, null, null)
        assertEquals("US", nothing.countryCode)
        assertEquals("United States", nothing.countryName)
    }

    // ---------------- Local hits fallback chain ----------------

    @Test
    fun localTopHitsFallsBackFromEmptyRegionalChartToLocalizedSearch() = runBlocking {
        val api = FakeYouTubeApi()
        api.trendingItems = emptyList()
        api.searchItems = listOf(FakeYouTubeApi.FakeVideo("albvideo001", "Albanian Hit", "Artist AL"))
        val repo = OnlineMusicRepository(
            InMemoryVibeVaultDao(),
            YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(api).build(), apiKeyProvider = { "TESTKEY" })
        )
        val hits = repo.getLocalTopHits(albania)
        assertEquals(LocalTopHits.Source.LOCALIZED_SEARCH, hits.source)
        assertEquals("Top Hits in Tirana", hits.title)
        assertEquals(1, hits.tracks.size)
        val regions = api.requestedUrls.filter { it.queryParameter("chart") != null }.map { it.queryParameter("regionCode") }
        assertTrue(regions.contains("AL"))
        assertTrue(api.searchRequests().any { it.queryParameter("q") == "Top music hits Albania" })
    }

    @Test
    fun localTopHitsFallsBackToGlobalChartWhenSearchIsEmptyToo() = runBlocking {
        val api = object : okhttp3.Interceptor {
            val regions = mutableListOf<String?>()
            override fun intercept(chain: okhttp3.Interceptor.Chain): okhttp3.Response {
                val url = chain.request().url
                val isChart = url.queryParameter("chart") != null
                if (isChart) regions += url.queryParameter("regionCode")
                val body = if (isChart && url.queryParameter("regionCode") == "US") {
                    "{\"items\":[{\"id\":\"usvideo0001\",\"snippet\":{\"title\":\"US Hit\",\"channelTitle\":\"US\"},\"contentDetails\":{\"duration\":\"PT3M\"}}]}"
                } else "{\"items\":[]}"
                return okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
        }
        val repo = OnlineMusicRepository(
            InMemoryVibeVaultDao(),
            YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(api).build(), apiKeyProvider = { "TESTKEY" })
        )
        val hits = repo.getLocalTopHits(albania)
        assertEquals(LocalTopHits.Source.GLOBAL_CHART, hits.source)
        assertEquals("Top Hits in Tirana", hits.title)
        assertEquals(listOf("AL", "US"), api.regions)
    }

    @Test
    fun regionalChartServesLocalHitsAndIsCachedPerRegion() = runBlocking {
        val api = FakeYouTubeApi()
        api.trendingItems = listOf(FakeYouTubeApi.FakeVideo("alchart0001", "Tirana Hit", "Artist"))
        val repo = OnlineMusicRepository(
            InMemoryVibeVaultDao(),
            YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(api).build(), apiKeyProvider = { "TESTKEY" })
        )
        val hits = repo.getLocalTopHits(albania)
        assertEquals(LocalTopHits.Source.REGIONAL_CHART, hits.source)
        repo.getTrendingMusic(20)
        val regions = api.requestedUrls.filter { it.queryParameter("chart") != null }.map { it.queryParameter("regionCode") }
        assertEquals(listOf("AL", "US"), regions)
    }

    // ---------------- AgentMemoryStore ----------------

    @Test
    fun memoryPersistsAcrossReloadFromDisk() {
        val pointer = InMemoryAccountPointer()
        val first = store(pointer)
        first.connectAccount("Nikson", "nikson@example.com")
        first.recordArtists(listOf("Dua Lipa"))
        first.recordMoods(listOf("chill"))
        first.updateActive { it.copy(rememberedFacts = listOf("Likes Dua Lipa")) }
        repeat(45) { i ->
            first.appendMessage(AgentMessage("m" + i, i % 2 == 0, "msg " + i))
        }

        // Simulate app restart: brand new store + pointer reading the same persisted active account.
        val persistedPointer = InMemoryAccountPointer(first.activeAccountId())
        val reloaded = store(persistedPointer).loadActive()
        assertEquals("Nikson", reloaded.displayName)
        assertEquals("nikson@example.com", reloaded.accountHandle)
        assertTrue(reloaded.favoriteArtists.contains("Dua Lipa"))
        assertTrue(reloaded.favoriteMoods.contains("chill"))
        assertEquals(listOf("Likes Dua Lipa"), reloaded.rememberedFacts)
        assertEquals(AgentMemoryStore.MAX_PERSISTED_MESSAGES, reloaded.messages.size)
        assertEquals("msg 44", reloaded.messages.last().text)
        assertTrue(File(tmp.root, "agent_memory").listFiles()!!.none { it.name.endsWith(".tmp") })
    }

    @Test
    fun accountsAreStrictlyIsolated() {
        val s = store()
        assertEquals("guest", s.activeAccountId())
        s.connectAccount("Alice", "alice")
        s.recordArtists(listOf("Adele"))
        s.appendMessage(AgentMessage("a1", true, "I like Adele"))

        s.connectAccount("Bob", "bob")
        assertEquals("bob", s.activeAccountId())
        assertEquals("Bob", s.loadActive().displayName)
        assertFalse(s.loadActive().favoriteArtists.contains("Adele"))
        assertTrue(s.loadActive().messages.isEmpty())
        s.recordArtists(listOf("Drake"))

        val alice = s.switchAccount("alice")
        assertEquals("Alice", alice.displayName)
        assertTrue(alice.favoriteArtists.contains("Adele"))
        assertFalse(alice.favoriteArtists.contains("Drake"))
        assertEquals(1, alice.messages.size)

        val bob = s.switchAccount("bob")
        assertTrue(bob.favoriteArtists.contains("Drake"))
        assertFalse(bob.favoriteArtists.contains("Adele"))
        assertTrue(s.listAccounts().map { it.accountId }.containsAll(listOf("alice", "bob")))
    }

    @Test
    fun guestTasteCarriesIntoNewlyConnectedAccount() {
        val s = store()
        s.recordArtists(listOf("Beyoncé"))
        val connected = s.connectAccount("Nikson", "")
        assertEquals("nikson", connected.accountId)
        assertTrue(connected.favoriteArtists.contains("Beyoncé"))
    }

    @Test
    fun accountIdSanitizationPreventsPathTraversal() {
        assertEquals("a_b_c", AgentMemoryStore.sanitizeAccountId("../../a/b c"))
        assertEquals("guest", AgentMemoryStore.sanitizeAccountId("///"))
    }

    // ---------------- VibeAgentEngine ----------------

    @Test
    fun greetingIsWarmAndPersonalizedByAccountAndCity() {
        val s = store()
        val engine = VibeAgentEngine(s, FakeSources(), { albania })
        assertTrue(engine.greeting().contains("VibeVault Agent"))
        s.connectAccount("Nikson", "nikson")
        val g = engine.greeting()
        assertTrue(g, g.contains("Nikson"))
        s.updateActive { it.copy(interactionCount = 3) }
        val back = engine.greeting()
        assertTrue(back, back.startsWith("Hey Nikson!"))
        assertTrue(back, back.contains("Tirana"))
    }

    @Test
    fun localHitsIntentPullsDeviceRegionTopHits() = runBlocking {
        val sources = FakeSources(local = listOf(yt("loc1", "Hit One", "Artist A"), yt("loc2", "Hit Two", "Artist B")))
        val engine = VibeAgentEngine(store(), sources, { albania })
        for (q in listOf("top hits", "what's famous here", "local music", "trending")) {
            assertEquals(q, AgentIntent.LOCAL_HITS, engine.classify(q))
        }
        val reply = engine.respond("top hits")
        assertEquals(AgentIntent.LOCAL_HITS, reply.intent)
        assertTrue(reply.text.contains("Top Hits in Tirana"))
        assertEquals(2, reply.tracks.size)
        assertEquals(listOf(albania), sources.localRegions)
    }

    @Test
    fun preferenceStatementsAreSavedToActiveAccountMemory() = runBlocking {
        val s = store()
        s.connectAccount("Nikson", "nikson")
        val engine = VibeAgentEngine(s, FakeSources(), { albania })
        val like = engine.respond("I like Dua Lipa and chill late night")
        assertEquals(AgentIntent.REMEMBER_PREFERENCE, like.intent)
        assertTrue(like.text.contains("remember"))
        val mem = store(InMemoryAccountPointer("nikson")).loadActive()
        assertTrue(mem.favoriteArtists.contains("Dua Lipa"))
        assertTrue(mem.favoriteMoods.any { it.contains("chill") })
        assertTrue(mem.rememberedFacts.any { it.contains("Dua Lipa") })

        val named = engine.respond("my name is Nick")
        assertEquals(AgentIntent.SET_NAME, named.intent)
        assertEquals("Nick", s.loadActive().displayName)
    }

    @Test
    fun recommendationsAreAccountAwareAndReRecommendVaultFavorites() = runBlocking {
        val s = store()
        s.connectAccount("Nikson", "nikson")
        s.recordArtists(listOf("Dua Lipa"))
        val vaultFav = yt("fav1", "Levitating", "Dua Lipa", plays = 9, liked = true)
        val sources = FakeSources(
            youtube = mapOf("Dua Lipa" to listOf(yt("new1", "Houdini", "Dua Lipa"), yt("new2", "Dance The Night", "Dua Lipa"))),
            vault = listOf(vaultFav),
            local = listOf(yt("loc1", "Local", "X"))
        )
        val engine = VibeAgentEngine(s, sources, { albania })
        assertEquals(AgentIntent.RECOMMEND, engine.classify("surprise me"))
        val reply = engine.respond("recommend something for me")
        assertEquals(AgentIntent.RECOMMEND, reply.intent)
        assertTrue(reply.text.contains("Nikson"))
        assertTrue(reply.text.contains("Dua Lipa"))
        assertTrue(sources.youtubeQueries.any { it.contains("Dua Lipa") })
        assertTrue(reply.tracks.any { it.track.id == "yt:new1" })
        assertTrue(reply.tracks.any { it.track.id == vaultFav.id && it.badge == "Vault favorite" })
        assertTrue(s.loadActive().lastRecommendedTrackIds.isNotEmpty())

        // A second account with different taste gets different recommendations.
        s.connectAccount("Bob", "bob")
        s.recordArtists(listOf("Drake"))
        engine.respond("for me")
        assertTrue(sources.youtubeQueries.any { it.contains("Drake") })
    }

    @Test
    fun searchCombinesYouTubeAndOfflineVault() = runBlocking {
        val sources = FakeSources(
            youtube = mapOf("*" to listOf(yt("yt1", "GloRilla - Yeah Glo!", "GloRilla"))),
            offline = listOf(offline("glorilla.mp3", "GloRilla Live", "GloRilla"), offline("other.mp3", "Other Song", "Someone"))
        )
        val engine = VibeAgentEngine(store(), sources, { albania })
        val reply = engine.respond("play GloRilla")
        assertEquals(AgentIntent.SEARCH, reply.intent)
        assertTrue(sources.youtubeQueries.contains("GloRilla"))
        assertTrue(reply.tracks.any { it.track.isOffline && it.track.title == "GloRilla Live" })
        assertTrue(reply.tracks.any { it.track.id == "yt:yt1" })
        assertFalse(reply.tracks.any { it.track.title == "Other Song" })
        assertTrue(reply.tracks.first().track.isOffline)
    }

    @Test
    fun offlineIntentListsOfflineVault() = runBlocking {
        val sources = FakeSources(offline = listOf(offline("a.mp3", "Song A", "Artist A")))
        val engine = VibeAgentEngine(store(), sources, { albania })
        val reply = engine.respond("offline")
        assertEquals(AgentIntent.OFFLINE, reply.intent)
        assertEquals(1, reply.tracks.size)
    }
}
