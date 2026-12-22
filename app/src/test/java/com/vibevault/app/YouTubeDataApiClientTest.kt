package com.vibevault.app

import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.network.YouTubeDataApiClient
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM tests for the official YouTube Data API v3 client: URL/ID extraction,
 * ISO-8601 duration parsing, missing-key error paths, and real JSON parsing driven
 * through an in-memory OkHttp interceptor (no network, no brittle mocks).
 */
class YouTubeDataApiClientTest {

    private class FakeYouTubeApi(
        private val handler: (HttpUrl) -> Pair<Int, String>
    ) : Interceptor {
        val requestedUrls = mutableListOf<HttpUrl>()

        override fun intercept(chain: Interceptor.Chain): Response {
            val url = chain.request().url
            requestedUrls += url
            val (code, body) = handler(url)
            return Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
    }

    private fun client(apiKey: String, api: FakeYouTubeApi) = YouTubeDataApiClient(
        httpClient = OkHttpClient.Builder().addInterceptor(api).build(),
        apiKeyProvider = { apiKey }
    )

    private val searchJson = """
        {"items":[
          {"id":{"kind":"youtube#video","videoId":"aaaaaaaaaaa"},
           "snippet":{"title":"Song A &amp; B","channelTitle":"Artist &quot;One&quot;",
             "thumbnails":{"default":{"url":"https://i.ytimg.com/a/default.jpg"},"high":{"url":"https://i.ytimg.com/a/high.jpg"}}}},
          {"id":{"kind":"youtube#channel","channelId":"UCxxxx"},
           "snippet":{"title":"A channel, not a video"}},
          {"id":{"kind":"youtube#video","videoId":"bbbbbbbbbbb"},
           "snippet":{"title":"It&#39;s Song B &lt;Live&gt;","channelTitle":"Artist Two",
             "thumbnails":{"medium":{"url":"https://i.ytimg.com/b/medium.jpg"}}}},
          {"id":{"kind":"youtube#video","videoId":"ccccccccccc"}}
        ]}
    """.trimIndent()

    private val durationsJson = """
        {"items":[
          {"id":"aaaaaaaaaaa","contentDetails":{"duration":"PT3M20S"}},
          {"id":"bbbbbbbbbbb","contentDetails":{"duration":"PT1H2M3S"}}
        ]}
    """.trimIndent()

    // ---------- URL extraction ----------

    @Test
    fun extractVideoId_supportsAllCommonYouTubeUrlShapes() {
        val id = "dQw4w9WgXcQ"
        val urls = listOf(
            "https://www.youtube.com/watch?v=$id",
            "https://youtube.com/watch?v=$id&list=RDxyz&index=2",
            "https://m.youtube.com/watch?v=$id",
            "http://www.youtube.com/watch?feature=share&v=$id",
            "youtube.com/watch?v=$id",
            "https://youtu.be/$id",
            "https://youtu.be/$id?si=abcDEF123",
            "https://music.youtube.com/watch?v=$id&list=RD",
            "https://www.youtube.com/shorts/$id",
            "https://youtube.com/shorts/$id?feature=share",
            "https://www.youtube.com/embed/$id",
            "   https://youtu.be/$id   "
        )
        for (url in urls) {
            assertEquals("Expected $id from $url", id, YouTubeDataApiClient.extractVideoIdFromUrl(url))
        }
    }

    @Test
    fun extractVideoId_acceptsIdsWithUnderscoreAndDash() {
        assertEquals("a_b-c_d-e_f", YouTubeDataApiClient.extractVideoIdFromUrl("https://youtu.be/a_b-c_d-e_f"))
    }

    @Test
    fun extractVideoId_rejectsInvalidOrNonYouTubeInputs() {
        val invalid = listOf(
            "",
            "   ",
            "midnight city m83",
            "https://vimeo.com/12345678901",
            "https://example.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/watch?v=short",
            "https://www.youtube.com/watch?list=RDxyz",
            "https://www.youtube.com/channel/UCdQw4w9WgXcQ",
            "https://youtu.be/",
            "https://www.youtube.com/shorts/"
        )
        for (input in invalid) {
            assertNull("Expected null for '$input'", YouTubeDataApiClient.extractVideoIdFromUrl(input))
            assertNull(YouTubeDataApiClient.directTrackFromUrl(input))
        }
    }

    @Test
    fun directTrackFromUrl_buildsCanonicalYouTubeTrack() {
        val track = YouTubeDataApiClient.directTrackFromUrl(" https://music.youtube.com/watch?v=dQw4w9WgXcQ ")
        assertNotNull(track)
        assertEquals("yt:dQw4w9WgXcQ", track!!.id)
        assertEquals("dQw4w9WgXcQ", track.externalId)
        assertEquals(TrackSource.YOUTUBE, track.source)
        assertEquals("https://img.youtube.com/vi/dQw4w9WgXcQ/hqdefault.jpg", track.artworkUrl)
        assertTrue(track.hasVideo)
    }

    // ---------- ISO-8601 duration ----------

    @Test
    fun parseIso8601Duration_parsesHoursMinutesSeconds() {
        assertEquals(200_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT3M20S"))
        assertEquals(3_723_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT1H2M3S"))
        assertEquals(45_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT45S"))
        assertEquals(7_200_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT2H"))
        assertEquals(600_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT10M"))
        assertEquals(3_600_000L, YouTubeDataApiClient.parseIso8601DurationMs("PT1H0M0S"))
        assertEquals(200_000L, YouTubeDataApiClient.parseIso8601DurationMs("  PT3M20S  "))
    }

    @Test
    fun parseIso8601Duration_returnsZeroForInvalidOrEmpty() {
        for (bad in listOf("", "   ", "INVALID", "3:20", "P1DT2H", "PT", "pt3m20s", "PT3M20", "-PT5S")) {
            assertEquals("Expected 0 for '$bad'", 0L, YouTubeDataApiClient.parseIso8601DurationMs(bad))
        }
    }

    // ---------- API key handling ----------

    @Test
    fun hasConfiguredApiKey_treatsBlankAsMissing() {
        val api = FakeYouTubeApi { 200 to "{}" }
        assertFalse(client("", api).hasConfiguredApiKey())
        assertFalse(client("   ", api).hasConfiguredApiKey())
        assertTrue(client("AIzaTestKey", api).hasConfiguredApiKey())
    }

    @Test
    fun missingApiKey_failsFastWithoutNetworkCall() = runBlocking {
        val api = FakeYouTubeApi { 200 to "{}" }
        val c = client("  ", api)

        val search = c.searchMusicVideos("blinding lights")
        val trending = c.getTrendingMusicVideos()

        assertTrue(search.isFailure)
        assertTrue(search.exceptionOrNull() is IllegalStateException)
        assertTrue(search.exceptionOrNull()!!.message!!.contains("YouTube Data API v3 key"))
        assertTrue(trending.isFailure)
        assertTrue(trending.exceptionOrNull() is IllegalStateException)
        assertTrue("No HTTP request should be made without a key", api.requestedUrls.isEmpty())
    }

    // ---------- JSON parsing ----------

    @Test
    fun searchMusicVideos_parsesVideosUnescapesHtmlAndMergesDurations() = runBlocking {
        val api = FakeYouTubeApi { url ->
            when (url.encodedPath) {
                "/youtube/v3/search" -> 200 to searchJson
                "/youtube/v3/videos" -> 200 to durationsJson
                else -> 404 to "{}"
            }
        }
        val result = client("KEY123", api).searchMusicVideos("song a", maxResults = 40)

        assertTrue(result.exceptionOrNull()?.toString() ?: "", result.isSuccess)
        val tracks = result.getOrThrow()
        assertEquals(listOf("yt:aaaaaaaaaaa", "yt:bbbbbbbbbbb"), tracks.map { it.id })

        val a = tracks[0]
        assertEquals("Song A & B", a.title)
        assertEquals("Artist \"One\"", a.artist)
        assertEquals("https://i.ytimg.com/a/high.jpg", a.artworkUrl)
        assertEquals(200_000L, a.durationMs)
        assertTrue(a.hasVideo)

        val b = tracks[1]
        assertEquals("It's Song B <Live>", b.title)
        assertEquals("https://i.ytimg.com/b/medium.jpg", b.artworkUrl)
        assertEquals(3_723_000L, b.durationMs)

        val searchUrl = api.requestedUrls.first { it.encodedPath == "/youtube/v3/search" }
        assertEquals("KEY123", searchUrl.queryParameter("key"))
        assertEquals("song a", searchUrl.queryParameter("q"))
        assertEquals("video", searchUrl.queryParameter("type"))
        assertEquals("true", searchUrl.queryParameter("videoEmbeddable"))
        assertEquals("25", searchUrl.queryParameter("maxResults")) // coerced to API max of 25

        val videosUrl = api.requestedUrls.first { it.encodedPath == "/youtube/v3/videos" }
        assertEquals("aaaaaaaaaaa,bbbbbbbbbbb", videosUrl.queryParameter("id"))
    }

    @Test
    fun searchMusicVideos_keepsResultsWhenDurationLookupFails() = runBlocking {
        val api = FakeYouTubeApi { url ->
            if (url.encodedPath == "/youtube/v3/search") 200 to searchJson else 500 to "{}"
        }
        val tracks = client("KEY", api).searchMusicVideos("x").getOrThrow()
        assertEquals(2, tracks.size)
        assertTrue(tracks.all { it.durationMs == 0L })
    }

    @Test
    fun searchMusicVideos_emptyItemsReturnsEmptyListWithoutDurationCall() = runBlocking {
        val api = FakeYouTubeApi { 200 to """{"items":[]}""" }
        val tracks = client("KEY", api).searchMusicVideos("no results").getOrThrow()
        assertTrue(tracks.isEmpty())
        assertEquals(1, api.requestedUrls.size)
    }

    @Test
    fun searchMusicVideos_httpErrorBecomesFailure() = runBlocking {
        val api = FakeYouTubeApi { 403 to """{"error":{"code":403,"message":"quotaExceeded"}}""" }
        val result = client("KEY", api).searchMusicVideos("anything")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("HTTP 403"))
    }

    @Test
    fun searchMusicVideos_malformedJsonBecomesFailureNotCrash() = runBlocking {
        val api = FakeYouTubeApi { 200 to "<html>not json</html>" }
        assertTrue(client("KEY", api).searchMusicVideos("anything").isFailure)
    }

    @Test
    fun getTrendingMusicVideos_parsesChartAndSendsMusicCategory() = runBlocking {
        val trendingJson = """
            {"items":[
              {"id":"tttttttttt1","snippet":{"title":"Hit &amp; Run","channelTitle":"Pop Star",
                 "thumbnails":{"default":{"url":"https://i.ytimg.com/t/default.jpg"}}},
               "contentDetails":{"duration":"PT2M5S"}},
              {"snippet":{"title":"Missing id is skipped"}},
              {"id":"tttttttttt2","snippet":{"channelTitle":"No title is skipped"}},
              {"id":"tttttttttt3","snippet":{"title":"Second Hit"}}
            ]}
        """.trimIndent()
        val api = FakeYouTubeApi { 200 to trendingJson }
        val tracks = client("KEY", api).getTrendingMusicVideos(maxResults = 0, regionCode = "AL").getOrThrow()

        assertEquals(listOf("yt:tttttttttt1", "yt:tttttttttt3"), tracks.map { it.id })
        assertEquals("Hit & Run", tracks[0].title)
        assertEquals("Pop Star", tracks[0].artist)
        assertEquals(125_000L, tracks[0].durationMs)
        assertEquals("https://i.ytimg.com/t/default.jpg", tracks[0].artworkUrl)
        assertEquals("YouTube", tracks[1].artist)
        assertEquals(0L, tracks[1].durationMs)

        val url = api.requestedUrls.single()
        assertEquals("/youtube/v3/videos", url.encodedPath)
        assertEquals("mostPopular", url.queryParameter("chart"))
        assertEquals("10", url.queryParameter("videoCategoryId"))
        assertEquals("AL", url.queryParameter("regionCode"))
        assertEquals("1", url.queryParameter("maxResults")) // coerced to minimum of 1
    }

    @Test
    fun getTrendingMusicVideos_httpErrorBecomesFailure() = runBlocking {
        val api = FakeYouTubeApi { 400 to "{}" }
        val result = client("KEY", api).getTrendingMusicVideos()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("HTTP 400"))
    }
}
