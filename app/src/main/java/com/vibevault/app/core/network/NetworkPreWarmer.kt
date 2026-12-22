package com.vibevault.app.core.network

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress

/**
 * Startup DNS + TLS/HTTP2 pre-warming. Resolves every host VibeVault talks to and opens
 * (or reuses pooled) connections ahead of time, so the first search, first thumbnail and
 * the YouTube IFrame player skip cold DNS + TCP + TLS handshakes.
 *
 * Always runs on [Dispatchers.IO], never blocks the main thread, and silently swallows
 * every offline / timeout failure.
 */
object NetworkPreWarmer {

    /** Hosts used by the YouTube Data API, the IFrame player, and thumbnails / channel art. */
    val HOSTS: List<String> = listOf(
        "www.googleapis.com",
        "www.youtube.com",
        "i.ytimg.com",
        "yt3.ggpht.com"
    )

    data class HostResult(val host: String, val dnsResolved: Boolean, val connectionWarmed: Boolean)

    /**
     * Fire-and-forget friendly pre-warm. Returns per-host results; never throws
     * (except for cancellation of the calling coroutine).
     */
    suspend fun preWarm(
        client: OkHttpClient,
        hosts: List<String> = HOSTS,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        dnsResolver: (String) -> Unit = { host -> InetAddress.getAllByName(host) }
    ): List<HostResult> = withContext(dispatcher) {
        coroutineScope {
            hosts.map { host ->
                async {
                    val dns = runCatching { dnsResolver(host) }.isSuccess
                    val warmed = dns && runCatching { warmConnection(client, host) }.getOrDefault(false)
                    HostResult(host, dns, warmed)
                }
            }.awaitAll()
        }
    }

    /**
     * Opens a connection with a tiny HEAD request. Any HTTP status (even 404/405) proves the
     * DNS + TCP + TLS (+ HTTP/2) handshake completed and the socket is now pooled.
     */
    private fun warmConnection(client: OkHttpClient, host: String): Boolean {
        val request = Request.Builder()
            .url("https://" + host + "/")
            .head()
            .build()
        return client.newCall(request).execute().use { true }
    }
}
