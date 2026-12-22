package com.vibevault.app.core.network

import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Free, legal public Audius REST API client with automatic discovery-node selection
 * and fallback. Streams play natively via Media3/ExoPlayer with foreground audio & DSP.
 */
class AudiusApiClient(
    private val httpClient: OkHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val appName: String = "VibeVault"
) {
    private val hostMutex = Mutex()
    @Volatile
    private var cachedHost: String? = null

    private val fallbackHosts = listOf(
        "https://discoveryprovider.audius.co",
        "https://discoveryprovider2.audius.co",
        "https://discoveryprovider3.audius.co"
    )

    suspend fun getTrendingTracks(limit: Int = 20): Result<List<Track>> = withContext(Dispatchers.IO) {
        executeWithHostFallback { host ->
            val url = "$host/v1/tracks/trending".toHttpUrl().newBuilder()
                .addQueryParameter("app_name", appName)
                .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
                .build()
            parseTrackList(host, fetchBody(url.toString()))
        }
    }

    suspend fun searchTracks(query: String, limit: Int = 20): Result<List<Track>> = withContext(Dispatchers.IO) {
        executeWithHostFallback { host ->
            val url = "$host/v1/tracks/search".toHttpUrl().newBuilder()
                .addQueryParameter("query", query)
                .addQueryParameter("app_name", appName)
                .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
                .build()
            parseTrackList(host, fetchBody(url.toString()))
        }
    }

    private suspend fun resolveHost(): String {
        cachedHost?.let { return it }
        return hostMutex.withLock {
            cachedHost?.let { return it }
            val discovered = runCatching {
                val body = fetchBody("https://api.audius.co")
                json.parseToJsonElement(body).jsonObject["data"]
                    ?.jsonArray
                    ?.firstOrNull()
                    ?.jsonPrimitive
                    ?.content
            }.getOrNull()
            val chosen = discovered?.trimEnd('/') ?: fallbackHosts.first()
            cachedHost = chosen
            chosen
        }
    }

    private suspend fun <T> executeWithHostFallback(block: (String) -> T): Result<T> {
        val primary = resolveHost()
        val candidates = (listOf(primary) + fallbackHosts).distinct()
        var lastError: Throwable? = null
        for (host in candidates) {
            val attempt = runCatching { block(host) }
            if (attempt.isSuccess) {
                cachedHost = host
                return attempt
            }
            lastError = attempt.exceptionOrNull()
        }
        return Result.failure(lastError ?: IllegalStateException("All Audius discovery nodes failed"))
    }

    private fun fetchBody(url: String): String {
        val req = Request.Builder().url(url).header("Accept", "application/json").build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Audius API HTTP ${resp.code} for $url")
            return resp.body?.string().orEmpty()
        }
    }

    private fun parseTrackList(host: String, body: String): List<Track> {
        val data = json.parseToJsonElement(body).jsonObject["data"]?.jsonArray.orEmpty()
        return data.mapNotNull { el -> parseTrack(host, el.jsonObject) }
    }

    private fun parseTrack(host: String, obj: JsonObject): Track? {
        val id = obj["id"]?.jsonPrimitive?.content ?: return null
        val title = obj["title"]?.jsonPrimitive?.content ?: return null
        val user = obj["user"]?.jsonObject
        val artist = user?.get("name")?.jsonPrimitive?.content
            ?: user?.get("handle")?.jsonPrimitive?.content
            ?: "Audius Artist"
        val durationSec = obj["duration"]?.jsonPrimitive?.longOrNull ?: 0L
        val artworkObj = obj["artwork"]?.jsonObject
        val artworkUrl = artworkObj?.get("480x480")?.jsonPrimitive?.content
            ?: artworkObj?.get("1000x1000")?.jsonPrimitive?.content
            ?: artworkObj?.get("150x150")?.jsonPrimitive?.content
        val genre = obj["genre"]?.jsonPrimitive?.content
        val streamUrl = "$host/v1/tracks/$id/stream?app_name=$appName"

        return Track(
            id = Track.canonicalId(TrackSource.AUDIUS, id),
            source = TrackSource.AUDIUS,
            externalId = id,
            title = title,
            artist = artist,
            durationMs = durationSec * 1000L,
            artworkUrl = artworkUrl,
            streamUrl = streamUrl,
            hasVideo = false,
            genre = genre
        )
    }
}
