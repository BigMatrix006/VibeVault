package com.vibevault.app.ios

import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses official YouTube Data API v3 and oEmbed JSON into [Track] models.
 */
object YoutubeApiParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseTrending(body: String): List<Track> {
        val items = items(body)
        return items.mapNotNull { element ->
            val obj = element.jsonObject
            val videoId = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val embeddable = obj["status"]?.jsonObject?.get("embeddable")?.jsonPrimitive?.contentOrNull
            if (embeddable == "false") return@mapNotNull null
            trackFromSnippet(
                videoId = videoId,
                snippet = obj["snippet"]?.jsonObject,
                durationIso = obj["contentDetails"]?.jsonObject?.get("duration")?.jsonPrimitive?.contentOrNull
            )
        }
    }

    fun parseSearch(body: String): List<Track> {
        val items = items(body)
        return items.mapNotNull { element ->
            val obj = element.jsonObject
            val videoId = obj["id"]?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            trackFromSnippet(
                videoId = videoId,
                snippet = obj["snippet"]?.jsonObject,
                durationIso = null
            )
        }
    }

    fun parseVideoDetails(body: String): Map<String, Track> {
        return parseTrending(body).associateBy { it.externalId }
    }

    fun parseOEmbed(body: String, videoId: String): Track? {
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (title.isEmpty()) return null
        val artist = obj["author_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { "YouTube" }
        val artwork = obj["thumbnail_url"]?.jsonPrimitive?.contentOrNull
        return Track.youtube(
            externalId = videoId,
            title = htmlUnescape(title),
            artist = htmlUnescape(artist),
            artworkUrl = artwork
        )
    }

    fun applyDurations(tracks: List<Track>, details: Map<String, Track>): List<Track> =
        tracks.map { track ->
            val detail = details[track.externalId] ?: return@map track
            track.copy(
                durationMs = if (detail.durationMs > 0L) detail.durationMs else track.durationMs,
                artworkUrl = detail.artworkUrl ?: track.artworkUrl,
                title = detail.title.ifBlank { track.title },
                artist = detail.artist.ifBlank { track.artist }
            )
        }

    fun parseIso8601DurationMs(iso: String): Long {
        if (iso.isBlank()) return 0L
        val match = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""").matchEntire(iso.trim()) ?: return 0L
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        val seconds = match.groupValues[3].toLongOrNull() ?: 0L
        return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L
    }

    private fun items(body: String): JsonArray {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return JsonArray(emptyList())
        return root["items"]?.jsonArray ?: JsonArray(emptyList())
    }

    private fun trackFromSnippet(videoId: String, snippet: JsonObject?, durationIso: String?): Track? {
        if (snippet == null) return null
        val title = snippet["title"]?.jsonPrimitive?.contentOrNull ?: return null
        val channel = snippet["channelTitle"]?.jsonPrimitive?.contentOrNull ?: "YouTube"
        val thumbs = snippet["thumbnails"]?.jsonObject
        val artwork = thumbs?.get("high")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: thumbs?.get("medium")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: thumbs?.get("default")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
        return Track(
            id = Track.canonicalId(TrackSource.YOUTUBE, videoId),
            source = TrackSource.YOUTUBE,
            externalId = videoId,
            title = htmlUnescape(title),
            artist = htmlUnescape(channel),
            durationMs = parseIso8601DurationMs(durationIso.orEmpty()),
            artworkUrl = artwork ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
            hasVideo = true
        )
    }

    internal fun htmlUnescape(raw: String): String =
        raw.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
}
