package com.vibevault.app.core.network

import android.content.Context
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Builds the single shared, latency-tuned OkHttpClient used by EVERY network route in VibeVault:
 * YouTube Data API v3 calls (search.list, videos.list trending, videos.list duration batch)
 * and Coil thumbnail / artwork image loading.
 *
 * - HTTP/2 multiplexing keeps API calls and thumbnails on one warm TCP/TLS connection per host.
 * - A long-lived connection pool keeps sockets to googleapis / ytimg warm between requests.
 * - A widened per-host dispatcher stops thumbnails from queueing behind API calls (default is 5).
 * - Crisp timeouts fail fast instead of hanging the UI on a stalled socket.
 * - An optional HTTP disk cache serves cacheable repeat responses straight from disk.
 */
object NetworkClientFactory {

    const val MAX_IDLE_CONNECTIONS = 8
    const val KEEP_ALIVE_MINUTES = 5L
    const val MAX_REQUESTS = 64
    const val MAX_REQUESTS_PER_HOST = 16
    const val CONNECT_TIMEOUT_SECONDS = 6L
    const val READ_TIMEOUT_SECONDS = 8L
    const val WRITE_TIMEOUT_SECONDS = 6L
    const val CALL_TIMEOUT_SECONDS = 12L
    const val HTTP_CACHE_BYTES = 25L * 1024L * 1024L
    const val HTTP_CACHE_DIR = "http_cache"

    val PROTOCOLS: List<Protocol> = listOf(Protocol.HTTP_2, Protocol.HTTP_1_1)

    /** Tuned builder without any disk cache (safe for tests and non-Android callers). */
    fun newBuilder(): OkHttpClient.Builder {
        val dispatcher = Dispatcher().apply {
            maxRequests = MAX_REQUESTS
            maxRequestsPerHost = MAX_REQUESTS_PER_HOST
        }
        return OkHttpClient.Builder()
            .connectionPool(ConnectionPool(MAX_IDLE_CONNECTIONS, KEEP_ALIVE_MINUTES, TimeUnit.MINUTES))
            .protocols(PROTOCOLS)
            .dispatcher(dispatcher)
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
    }

    /** Tuned client with no disk cache. */
    fun create(): OkHttpClient = newBuilder().build()

    /** Tuned client backed by a 25 MB HTTP disk cache under [cacheDir]/http_cache. */
    fun create(cacheDir: File): OkHttpClient =
        newBuilder()
            .cache(Cache(File(cacheDir, HTTP_CACHE_DIR), HTTP_CACHE_BYTES))
            .build()

    /** Tuned client backed by the app's cache directory. */
    fun create(context: Context): OkHttpClient = create(context.applicationContext.cacheDir)
}
