package com.vibevault.app.core.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.vibevault.app.core.data.local.VibeVaultDao
import com.vibevault.app.core.data.local.toDomain
import com.vibevault.app.core.data.local.toEntity
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.Locale
import java.util.UUID

/**
 * Pure JVM validator for direct MP3 / MP4 URLs.
 * Enforces HTTPS-only and strictly blocks YouTube domains so VibeVault remains 100% YouTube
 * Developer Policy and Google Play compliant.
 */
object OfflineUrlValidator {
    const val YOUTUBE_REJECT_MESSAGE =
        "YouTube videos play online only. Paste a direct MP3 or MP4 file link, or import from your device."
    const val INVALID_URL_MESSAGE =
        "Enter a valid HTTPS link to a direct MP3 or MP4 file."
    const val NON_HTTPS_MESSAGE =
        "Only secure HTTPS direct media links are supported."

    private val BLOCKED_YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "youtu.be",
        "googlevideo.com",
        "music.youtube.com",
        "youtube-nocookie.com",
        "ytimg.com"
    )

    sealed class ValidationResult {
        data class Valid(val normalizedUrl: String, val inferredIsVideo: Boolean, val suggestedName: String) : ValidationResult()
        data class Invalid(val reason: String) : ValidationResult()
    }

    fun isBlockedYouTubeHost(host: String): Boolean {
        val h = host.trim().lowercase(Locale.US).trimEnd('.')
        return BLOCKED_YOUTUBE_HOSTS.any { blocked ->
            h == blocked || h.endsWith(".$blocked")
        }
    }

    fun validateDirectMediaUrl(rawUrl: String): ValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ValidationResult.Invalid(INVALID_URL_MESSAGE)
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return ValidationResult.Invalid(INVALID_URL_MESSAGE)
        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme == "http") return ValidationResult.Invalid(NON_HTTPS_MESSAGE)
        if (scheme != "https") return ValidationResult.Invalid(INVALID_URL_MESSAGE)
        val host = uri.host?.takeIf { it.isNotBlank() }
            ?: return ValidationResult.Invalid(INVALID_URL_MESSAGE)
        if (isBlockedYouTubeHost(host)) {
            return ValidationResult.Invalid(YOUTUBE_REJECT_MESSAGE)
        }
        val path = uri.path.orEmpty()
        val lastSegment = path.substringAfterLast('/').ifBlank { "media_download" }
        val lower = lastSegment.lowercase(Locale.US)
        val isVideo = lower.endsWith(".mp4") || lower.endsWith(".m4v") || lower.endsWith(".webm")
        return ValidationResult.Valid(
            normalizedUrl = trimmed,
            inferredIsVideo = isVideo,
            suggestedName = lastSegment
        )
    }

    fun isSupportedMediaContentType(contentType: String?, fileName: String): Boolean {
        val ct = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        if (ct.startsWith("audio/") || ct == "video/mp4" || ct == "video/webm" || ct == "application/mp4") {
            return true
        }
        val lower = fileName.lowercase(Locale.US)
        val looksMediaExt = lower.endsWith(".mp3") || lower.endsWith(".mp4") ||
            lower.endsWith(".m4a") || lower.endsWith(".aac") ||
            lower.endsWith(".wav") || lower.endsWith(".ogg")
        if (ct.isEmpty() || ct == "application/octet-stream" || ct == "binary/octet-stream") {
            return looksMediaExt
        }
        return false
    }

    fun isVideoByContentTypeOrName(contentType: String?, fileName: String): Boolean {
        val ct = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        if (ct.startsWith("video/") || ct == "application/mp4") return true
        val lower = fileName.lowercase(Locale.US)
        return lower.endsWith(".mp4") || lower.endsWith(".m4v") || lower.endsWith(".webm")
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }
}

data class OfflineDownloadProgress(
    val isDownloading: Boolean = false,
    val fileName: String = "",
    val progress: Float = 0f,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val errorMessage: String? = null
)

/**
 * Manages user-imported local MP3/MP4 files (via Android Storage Access Framework — zero storage
 * permissions required) and direct HTTPS MP3/MP4 file downloads into app-private storage.
 */
