package com.vibevault.app

import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.network.YouTubeDataApiClient.Companion.ApiErrorKind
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
 * v2.2 hardening regression tests: strict host-boundary YouTube URL parsing (exact 11-char IDs,
 * /live/, /v/, youtube-nocookie.com/embed/, mixed-case hosts, look-alike host rejection) and
 * HTTP 429 / 403 quota-vs-forbidden error classification with key-free user messages.
 */
class YouTubeUrlParserAndErrorHardeningTest {

    private val id = "dQw4w9WgXcQ"

    private fun extract(url: String) = YouTubeDataApiClient.extractVideoIdFromUrl(url)

    @Test
    fun parser_acceptsAllSupportedYouTubeUrlShapes() {
        val urls = listOf(
            "https://www.youtube.com/watch?v=$id",
            "https://youtube.com/watch?v=$id",
            "https://m.youtube.com/watch?v=$id",
            "https://music.youtube.com/watch?v=$id&list=RD",
            "http://www.youtube.com/watch?feature=share&v=$id",
            "youtube.com/watch?v=$id",
            "https://youtu.be/$id",
            "https://youtu.be/$id?si=abcDEF123",
            "https://www.youtu.be/$id",
            "https://www.youtube.com/shorts/$id",
            "https://youtube.com/shorts/$id?feature=share",
            "https://www.youtube.com/embed/$id",
            "https://www.youtube.com/live/$id",
            "https://youtube.com/live/$id?feature=share",
            "https://m.youtube.com/live/$id",
            "https://www.youtube.com/v/$id",
            "https://www.youtube-nocookie.com/embed/$id",
            "https://youtube-nocookie.com/embed/$id?rel=0",
            "   https://youtu.be/$id   "
        )
        for (url in urls) assertEquals("Expected $id from $url", id, extract(url))
    }

    @Test
    fun parser_matchesHostsCaseInsensitivelyButKeepsIdCase() {
        assertEquals(id, extract("HTTPS://WWW.YOUTUBE.COM/watch?v=$id"))
        assertEquals(id, extract("https://YouTube.com/SHORTS/$id"))
        assertEquals(id, extract("https://YOUTU.BE/$id"))
        assertEquals(id, extract("https://WWW.YouTube-NoCookie.COM/EMBED/$id"))
        assertEquals("a_b-c_d-e_f", extract("https://youtu.be/a_b-c_d-e_f"))
    }

    @Test
    fun parser_rejectsLookAlikeHosts() {
        val bad = listOf(
            "https://evilyoutube.com/watch?v=$id",
            "https://www.evilyoutube.com/watch?v=$id",
            "https://notyoutu.be/$id",
            "https://youtu.be.evil.example/$id",
            "https://youtube.com.evil.example/watch?v=$id",
            "https://fakeyoutube-nocookie.com/embed/$id",
            "https://evil.example/youtube.com/watch?v=$id",
            "https://evil.example/?u=https://www.youtube.com/watch?v=$id",
            "https://evil.example/watch?v=$id",
            "https://m.youtube.com.attacker.net/shorts/$id"
        )
        for (url in bad) {
            assertNull("Expected rejection for $url", extract(url))
            assertNull(YouTubeDataApiClient.directTrackFromUrl(url))
        }
    }

    @Test
    fun parser_requiresExactElevenCharIdsWithoutTruncation() {
        val bad = listOf(
            "https://www.youtube.com/watch?v=" + id + "X",
            "https://www.youtube.com/watch?v=" + id + "extra",
            "https://youtu.be/" + id + "Z",
            "https://www.youtube.com/shorts/" + id + "1",
            "https://www.youtube.com/live/" + id + "abc",
            "https://www.youtube.com/embed/" + id + "QQ",
            "https://www.youtube-nocookie.com/embed/" + id + "0",
            "https://www.youtube.com/v/" + id + "9",
            "https://www.youtube.com/watch?v=short",
            "https://www.youtube.com/watch?v=" + id + "!",
            "https://www.youtube.com/watch?v=",
            "https://www.youtube.com/watch?list=RD$id",
            "https://www.youtube.com/watch?v=$id&v=$id",
            "https://www.youtube.com/channel/UCdQw4w9WgXcQ",
            "https://youtu.be/",
            "https://www.youtube.com/live/",
            "ftp://www.youtube.com/watch?v=$id",
            "javascript://www.youtube.com/watch?v=$id",
            "midnight city m83",
            ""
        )
        for (url in bad) assertNull("Expected rejection for '$url'", extract(url))
    }

    @Test
    fun parser_directTrackUsesCanonicalId() {
        val track = YouTubeDataApiClient.directTrackFromUrl("https://www.youtube.com/live/$id")
        assertNotNull(track)
        assertEquals("yt:$id", track!!.id)
    }

    // ---------------- HTTP error classification ----------------

