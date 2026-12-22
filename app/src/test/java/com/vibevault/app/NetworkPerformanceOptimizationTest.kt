package com.vibevault.app

import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.network.InFlightRequestCoalescer
import com.vibevault.app.core.network.NetworkClientFactory
import com.vibevault.app.core.network.NetworkPreWarmer
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.testing.InMemoryVibeVaultDao
import com.vibevault.app.testing.FakeYouTubeApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Verifies the latency optimizations: tuned shared OkHttpClient, lean fields= projections on
 * every YouTube Data API v3 route, in-flight request coalescing, trending TTL cache,
 * startup pre-warming, Coil image loader configuration, and Room WAL journal mode.
 */
class NetworkPerformanceOptimizationTest {

    private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle.kts").isFile && File(it, "gradlew").isFile }
    private val mainSrc = File(root, "app/src/main/java/com/vibevault/app")
    private fun src(path: String): String = File(mainSrc, path).readText()

    private fun videos(n: Int) = (1..n).map {
        FakeYouTubeApi.FakeVideo("vvvvvvvvv" + it.toString().padStart(2, '0'), "Song " + it, "Artist " + it, "PT3M1S")
    }

    /** Waits (bounded) until exactly [expected] callers are parked on the in-flight leader. Deterministic: no sleeps. */
    private fun waitForWaiters(coalescer: InFlightRequestCoalescer<*, *>, expected: Int): Boolean {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (System.nanoTime() < deadline) {
            if (coalescer.waiterCount == expected) return true
            Thread.yield()
        }
        return false
    }