class OfflineMediaRepository(
    private val context: Context,
    private val dao: VibeVaultDao,
    private val httpClient: OkHttpClient
) {
    private val appContext = context.applicationContext
    private val mediaDir: File
        get() = File(appContext.filesDir, OFFLINE_MEDIA_DIR).apply { if (!exists()) mkdirs() }

    private val _downloadProgress = MutableStateFlow(OfflineDownloadProgress())
    val downloadProgress: StateFlow<OfflineDownloadProgress> = _downloadProgress.asStateFlow()

    fun observeOfflineTracks(): Flow<List<Track>> =
        dao.observeOfflineTracks().map { list -> list.map { it.toDomain() } }

    fun clearDownloadError() {
        _downloadProgress.value = _downloadProgress.value.copy(errorMessage = null)
    }

    fun getFileSizeBytes(track: Track): Long {
        val path = track.localFilePath ?: return 0L
        return runCatching { File(path).length() }.getOrDefault(0L)
    }

    suspend fun importFromUri(uri: Uri): Result<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = appContext.contentResolver
            val mimeType = resolver.getType(uri)
            val displayName = resolveDisplayName(uri) ?: "Offline Track"
            val isVideo = OfflineUrlValidator.isVideoByContentTypeOrName(mimeType, displayName)
            val ext = if (isVideo) "mp4" else "mp3"
            val token = UUID.randomUUID().toString()
            val partFile = File(mediaDir, "$token.$ext.part")
            val targetFile = File(mediaDir, "$token.$ext")

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_FILE_BYTES) {
                            throw IllegalArgumentException("File exceeds the 250 MB offline media limit.")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: throw IllegalStateException("Could not open the selected file.")

            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }

            val track = buildOfflineTrack(token, targetFile, displayName, defaultIsVideo = isVideo)
            dao.upsertTrack(track.toEntity())
            track
        }.onFailure {
            cleanupOrphanPartFiles()
        }
    }

    suspend fun downloadDirectUrl(rawUrl: String): Result<Track> = withContext(Dispatchers.IO) {
        val validation = OfflineUrlValidator.validateDirectMediaUrl(rawUrl)
        if (validation is OfflineUrlValidator.ValidationResult.Invalid) {
            _downloadProgress.value = OfflineDownloadProgress(errorMessage = validation.reason)
            return@withContext Result.failure(IllegalArgumentException(validation.reason))
        }
        val valid = validation as OfflineUrlValidator.ValidationResult.Valid
        val cleanName = valid.suggestedName.substringBefore('?').ifBlank { "Offline Track" }
        _downloadProgress.value = OfflineDownloadProgress(
            isDownloading = true,
            fileName = cleanName,
            progress = 0f,
            bytesDownloaded = 0L,
            totalBytes = -1L,
            errorMessage = null
        )

        var partFile: File? = null
        try {
            val request = Request.Builder()
                .url(valid.normalizedUrl)
                .header("Accept", "audio/*, video/mp4, application/octet-stream")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download failed (HTTP ${response.code}).")
                }
                val finalHost = response.request.url.host
                if (OfflineUrlValidator.isBlockedYouTubeHost(finalHost)) {
                    throw IllegalArgumentException(OfflineUrlValidator.YOUTUBE_REJECT_MESSAGE)
                }
                val contentType = response.header("Content-Type")
                if (!OfflineUrlValidator.isSupportedMediaContentType(contentType, cleanName)) {
                    throw IllegalArgumentException(
                        "Link does not point to a direct MP3 or MP4 file (got ${contentType ?: "unknown type"})."
                    )
                }
                val body = response.body ?: throw IllegalStateException("Empty download response.")
                val contentLength = body.contentLength()
                if (contentLength > MAX_FILE_BYTES) {
                    throw IllegalArgumentException("File exceeds the 250 MB offline media limit.")
                }

                val isVideo = OfflineUrlValidator.isVideoByContentTypeOrName(contentType, cleanName)
                val ext = if (isVideo) "mp4" else "mp3"
                val token = UUID.randomUUID().toString()
                val tmp = File(mediaDir, "$token.$ext.part")
                partFile = tmp
                val targetFile = File(mediaDir, "$token.$ext")

                body.byteStream().use { input ->
                    FileOutputStream(tmp).use { output ->
                        val buffer = ByteArray(COPY_BUFFER_BYTES)
                        var downloaded = 0L
                        var lastEmit = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            downloaded += read
                            if (downloaded > MAX_FILE_BYTES) {
                                throw IllegalArgumentException("File exceeds the 250 MB offline media limit.")
                            }
                            output.write(buffer, 0, read)
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L) {
                                lastEmit = now
                                val pct = if (contentLength > 0L) {
                                    (downloaded.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    -1f
                                }
                                _downloadProgress.value = OfflineDownloadProgress(
                                    isDownloading = true,
                                    fileName = cleanName,
                                    progress = pct,
                                    bytesDownloaded = downloaded,
                                    totalBytes = contentLength,
                                    errorMessage = null
                                )
                            }
                        }
                        output.flush()
                    }
                }

                if (!tmp.renameTo(targetFile)) {
                    tmp.copyTo(targetFile, overwrite = true)
                    tmp.delete()
                }
                partFile = null

                val track = buildOfflineTrack(token, targetFile, cleanName, defaultIsVideo = isVideo)
                dao.upsertTrack(track.toEntity())
                _downloadProgress.value = OfflineDownloadProgress(isDownloading = false)
                Result.success(track)
            }
        } catch (t: Throwable) {
            runCatching { partFile?.delete() }
            val msg = t.message?.takeIf { it.isNotBlank() } ?: "Download failed."
            _downloadProgress.value = OfflineDownloadProgress(isDownloading = false, errorMessage = msg)
            Result.failure(t)
        }
    }

    suspend fun deleteOfflineTrack(track: Track) = withContext(Dispatchers.IO) {
        val dirCanonical = runCatching { mediaDir.canonicalPath }.getOrNull()
        track.localFilePath?.let { path ->
            runCatching {
                val f = File(path)
                if (dirCanonical == null || f.canonicalPath.startsWith(dirCanonical)) {
                    f.delete()
                }
            }
        }
        track.artworkUrl?.removePrefix("file://")?.let { artPath ->
            runCatching {
                val f = File(artPath)
                if (dirCanonical == null || f.canonicalPath.startsWith(dirCanonical)) {
                    f.delete()
                }
            }
        }
        dao.removeTrackFromQueue(track.id)
        dao.deleteTrackById(track.id)
    }

    private fun buildOfflineTrack(
        token: String,
        mediaFile: File,
        fallbackName: String,
        defaultIsVideo: Boolean
    ): Track {
        val retriever = MediaMetadataRetriever()
        var title = cleanTitleFromFilename(fallbackName)
        var artist = "Offline Library"
        var album: String? = null
        var durationMs = 0L
        var isVideo = defaultIsVideo
        var artworkUrl: String? = null

        try {
            retriever.setDataSource(mediaFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { album = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.takeIf { it > 0L }?.let { durationMs = it }
            val hasVideoMeta = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            if (hasVideoMeta != null) {
                isVideo = hasVideoMeta.equals("yes", ignoreCase = true)
            }

            val artFile = File(mediaDir, "$token.jpg")
            val embeddedBytes = runCatching { retriever.embeddedPicture }.getOrNull()
            if (embeddedBytes != null && embeddedBytes.isNotEmpty()) {
                runCatching {
                    artFile.writeBytes(embeddedBytes)
                    artworkUrl = "file://${artFile.absolutePath}"
                }
            } else if (isVideo) {
                runCatching {
                    val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.frameAtTime
                    if (frame != null) {
                        FileOutputStream(artFile).use { out ->
                            frame.compress(Bitmap.CompressFormat.JPEG, 82, out)
                        }
                        frame.recycle()
                        artworkUrl = "file://${artFile.absolutePath}"
                    }
                }
            }
        } catch (_: Throwable) {
            // Keep filename-derived metadata when a file lacks ID3/MP4 tags.
        } finally {
            runCatching { retriever.release() }
        }

        val source = if (isVideo) TrackSource.OFFLINE_VIDEO else TrackSource.OFFLINE_AUDIO
        return Track(
            id = Track.canonicalId(source, token),
            source = source,
            externalId = mediaFile.absolutePath,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artworkUrl = artworkUrl,
            hasVideo = isVideo,
            genre = if (isVideo) "Offline MP4" else "Offline MP3"
        )
    }

    private fun resolveDisplayName(uri: Uri): String? {
        val cursor = runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        }.getOrNull()
        if (cursor != null) {
            cursor.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun cleanTitleFromFilename(name: String): String {
        val base = name.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
        return base.ifEmpty { "Offline Track" }
    }

    private fun cleanupOrphanPartFiles() {
        runCatching {
            mediaDir.listFiles()?.filter { it.name.endsWith(".part") }?.forEach { it.delete() }
        }
    }

    companion object {
        const val OFFLINE_MEDIA_DIR = "offline_media"
        const val MAX_FILE_BYTES = 250L * 1024L * 1024L
        private const val COPY_BUFFER_BYTES = 16 * 1024
    }
}
