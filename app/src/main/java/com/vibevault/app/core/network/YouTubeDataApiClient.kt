package com.vibevault.app.core.network

import com.vibevault.app.BuildConfig
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Official YouTube Data API v3 client for online music & video search and trending charts.
 * Strictly compliant: metadata/search only; playback runs exclusively through
 * the visible official YouTube IFrame Player API.
 */
class YouTubeDataApiClient(
    private val httpClient: OkHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val apiKeyProvider: () -> String = { BuildConfig.YOUTUBE_API_KEY },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    // Coalesce concurrent identical requests so rapid taps / parallel mounts share one HTTP call.
    private val trendingCoalescer = InFlightRequestCoalescer<String, Result<List<Track>>>()
    private val searchCoalescer = InFlightRequestCoalescer<String, Result<List<Track>>>()
    private val metadataCoalescer = InFlightRequestCoalescer<String, Result<Map<String, Track>>>()

    fun hasConfiguredApiKey(): Boolean = apiKeyProvider().trim().isNotEmpty()

    suspend fun getTrendingMusicVideos(
        maxResults: Int = 20,
        regionCode: String = "US"
    ): Result<List<Track>> = withContext(ioDispatcher) {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Add your YouTube Data API v3 key to load live YouTube trending charts.")
            )
        }
        trendingCoalescer.run("trending|" + maxResults.coerceIn(1, 25) + "|" + regionCode) {
            fetchTrendingMusicVideos(maxResults, regionCode, apiKey)
        }
    }

    private fun fetchTrendingMusicVideos(maxResults: Int, regionCode: String, apiKey: String): Result<List<Track>> =
        runCatching {
            val url = "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
                .addQueryParameter("part", "snippet,contentDetails,status")
                .addQueryParameter("chart", "mostPopular")
                .addQueryParameter("videoCategoryId", "10") // Music
                .addQueryParameter("regionCode", regionCode)
                .addQueryParameter("maxResults", maxResults.coerceIn(1, 25).toString())
                .addQueryParameter("fields", VIDEOS_TRENDING_FIELDS)
                .addQueryParameter("key", apiKey)
                .build()

            val body = httpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) error("YouTube Data API error: HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }

            val items = json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty()
            items.mapNotNull { el ->
                val obj = el.jsonObject
                val videoId = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val embeddable = obj["status"]?.jsonObject?.get("embeddable")?.jsonPrimitive?.content
                if (embeddable == "false") return@mapNotNull null
                val snippet = obj["snippet"]?.jsonObject ?: return@mapNotNull null
                val title = snippet["title"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val channel = snippet["channelTitle"]?.jsonPrimitive?.content ?: "YouTube"
                val thumbs = snippet["thumbnails"]?.jsonObject
                val artwork = thumbs?.get("high")?.jsonObject?.get("url")?.jsonPrimitive?.content
                    ?: thumbs?.get("medium")?.jsonObject?.get("url")?.jsonPrimitive?.content
                    ?: thumbs?.get("default")?.jsonObject?.get("url")?.jsonPrimitive?.content
                val iso = obj["contentDetails"]?.jsonObject?.get("duration")?.jsonPrimitive?.content.orEmpty()

                Track(
                    id = Track.canonicalId(TrackSource.YOUTUBE, videoId),
                    source = TrackSource.YOUTUBE,
                    externalId = videoId,
                    title = htmlUnescape(title),
                    artist = htmlUnescape(channel),
                    durationMs = parseIso8601DurationMs(iso),
                    artworkUrl = artwork,
                    hasVideo = true
                )
            }
        }

    suspend fun searchMusicVideos(
        query: String,
        maxResults: Int = 20
    ): Result<List<Track>> = withContext(ioDispatcher) {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Add your YouTube Data API v3 key to search YouTube, or paste any YouTube link.")
            )
        }
        searchCoalescer.run("search|" + maxResults.coerceIn(1, 25) + "|" + query.trim()) {
            fetchSearchMusicVideos(query, maxResults, apiKey)
        }
    }

    private suspend fun fetchSearchMusicVideos(query: String, maxResults: Int, apiKey: String): Result<List<Track>> =
        runCatching {
            val searchUrl = "https://www.googleapis.com/youtube/v3/search".toHttpUrl().newBuilder()
                .addQueryParameter("part", "snippet")
                .addQueryParameter("type", "video")
                .addQueryParameter("videoCategoryId", "10") // Music
                .addQueryParameter("videoEmbeddable", "true")
                .addQueryParameter("maxResults", maxResults.coerceIn(1, 25).toString())
                .addQueryParameter("q", query)
                .addQueryParameter("fields", SEARCH_FIELDS)
                .addQueryParameter("key", apiKey)
                .build()

            val body = httpClient.newCall(Request.Builder().url(searchUrl).build()).execute().use { resp ->
                if (!resp.isSuccessful) error("YouTube Data API error: HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }

            val items = json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty()
            val rawTracks = items.mapNotNull { el ->
                val obj = el.jsonObject
                val videoId = obj["id"]?.jsonObject?.get("videoId")?.jsonPrimitive?.content ?: return@mapNotNull null
                val snippet = obj["snippet"]?.jsonObject ?: return@mapNotNull null
                val title = snippet["title"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val channel = snippet["channelTitle"]?.jsonPrimitive?.content ?: "YouTube"
                val thumbs = snippet["thumbnails"]?.jsonObject
                val artwork = thumbs?.get("high")?.jsonObject?.get("url")?.jsonPrimitive?.content
                    ?: thumbs?.get("medium")?.jsonObject?.get("url")?.jsonPrimitive?.content
                    ?: thumbs?.get("default")?.jsonObject?.get("url")?.jsonPrimitive?.content

                Track(
                    id = Track.canonicalId(TrackSource.YOUTUBE, videoId),
                    source = TrackSource.YOUTUBE,
                    externalId = videoId,
                    title = htmlUnescape(title),
                    artist = htmlUnescape(channel),
                    artworkUrl = artwork,
                    hasVideo = true
                )
            }

            val durations = fetchDurationsMs(rawTracks.map { it.externalId }, apiKey)
            rawTracks.map { t -> t.copy(durationMs = durations[t.externalId] ?: 0L) }
        }

    private fun fetchDurationsMs(videoIds: List<String>, apiKey: String): Map<String, Long> {
        if (videoIds.isEmpty()) return emptyMap()
        return runCatching {
            val url = "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
                .addQueryParameter("part", "contentDetails")
                .addQueryParameter("id", videoIds.joinToString(","))
                .addQueryParameter("fields", VIDEOS_DURATION_FIELDS)
                .addQueryParameter("key", apiKey)
                .build()
            val body = httpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyMap()
                resp.body?.string().orEmpty()
            }
            val items = json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty()
            items.mapNotNull { el ->
                val obj = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val iso = obj["contentDetails"]?.jsonObject?.get("duration")?.jsonPrimitive?.content
                    ?: return@mapNotNull null
                id to parseIso8601DurationMs(iso)
            }.toMap()
        }.getOrDefault(emptyMap())
    }


    /**
     * Batch-fetches lean snippet, duration, and embeddable metadata for up to 25 YouTube video IDs.
     * Used to enrich pasted YouTube URLs and pre-warm upcoming queue tracks.
     */
    suspend fun getVideoMetadataBatch(videoIds: List<String>): Result<Map<String, Track>> =
        withContext(ioDispatcher) {
            val cleanIds = videoIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(25)
            if (cleanIds.isEmpty()) return@withContext Result.success(emptyMap())
            val apiKey = apiKeyProvider().trim()
            if (apiKey.isEmpty()) return@withContext Result.success(emptyMap())
            metadataCoalescer.run("meta|" + cleanIds.joinToString(",")) {
                runCatching {
                    val url = "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
                        .addQueryParameter("part", "snippet,contentDetails,status")
                        .addQueryParameter("id", cleanIds.joinToString(","))
                        .addQueryParameter("fields", VIDEOS_TRENDING_FIELDS)
                        .addQueryParameter("key", apiKey)
                        .build()
                    val body = httpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                        if (!resp.isSuccessful) error("YouTube Data API error: HTTP ${resp.code}")
                        resp.body?.string().orEmpty()
                    }
                    val items = json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty()
                    items.mapNotNull { el ->
                        val obj = el.jsonObject
                        val videoId = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val embeddable = obj["status"]?.jsonObject?.get("embeddable")?.jsonPrimitive?.content
                        if (embeddable == "false") return@mapNotNull null
                        val snippet = obj["snippet"]?.jsonObject ?: return@mapNotNull null
                        val title = snippet["title"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val channel = snippet["channelTitle"]?.jsonPrimitive?.content ?: "YouTube"
                        val thumbs = snippet["thumbnails"]?.jsonObject
                        val artwork = thumbs?.get("high")?.jsonObject?.get("url")?.jsonPrimitive?.content
                            ?: thumbs?.get("medium")?.jsonObject?.get("url")?.jsonPrimitive?.content
                            ?: thumbs?.get("default")?.jsonObject?.get("url")?.jsonPrimitive?.content
                        val iso = obj["contentDetails"]?.jsonObject?.get("duration")?.jsonPrimitive?.content.orEmpty()
                        videoId to Track(
                            id = Track.canonicalId(TrackSource.YOUTUBE, videoId),
                            source = TrackSource.YOUTUBE,
                            externalId = videoId,
                            title = htmlUnescape(title),
                            artist = htmlUnescape(channel),
                            durationMs = parseIso8601DurationMs(iso),
                            artworkUrl = artwork,
                            hasVideo = true
                        )
                    }.toMap()
                }
            }
        }

    /**
     * Warms upcoming track thumbnail URLs into the shared OkHttp disk cache so artwork appears
     * instantaneously when advancing to the next queue track. Never throws.
     */
    suspend fun preWarmThumbnailUrls(urls: List<String>) = withContext(ioDispatcher) {
        urls.mapNotNull { it.trim().takeIf { u -> u.startsWith("https://") } }
            .distinct()
            .take(4)
            .forEach { url ->
                runCatching {
                    httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                        resp.body?.bytes()
                    }
                }
            }
    }

    companion object {
        /**
         * Google partial-response projections: request ONLY the JSON keys this client parses,
         * shrinking payloads by ~70-90% and cutting transfer + parse time.
         */
        const val SEARCH_FIELDS =
            "items(id/videoId,snippet(title,channelTitle,thumbnails(high/url,medium/url,default/url)))"
        const val VIDEOS_TRENDING_FIELDS =
            "items(id,snippet(title,channelTitle,thumbnails(high/url,medium/url,default/url)),contentDetails/duration,status/embeddable)"
        const val VIDEOS_DURATION_FIELDS = "items(id,contentDetails/duration)"

        private val ISO_DURATION_REGEX = Regex("""^PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?$""")

        private val YT_URL_PATTERNS = listOf(
            Regex("""(?:https?://)?(?:www\.|m\.|music\.)?youtube\.com/watch\?(?:[^#]*&)?v=([A-Za-z0-9_-]{11})"""),
            Regex("""(?:https?://)?youtu\.be/([A-Za-z0-9_-]{11})"""),
            Regex("""(?:https?://)?(?:www\.|m\.)?youtube\.com/(?:shorts|embed)/([A-Za-z0-9_-]{11})""")
        )

        fun extractVideoIdFromUrl(input: String): String? {
            val trimmed = input.trim()
            for (pattern in YT_URL_PATTERNS) {
                val match = pattern.find(trimmed)
                if (match != null) return match.groupValues[1]
            }
            return null
        }

        fun directTrackFromUrl(input: String): Track? {
            val videoId = extractVideoIdFromUrl(input) ?: return null
            return Track(
                id = Track.canonicalId(TrackSource.YOUTUBE, videoId),
                source = TrackSource.YOUTUBE,
                externalId = videoId,
                title = "YouTube Video ($videoId)",
                artist = "YouTube",
                artworkUrl = "https://img.youtube.com/vi/$videoId/hqdefault.jpg",
                hasVideo = true
            )
        }

        fun parseIso8601DurationMs(iso: String): Long {
            val m = ISO_DURATION_REGEX.matchEntire(iso.trim()) ?: return 0L
            val hours = m.groupValues[1].toLongOrNull() ?: 0L
            val minutes = m.groupValues[2].toLongOrNull() ?: 0L
            val seconds = m.groupValues[3].toLongOrNull() ?: 0L
            return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L
        }

        private fun htmlUnescape(text: String): String = text
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }
}
