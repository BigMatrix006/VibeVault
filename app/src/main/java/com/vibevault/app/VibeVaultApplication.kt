package com.vibevault.app

import android.app.Application
import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.request.ImageRequest
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.vibevault.app.core.agent.AgentMemoryStore
import com.vibevault.app.core.billing.PlayBillingManager
import com.vibevault.app.core.entitlement.EntitlementManager
import com.vibevault.app.core.entitlement.SharedPreferencesEntitlementStore
import com.vibevault.app.core.data.OfflineMediaRepository
import com.vibevault.app.core.location.DeviceRegionResolver
import com.vibevault.app.core.data.OnlineMusicRepository
import com.vibevault.app.core.data.local.VibeVaultDatabase
import com.vibevault.app.core.network.NetworkClientFactory
import com.vibevault.app.core.network.NetworkPreWarmer
import com.vibevault.app.core.network.YouTubeDataApiClient
import com.vibevault.app.core.playback.PlaybackController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("vibevault_prefs", Context.MODE_PRIVATE)

    /** One shared, latency-tuned HTTP/2 client for the YouTube Data API and Coil image loading. */
    val httpClient: OkHttpClient = NetworkClientFactory.create(appContext)

    val database: VibeVaultDatabase = VibeVaultDatabase.build(appContext)
    val youtubeClient = YouTubeDataApiClient(
        httpClient = httpClient,
        apiKeyProvider = {
            prefs.getString("youtube_api_key", null)?.trim().takeUnless { it.isNullOrEmpty() }
                ?: BuildConfig.YOUTUBE_API_KEY
        }
    )
    val repository = OnlineMusicRepository(database.dao(), youtubeClient)
    val offlineMediaRepository = OfflineMediaRepository(appContext, database.dao(), httpClient)
    val agentMemoryStore = AgentMemoryStore(appContext)
    /** Zero-permission country/city detection (carrier/SIM ISO, locale, time zone). */
    val deviceRegion = DeviceRegionResolver.resolve(appContext)
    /** Shared entitlement state (Admin Free, Pro, QA preview) used by UI and Play Billing. */
    val entitlementManager = EntitlementManager(SharedPreferencesEntitlementStore(appContext))

    /** Google Play Billing 9.2.1 for VibeVault Pro; fails soft on sideloaded / unconfigured installs. */
    val playBillingManager = PlayBillingManager(appContext, entitlementManager)

    val playbackController = PlaybackController(repository).apply {
        restoreVideoEnhancement(com.vibevault.app.core.playback.VideoEnhancementPrefs.load(prefs))
        setVideoEnhancementPersistence { cfg ->
            com.vibevault.app.core.playback.VideoEnhancementPrefs.save(prefs, cfg)
        }
        setThumbnailPreloader { url ->
            Coil.imageLoader(appContext).enqueue(
                ImageRequest.Builder(appContext)
                    .data(url)
                    .build()
            )
        }
    }
}

class VibeVaultApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @androidx.webkit.WebViewCompat.ExperimentalAsyncStartUp
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        preWarmNetworkConnections()
        runCatching { container.playBillingManager.start() }
        warmUpYouTubeWebView()
    }

    /**
     * ToS-compliant YouTube IFrame cold-start warmup: asynchronously starts Chromium for the WebView
     * provider off the critical path, then preconnects the default WebView profile to youtube.com
     * (DNS + TLS only). Feature-gated and fully guarded; unsupported WebView providers are a no-op.
     */
    @androidx.webkit.WebViewCompat.ExperimentalAsyncStartUp
    private fun warmUpYouTubeWebView() {
        runCatching {
            val config = androidx.webkit.WebViewStartUpConfig.Builder(java.util.concurrent.Executors.newSingleThreadExecutor()).build()
            androidx.webkit.WebViewCompat.startUpWebView(
                this,
                config,
                object : androidx.webkit.WebViewCompat.WebViewStartUpCallback {
                    @androidx.webkit.Profile.ExperimentalPreconnect
                    override fun onSuccess(result: androidx.webkit.WebViewStartUpResult) {
                        preconnectYouTubeProfile()
                    }
                }
            )
        }
    }

    @androidx.webkit.Profile.ExperimentalPreconnect
    private fun preconnectYouTubeProfile() {
        runCatching {
            if (!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.MULTI_PROFILE)) return
            val profile = androidx.webkit.ProfileStore.getInstance()
                .getProfile(androidx.webkit.Profile.DEFAULT_PROFILE_NAME) ?: return
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.PRECONNECT)) {
                profile.preconnect(YOUTUBE_PRECONNECT_ORIGIN)
            }
        }
    }

    /**
     * Fast image loading: reuse the shared HTTP/2 client (16 concurrent requests per host),
     * keep a generous memory + disk cache, and ignore server cache headers because YouTube
     * thumbnail URLs are immutable per videoId.
     */
    override fun newImageLoader(): ImageLoader = buildImageLoader(this, container.httpClient)

    /** Background DNS + TLS/HTTP2 pre-warm for every host the app uses; never blocks startup. */
    private fun preWarmNetworkConnections() {
        appScope.launch {
            runCatching { NetworkPreWarmer.preWarm(container.httpClient) }
        }
    }

    companion object {
        const val YOUTUBE_PRECONNECT_ORIGIN = "https://www.youtube.com"
        const val IMAGE_MEMORY_CACHE_PERCENT = 0.25
        const val IMAGE_DISK_CACHE_BYTES = 100L * 1024L * 1024L
        const val IMAGE_DISK_CACHE_DIR = "image_cache"

        fun buildImageLoader(context: Context, httpClient: OkHttpClient): ImageLoader {
            val appContext = context.applicationContext
            return ImageLoader.Builder(appContext)
                .okHttpClient { httpClient }
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(IMAGE_MEMORY_CACHE_PERCENT)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(appContext.cacheDir.resolve(IMAGE_DISK_CACHE_DIR))
                        .maxSizeBytes(IMAGE_DISK_CACHE_BYTES)
                        .build()
                }
                .respectCacheHeaders(false)
                .crossfade(true)
                .build()
        }
    }
}