    private fun quotaBody(reason: String) =
        "{\"error\":{\"code\":403,\"message\":\"quota\",\"errors\":[{\"reason\":\"$reason\"}]}}"

    @Test
    fun errors_classify429RateLimitAndQuota() {
        assertEquals(ApiErrorKind.RATE_LIMITED, YouTubeDataApiClient.classifyHttpError(429, null))
        assertEquals(ApiErrorKind.RATE_LIMITED, YouTubeDataApiClient.classifyHttpError(429, quotaBody("rateLimitExceeded")))
        assertEquals(ApiErrorKind.QUOTA_EXCEEDED, YouTubeDataApiClient.classifyHttpError(429, quotaBody("quotaExceeded")))
    }

    @Test
    fun errors_distinguish403QuotaFrom403Forbidden() {
        assertEquals(ApiErrorKind.QUOTA_EXCEEDED, YouTubeDataApiClient.classifyHttpError(403, quotaBody("quotaExceeded")))
        assertEquals(ApiErrorKind.QUOTA_EXCEEDED, YouTubeDataApiClient.classifyHttpError(403, quotaBody("dailyLimitExceeded")))
        assertEquals(ApiErrorKind.FORBIDDEN, YouTubeDataApiClient.classifyHttpError(403, quotaBody("forbidden")))
        assertEquals(ApiErrorKind.FORBIDDEN, YouTubeDataApiClient.classifyHttpError(403, ""))
        assertEquals(ApiErrorKind.FORBIDDEN, YouTubeDataApiClient.classifyHttpError(403, null))
    }

    @Test
    fun errors_classifyOtherStatuses() {
        assertEquals(ApiErrorKind.NOT_FOUND, YouTubeDataApiClient.classifyHttpError(404, null))
        assertEquals(ApiErrorKind.SERVER_ERROR, YouTubeDataApiClient.classifyHttpError(500, null))
        assertEquals(ApiErrorKind.SERVER_ERROR, YouTubeDataApiClient.classifyHttpError(503, null))
        assertEquals(ApiErrorKind.OTHER, YouTubeDataApiClient.classifyHttpError(400, null))
    }

    @Test
    fun errors_messagesAreFriendlyAndNeverLeakKeysOrBodies() {
        val leaky = "{\"error\":{\"message\":\"API key AIzaSyFAKEFAKEFAKEFAKEFAKEFAKE not valid\"}}"
        for (code in listOf(400, 403, 404, 429, 500, 503)) {
            val msg = YouTubeDataApiClient.httpErrorMessage(code, leaky)
            assertTrue("message should name HTTP $code: $msg", msg.contains("HTTP $code"))
            assertFalse(msg.contains("AIza"))
            assertFalse(msg.contains("not valid"))
            assertFalse(msg.contains("{"))
        }
        assertTrue(YouTubeDataApiClient.httpErrorMessage(429, null).contains("rate limit"))
        assertTrue(YouTubeDataApiClient.httpErrorMessage(403, quotaBody("quotaExceeded")).contains("quota"))
        assertTrue(YouTubeDataApiClient.httpErrorMessage(403, "{}").contains("forbidden"))
    }

    private class StubApi(private val code: Int, private val body: String) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val url: HttpUrl = chain.request().url
            return Response.Builder()
                .request(chain.request().newBuilder().url(url).build())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
    }

    private fun client(code: Int, body: String) = YouTubeDataApiClient(
        OkHttpClient.Builder().addInterceptor(StubApi(code, body)).build(),
        apiKeyProvider = { "TEST" }
    )

    @Test
    fun client_surfaces429AsRateLimitFailure() = runBlocking {
        val r = client(429, "{}").searchMusicVideos("anything")
        assertTrue(r.isFailure)
        val msg = r.exceptionOrNull()!!.message!!
        assertTrue(msg.contains("HTTP 429"))
        assertTrue(msg.contains("rate limit"))
    }

    @Test
    fun client_surfaces403QuotaAnd403ForbiddenDistinctly() = runBlocking {
        val quota = client(403, quotaBody("quotaExceeded")).getTrendingMusicVideos()
        assertTrue(quota.isFailure)
        assertTrue(quota.exceptionOrNull()!!.message!!.contains("HTTP 403"))
        assertTrue(quota.exceptionOrNull()!!.message!!.contains("quota"))

        val forbidden = client(403, quotaBody("keyInvalid")).searchMusicVideos("anything")
        assertTrue(forbidden.isFailure)
        assertTrue(forbidden.exceptionOrNull()!!.message!!.contains("HTTP 403"))
        assertTrue(forbidden.exceptionOrNull()!!.message!!.contains("forbidden"))
    }

    @Test
    fun client_metadataBatchUsesClassifiedErrors() = runBlocking {
        val r = client(429, "{}").getVideoMetadataBatch(listOf(id))
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("HTTP 429"))
    }
}