    /**
     * Deterministic gate instead of Thread.sleep: every intercepted request blocks until the test
     * opens [gate], so concurrent callers are guaranteed to overlap with the in-flight leader.
     */
    private class GatedApi(private val delegate: FakeYouTubeApi) : Interceptor {
        val calls = AtomicInteger()
        val entered = Semaphore(0)
        val gate = CountDownLatch(1)
        override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
            calls.incrementAndGet()
            entered.release()
            check(gate.await(20, TimeUnit.SECONDS)) { "gate not opened" }
            return delegate.intercept(chain)
        }
    }

    // ---------- Shared tuned OkHttpClient ----------

    @Test
    fun tunedClient_enablesHttp2PoolWideDispatcherCrispTimeoutsAndRetry() {
        val client = NetworkClientFactory.create()
        assertEquals(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1), client.protocols)
        assertEquals(64, client.dispatcher.maxRequests)
        assertEquals(16, client.dispatcher.maxRequestsPerHost)
        assertTrue(client.dispatcher.maxRequestsPerHost >= 12)
        assertNotNull(client.connectionPool)
        assertEquals(6_000, client.connectTimeoutMillis)
        assertEquals(8_000, client.readTimeoutMillis)
        assertEquals(6_000, client.writeTimeoutMillis)
        assertEquals(12_000, client.callTimeoutMillis)
        assertTrue(client.retryOnConnectionFailure)
        assertEquals(null, client.cache)
        assertEquals(8, NetworkClientFactory.MAX_IDLE_CONNECTIONS)
        assertEquals(5L, NetworkClientFactory.KEEP_ALIVE_MINUTES)
    }

    @Test
    fun tunedClient_withCacheDir_installs25MbHttpDiskCache() {
        val dir = Files.createTempDirectory("vv-http").toFile()
        try {
            val client = NetworkClientFactory.create(dir)
            val cache = client.cache
            assertNotNull(cache)
            assertEquals(25L * 1024L * 1024L, cache!!.maxSize())
            assertEquals(File(dir, "http_cache").absolutePath, cache.directory.absolutePath)
            assertTrue(client.protocols.contains(Protocol.HTTP_2))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun application_sharesTunedClientBetweenApiAndCoil_andPreWarmsInBackground() {
        val app = src("VibeVaultApplication.kt")
        assertTrue(app.contains("NetworkClientFactory.create(appContext)"))
        assertTrue(app.contains("ImageLoaderFactory"))
        assertTrue(app.contains("override fun newImageLoader()"))
        assertTrue(app.contains(".okHttpClient { httpClient }"))
        assertTrue(app.contains(".maxSizePercent(IMAGE_MEMORY_CACHE_PERCENT)"))
        assertTrue(app.contains("IMAGE_MEMORY_CACHE_PERCENT = 0.25"))
        assertTrue(app.contains("IMAGE_DISK_CACHE_BYTES = 100L * 1024L * 1024L"))
        assertTrue(app.contains(".respectCacheHeaders(false)"))
        assertTrue(app.contains("Dispatchers.IO"))
        assertTrue(app.contains("NetworkPreWarmer.preWarm(container.httpClient)"))
        assertFalse("Legacy 15s/20s timeouts must be gone", app.contains("connectTimeout(15"))
    }

    // ---------- Startup pre-warm ----------

    @Test
    fun preWarmer_coversEveryHostAndSwallowsOfflineFailures() = runBlocking {
        assertEquals(
            listOf("www.googleapis.com", "www.youtube.com", "i.ytimg.com", "yt3.ggpht.com"),
            NetworkPreWarmer.HOSTS
        )
        val resolved = CopyOnWriteArrayList<String>()
        val headed = CopyOnWriteArrayList<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            headed += chain.request().url.host
            assertEquals("HEAD", chain.request().method)
            throw java.io.IOException("offline")
        }.build()
        val results = NetworkPreWarmer.preWarm(client, dnsResolver = { host ->
            resolved += host
            if (host == "yt3.ggpht.com") throw java.net.UnknownHostException(host)
        })
        assertEquals(NetworkPreWarmer.HOSTS.toSet(), resolved.toSet())
        assertEquals(3, headed.size)
        assertFalse(headed.contains("yt3.ggpht.com")) // DNS failure skips the connection attempt
        assertEquals(4, results.size)
        assertTrue(results.none { it.connectionWarmed })
        assertFalse(results.first { it.host == "yt3.ggpht.com" }.dnsResolved)
    }

    // ---------- Lean fields= projections on every API route ----------

    @Test
    fun everyYouTubeRoute_sendsLeanFieldsProjection() = runBlocking {
        val fake = FakeYouTubeApi().apply {
            searchItems = videos(3)
            trendingItems = videos(3)
        }
        val client = YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(fake).build(), apiKeyProvider = { "K" })
        client.searchMusicVideos("lean").getOrThrow()
        client.getTrendingMusicVideos(10).getOrThrow()

        val search = fake.requestedUrls.single { it.encodedPath == "/youtube/v3/search" }
        assertEquals(YouTubeDataApiClient.SEARCH_FIELDS, search.queryParameter("fields"))
        val trending = fake.requestedUrls.single { it.encodedPath == "/youtube/v3/videos" && it.queryParameter("chart") != null }
        assertEquals(YouTubeDataApiClient.VIDEOS_TRENDING_FIELDS, trending.queryParameter("fields"))
        val durations = fake.requestedUrls.single { it.encodedPath == "/youtube/v3/videos" && it.queryParameter("chart") == null }
        assertEquals(YouTubeDataApiClient.VIDEOS_DURATION_FIELDS, durations.queryParameter("fields"))
    }

    @Test
    fun fieldsProjections_includeEveryParsedKeyAndNothingElse() {
        val client = src("core/network/YouTubeDataApiClient.kt")
        // Keys the client actually reads from JSON.
        for (key in listOf("videoId", "title", "channelTitle", "thumbnails", "duration")) {
            assertTrue(key, client.contains("\"" + key + "\""))
        }
        assertTrue(YouTubeDataApiClient.SEARCH_FIELDS.contains("id/videoId"))
        assertTrue(YouTubeDataApiClient.VIDEOS_TRENDING_FIELDS.contains("contentDetails/duration"))
        assertTrue(YouTubeDataApiClient.VIDEOS_DURATION_FIELDS.contains("contentDetails/duration"))
        for (fields in listOf(
            YouTubeDataApiClient.SEARCH_FIELDS,
            YouTubeDataApiClient.VIDEOS_TRENDING_FIELDS,
            YouTubeDataApiClient.VIDEOS_DURATION_FIELDS
        )) {
            for (unused in listOf("etag", "pageInfo", "description", "statistics", "kind")) {
                assertFalse(unused + " in " + fields, fields.contains(unused))
            }
        }
    }

    @Test
    fun leanResponses_parseIdenticallyToFullResponses() = runBlocking {
        // Projected responses contain only the requested keys; parsing must be unchanged.
        val fake = FakeYouTubeApi().apply {
            searchItems = videos(2)
            trendingItems = videos(2)
        }
        val client = YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(fake).build(), apiKeyProvider = { "K" })
        val search = client.searchMusicVideos("x").getOrThrow()
        assertEquals(listOf("Song 1", "Song 2"), search.map { it.title })
        assertEquals(listOf("Artist 1", "Artist 2"), search.map { it.artist })
        assertTrue(search.all { it.artworkUrl!!.startsWith("https://i.ytimg.com/") })
        assertTrue(search.all { it.durationMs == 181_000L })
        val trending = client.getTrendingMusicVideos().getOrThrow()
        assertEquals(2, trending.size)
        assertTrue(trending.all { it.durationMs == 181_000L })
    }

    // ---------- In-flight coalescing ----------

    @Test
    fun coalescer_concurrentIdenticalKeysShareOneExecution() = runBlocking {
        val coalescer = InFlightRequestCoalescer<String, Int>()
        val executions = AtomicInteger()
        val results = (1..8).map {
            async(Dispatchers.IO) {
                coalescer.run("same") {
                    executions.incrementAndGet()
                    delay(100)
                    42
                }
            }
        }.awaitAll()
        assertTrue(results.all { it == 42 })
        assertEquals(1, executions.get())
        assertEquals(0, coalescer.activeCount)
        // After completion the next call executes again.
        coalescer.run("same") { executions.incrementAndGet() }
        assertEquals(2, executions.get())
    }

    @Test
    fun coalescer_differentKeysRunIndependently_andFailuresPropagate() = runBlocking {
        val coalescer = InFlightRequestCoalescer<String, Int>()
        val executions = AtomicInteger()
        val results = listOf("a", "b", "c").map { k ->
            async(Dispatchers.IO) { coalescer.run(k) { executions.incrementAndGet(); delay(50); k.length } }
        }.awaitAll()
        assertEquals(listOf(1, 1, 1), results)
        assertEquals(3, executions.get())
        val failure = runCatching { coalescer.run("boom") { error("nope") } }
        assertTrue(failure.isFailure)
        assertEquals(0, coalescer.activeCount)
    }

    @Test
    fun client_coalescesConcurrentIdenticalSearchesAndTrendingCalls() = runBlocking {
        val fake = FakeYouTubeApi().apply {
            searchItems = videos(2)
            trendingItems = videos(2)
        }
        val slow = GatedApi(fake)
        val client = YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(slow).build(), apiKeyProvider = { "K" })

        val searches = (1..5).map { async(Dispatchers.IO) { client.searchMusicVideos("same query").getOrThrow() } }
        // The leader's search.list is held open at the gate while the other 4 callers join it.
        assertTrue(slow.entered.tryAcquire(10, TimeUnit.SECONDS))
        assertTrue("4 of 5 concurrent searches should join the in-flight leader", waitForWaiters(client.searchCoalescer, 4))
        slow.gate.countDown()
        val searchResults = searches.awaitAll()
        assertTrue(searchResults.all { it.map(Track::id) == searchResults[0].map(Track::id) })
        // One search.list + one videos.list duration batch, not 5x.
        assertEquals(2, slow.calls.get())

        val slowTrending = GatedApi(fake)
        val trendingClient =
            YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(slowTrending).build(), apiKeyProvider = { "K" })
        val trending = (1..5).map { async(Dispatchers.IO) { trendingClient.getTrendingMusicVideos(12).getOrThrow() } }
        assertTrue(slowTrending.entered.tryAcquire(10, TimeUnit.SECONDS))
        assertTrue("4 of 5 concurrent trending calls should join the in-flight leader", waitForWaiters(trendingClient.trendingCoalescer, 4))
        slowTrending.gate.countDown()
        assertTrue(trending.awaitAll().all { it.size == 2 })
        assertEquals(1, slowTrending.calls.get())

        // Sequential identical calls after completion are fresh requests.
        trendingClient.getTrendingMusicVideos(12).getOrThrow()
        assertEquals(2, slowTrending.calls.get())
    }

    // ---------- Trending TTL cache ----------

    @Test
    fun trendingCache_servesInstantHitsExpiresAndRespectsForceRefresh() = runBlocking {
        val fake = FakeYouTubeApi().apply { trendingItems = videos(3) }
        var now = 1_000_000L
        val repo = OnlineMusicRepository(
            InMemoryVibeVaultDao(),
            YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(fake).build(), apiKeyProvider = { "K" }),
            clock = { now }
        )
        fun trendingCalls() = fake.requestedUrls.count { it.queryParameter("chart") != null }

        val first = repo.getTrendingMusic(24).getOrThrow()
        assertEquals(1, trendingCalls())
        // Deterministic cache-hit check (no wall-clock threshold): the cached result is identical
        // and served without any additional YouTube Data API request.
        val cached = repo.getTrendingMusic(24).getOrThrow()
        assertEquals(first, cached)
        assertEquals(1, trendingCalls())
        assertEquals(first, repo.getTrendingMusic(24).getOrThrow())
        assertEquals("repeated cache hits must not touch the network", 1, trendingCalls())

        // Different limit is a distinct cache key.
        repo.getTrendingMusic(10).getOrThrow()
        assertEquals(2, trendingCalls())

        // Force refresh bypasses the cache.
        repo.getTrendingMusic(24, forceRefresh = true).getOrThrow()
        assertEquals(3, trendingCalls())

        // Still fresh just before TTL.
        now += OnlineMusicRepository.TRENDING_TTL_MS
        repo.getTrendingMusic(24).getOrThrow()
        assertEquals(3, trendingCalls())

        // Expired after TTL.
        now += 1
        repo.getTrendingMusic(24).getOrThrow()
        assertEquals(4, trendingCalls())

        repo.invalidateTrendingCache()
        repo.getTrendingMusic(24).getOrThrow()
        assertEquals(5, trendingCalls())
    }

    @Test
    fun trendingCache_neverCachesFailures() = runBlocking {
        val fake = FakeYouTubeApi().apply {
            trendingItems = videos(1)
            trendingStatus = 500
        }
        val repo = OnlineMusicRepository(
            InMemoryVibeVaultDao(),
            YouTubeDataApiClient(OkHttpClient.Builder().addInterceptor(fake).build(), apiKeyProvider = { "K" })
        )
        assertTrue(repo.getTrendingMusic().isFailure)
        fake.trendingStatus = 200
        assertEquals(1, repo.getTrendingMusic().getOrThrow().size)
        assertEquals(1, repo.getTrendingMusic().getOrThrow().size)
        assertEquals(2, fake.requestedUrls.count { it.queryParameter("chart") != null })
    }

    @Test
    fun homeRefresh_forcesTrendingRefresh() {
        assertTrue(src("ui/VibeVaultApp.kt").contains("forceRefresh = refreshTrigger > 0"))
    }

    // ---------- Room WAL ----------

    @Test
    fun database_usesWriteAheadLogging() {
        val db = src("core/data/local/VibeVaultDatabase.kt")
        assertTrue(db.contains(".setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)"))
    }
}
