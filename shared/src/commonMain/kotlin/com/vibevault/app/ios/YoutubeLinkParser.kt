package com.vibevault.app.ios

/**
 * Extracts an 11-character YouTube video ID from watch, share, embed, shorts, and music URLs.
 */
object YoutubeLinkParser {
    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
    private val PATTERNS = listOf(
        Regex("""(?:youtube\.com/watch\?(?:[^#]*&)?v=|youtube\.com/embed/|youtube\.com/shorts/|youtube\.com/live/|youtu\.be/|music\.youtube\.com/watch\?(?:[^#]*&)?v=)([A-Za-z0-9_-]{11})"""),
        Regex("""^[A-Za-z0-9_-]{11}$""")
    )

    fun videoId(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (VIDEO_ID.matches(trimmed)) return trimmed
        for (pattern in PATTERNS) {
            val match = pattern.find(trimmed) ?: continue
            val id = match.groupValues.getOrNull(1)?.ifBlank { match.value } ?: continue
            if (VIDEO_ID.matches(id)) return id
        }
        return null
    }

    fun watchUrl(videoId: String): String? {
        val id = videoId.trim()
        if (!VIDEO_ID.matches(id)) return null
        return "https://www.youtube.com/watch?v=$id"
    }

    fun embedUrl(videoId: String, autoplay: Boolean): String? {
        val id = videoId.trim()
        if (!VIDEO_ID.matches(id)) return null
        val play = if (autoplay) "1" else "0"
        return "https://www.youtube.com/embed/$id?playsinline=1&rel=0&modestbranding=1&autoplay=$play"
    }

    fun oEmbedUrl(videoId: String): String? {
        val watch = watchUrl(videoId) ?: return null
        return "https://www.youtube.com/oembed?url=$watch&format=json"
    }
}
