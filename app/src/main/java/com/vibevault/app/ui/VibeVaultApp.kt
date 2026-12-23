package com.vibevault.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import com.vibevault.app.core.network.rememberIsOnline
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import com.vibevault.app.core.agent.AgentMessage
import com.vibevault.app.core.agent.AgentMusicSources
import com.vibevault.app.core.agent.VibeAgentEngine
import com.vibevault.app.core.location.DeviceRegion
import com.vibevault.app.ui.components.AgentFeedEntry
import com.vibevault.app.ui.components.VibeAgentFloatingWindow
import com.vibevault.app.ui.components.VibeAgentOrb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.vibevault.app.AppContainer
import com.vibevault.app.BuildConfig
import com.vibevault.app.feature.playlists.PlaylistQueueCoordinator
import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.SearchUiState
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.feature.discovery.SmartMixGenerator
import com.vibevault.app.feature.search.SearchCache
import com.vibevault.app.feature.search.SearchRankingEngine
import com.vibevault.app.ui.components.AddToPlaylistSheet
import com.vibevault.app.core.playback.PlayerDisplayMode
import com.vibevault.app.core.playback.PlayerDisplayModeTransitions
import com.vibevault.app.ui.components.YouTubePlayerOverlay
import com.vibevault.app.ui.components.QueueBottomSheet
import com.vibevault.app.ui.components.SpeedAndSleepTimerSheet
import com.vibevault.app.ui.components.VideoQualitySheet
import com.vibevault.app.ui.screens.HomeScreen
import com.vibevault.app.ui.screens.LibraryScreen
import com.vibevault.app.ui.screens.SearchScreen
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors
import com.vibevault.app.ui.theme.rememberDynamicTrackColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import android.content.ComponentName
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.vibevault.app.core.playback.VibePlaybackService
import com.vibevault.app.core.entitlement.EntitlementManager
import com.vibevault.app.core.entitlement.DownloadEligibility
import com.vibevault.app.core.entitlement.SubscriptionTier
import com.vibevault.app.core.entitlement.PlayerDownloadAction
import com.vibevault.app.ui.subscription.VibeVaultProSheet
import com.vibevault.app.core.audio.AudioEnhancerEngine
import com.vibevault.app.core.audio.AudioEnhanceStore
import com.vibevault.app.ui.components.AudioEnhanceSheet
import com.vibevault.app.core.onboarding.OnboardingManager
import com.vibevault.app.ui.onboarding.OnboardingOverlay

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun VibeVaultApp(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val playbackState by container.playbackController.playbackState.collectAsStateWithLifecycle()
    val queueState by container.playbackController.queueState.collectAsStateWithLifecycle()
    val playbackServiceContext = LocalContext.current
    DisposableEffect(playbackServiceContext) {
        VibePlaybackService.ensureStarted(playbackServiceContext)
        val sessionToken = SessionToken(
            playbackServiceContext,
            ComponentName(playbackServiceContext, VibePlaybackService::class.java)
        )
        val controllerFuture = MediaController.Builder(playbackServiceContext, sessionToken).buildAsync()
        onDispose { MediaController.releaseFuture(controllerFuture) }
    }

    val likedTracks by container.repository.observeLikedTracks().collectAsStateWithLifecycle(initialValue = emptyList())
    val recentlyPlayed by container.repository.observeRecentlyPlayed(25).collectAsStateWithLifecycle(initialValue = emptyList())
    val mostPlayed by container.repository.observeMostPlayed(20).collectAsStateWithLifecycle(initialValue = emptyList())
    val playlists by container.repository.observePlaylists().collectAsStateWithLifecycle(initialValue = emptyList())

    val likedIds = remember(likedTracks) { likedTracks.map { it.id }.toSet() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var playerDisplayMode by remember { mutableStateOf(PlayerDisplayMode.MINI) }
    val isPlayerExpanded = playerDisplayMode.isExpanded
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSpeedSleepSheet by remember { mutableStateOf(false) }
    var showVideoQualitySheet by remember { mutableStateOf(false) }
    var qualitySheetOpenedFromFullScreen by remember { mutableStateOf(false) }
    var landscapeRequestTick by remember { mutableIntStateOf(0) }
    var trackForPlaylist by remember { mutableStateOf<Track?>(null) }
    var selectedPlaylist by remember { mutableStateOf<PlaylistSummary?>(null) }

    val selectedPlaylistTracks by remember(selectedPlaylist?.id) {
        selectedPlaylist?.let { container.repository.observePlaylistTracks(it.id) } ?: flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val offlineTracks by container.offlineMediaRepository.observeOfflineTracks()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val downloadProgress by container.offlineMediaRepository.downloadProgress.collectAsStateWithLifecycle()
    val isOnline by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    var openOfflineTabTick by remember { mutableIntStateOf(0) }

    val importOfflineLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                var importedCount = 0
                var lastError: String? = null
                uris.forEach { uri ->
                    val res = container.offlineMediaRepository.importFromUri(uri)
                    if (res.isSuccess) importedCount++ else lastError = res.exceptionOrNull()?.message
                }
                val msg = when {
                    importedCount > 0 -> "Added $importedCount offline file" + (if (importedCount == 1) "" else "s") + " to Your Vault."
                    lastError != null -> lastError
                    else -> null
                }
                if (msg != null) {
                    snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                }
            }
        }
    }

    // On-device YouTube Data API v3 key configuration (SharedPreferences "vibevault_prefs" / "youtube_api_key")
    val appContext = LocalContext.current
    val prefs = remember(appContext) {
        appContext.getSharedPreferences("vibevault_prefs", Context.MODE_PRIVATE)
    }
    var savedYouTubeKey by remember {
        mutableStateOf(prefs.getString("youtube_api_key", "")?.trim().orEmpty())
    }
    var apiKeyVersion by remember { mutableIntStateOf(0) }
    val hasYouTubeApiKey = savedYouTubeKey.isNotBlank() || BuildConfig.YOUTUBE_API_KEY.isNotBlank()

    // Discovery state (YouTube trending + SmartMixGenerator)
    var trendingTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var isDiscoveryLoading by remember { mutableStateOf(false) }
    var discoveryError by remember { mutableStateOf<String?>(null) }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshTrigger, apiKeyVersion) {
        if (!hasYouTubeApiKey) {
            trendingTracks = emptyList()
            discoveryError = null
            isDiscoveryLoading = false
            return@LaunchedEffect
        }
        isDiscoveryLoading = true
        discoveryError = null
        val result = container.repository.getTrendingMusic(24, forceRefresh = refreshTrigger > 0)
        result.onSuccess { list ->
            trendingTracks = list
        }.onFailure { err ->
            discoveryError = err.message ?: "Network error"
        }
        isDiscoveryLoading = false
    }

    // Instant country/city "Top Hits" (zero-permission device region, zero setup)
    val deviceRegion = container.deviceRegion
    var localTopHits by remember { mutableStateOf<List<Track>>(emptyList()) }
    var localTopHitsTitle by remember { mutableStateOf(deviceRegion.topHitsTitle) }
    LaunchedEffect(refreshTrigger, apiKeyVersion) {
        if (!hasYouTubeApiKey) {
            localTopHits = emptyList()
            return@LaunchedEffect
        }
        val local = container.repository.getLocalTopHits(deviceRegion, 20, forceRefresh = refreshTrigger > 0)
        localTopHits = local.tracks
        localTopHitsTitle = local.title
    }

    val discoveryState = remember(
        likedTracks,
        recentlyPlayed,
        mostPlayed,
        trendingTracks,
        isDiscoveryLoading,
        discoveryError
    ) {
        SmartMixGenerator.buildDiscoveryState(
            likedTracks = likedTracks,
            recentlyPlayed = recentlyPlayed,
            mostPlayed = mostPlayed,
            trendingMusic = trendingTracks,
            isLoading = isDiscoveryLoading,
            error = discoveryError
        )
    }

    // Unified Search state with Kalista's SearchCache + SearchRankingEngine
    val searchCache = remember { SearchCache() }
    var searchState by remember { mutableStateOf(SearchUiState()) }
    var recentQueries by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(searchState.query, searchState.activeFilter, apiKeyVersion) {
        val q = searchState.query.trim()
        val filter = searchState.activeFilter
        if (q.isEmpty()) {
            searchState = searchState.copy(results = emptyList(), suggestions = emptyList(), isLoading = false, error = null)
            return@LaunchedEffect
        }
        searchCache.get(q, filter)?.let { cached ->
            searchState = searchState.copy(results = cached, isLoading = false, error = null)
            return@LaunchedEffect
        }
        searchState = searchState.copy(isLoading = true, error = null)
        delay(350L)
        val searchResult = container.repository.searchOnline(q, filter)
        val raw = searchResult.getOrNull().orEmpty()
        val errorMsg = searchResult.exceptionOrNull()?.message
        val ranked = SearchRankingEngine.rankAndFilter(
            query = q,
            filter = filter,
            youtubeResults = raw,
            savedTracks = likedTracks
        )
        if (errorMsg == null) {
            searchCache.put(q, filter, ranked)
        }
        if (q.length >= 2) {
            recentQueries = (listOf(q) + recentQueries.filterNot { it.equals(q, ignoreCase = true) }).take(10)
        }
        val suggestions = SearchRankingEngine.buildSuggestions(
            query = q,
            recentQueries = recentQueries,
            catalogTracks = likedTracks + trendingTracks + ranked
        )
        searchState = searchState.copy(
            results = ranked,
            suggestions = suggestions,
            isLoading = false,
            error = errorMsg
        )
    }

    // Dynamic album-art color extraction for Now Playing & Mini-Player
    val currentTrack = playbackState.currentTrack
    val fallbackAccent = VibeColors.YouTubeCrimson
    val dynamicColor by rememberDynamicTrackColor(
        artworkUrl = currentTrack?.artworkUrl,
        fallback = fallbackAccent
    )

    val isCurrentLiked = currentTrack != null && (currentTrack.id in likedIds || currentTrack.isLiked)

    val showOfflineYouTubeBlockedPrompt: () -> Unit = {
        scope.launch {
            val action = snackbarHostState.showSnackbar(
                message = "You're offline. YouTube streams need internet — play from Offline Downloads instead.",
                actionLabel = "Play Offline",
                duration = SnackbarDuration.Long
            )
            if (action == SnackbarResult.ActionPerformed) {
                selectedTab = 2
                openOfflineTabTick++
                offlineTracks.firstOrNull()?.let { firstOffline ->
                    container.playbackController.playTrack(firstOffline, offlineTracks)
                    playerDisplayMode = PlayerDisplayModeTransitions.onTrackSelected()
                }
            }
        }
    }

    // Reserve bottom scroll clearance for the >=200dp compliant YouTube PiP dock
    val bottomPlayerSpacer = when {
        currentTrack == null -> 16.dp
        currentTrack.source == TrackSource.YOUTUBE -> 228.dp
        else -> 86.dp
    }

    // System Back: FULLSCREEN_VIDEO -> NOW_PLAYING -> MINI, then playlist detail, never leaving unexpectedly.
    val playerBackTarget = if (currentTrack != null) PlayerDisplayModeTransitions.onBack(playerDisplayMode) else null
    BackHandler(enabled = playerBackTarget != null || selectedPlaylist != null) {
        when {
            playerBackTarget != null -> playerDisplayMode = playerBackTarget
            selectedPlaylist != null -> selectedPlaylist = null
        }
    }

    // A dismissed player resets to the mini presentation for the next track.
    // Auto Full-Screen on Landscape Rotation: turning the phone sideways while a video is loaded
    // enters full-screen video (with landscape edge-to-edge fill). Only a rotation INTO landscape
    // triggers it, so exiting full-screen while still sideways is respected. Rotating back to portrait
    // after an auto-entered session returns to the previous view. No orientation lock is set here, so
    // the activity stays free to follow the sensor (SCREEN_ORIENTATION_UNSPECIFIED).
    val deviceOrientation = LocalConfiguration.current.orientation
    var lastDeviceOrientation by remember { mutableIntStateOf(deviceOrientation) }
    var autoLandscapeReturnMode by remember { mutableStateOf<PlayerDisplayMode?>(null) }
    LaunchedEffect(deviceOrientation, currentTrack?.id) {
        val rotatedToLandscape = deviceOrientation == Configuration.ORIENTATION_LANDSCAPE &&
            lastDeviceOrientation != Configuration.ORIENTATION_LANDSCAPE
        val rotatedToPortrait = deviceOrientation == Configuration.ORIENTATION_PORTRAIT &&
            lastDeviceOrientation == Configuration.ORIENTATION_LANDSCAPE
        lastDeviceOrientation = deviceOrientation
        if (rotatedToLandscape && currentTrack != null && !playerDisplayMode.isFullScreenVideo) {
            autoLandscapeReturnMode = playerDisplayMode
            playerDisplayMode = PlayerDisplayModeTransitions.onEnterFullScreen()
        } else if (rotatedToPortrait) {
            val returnMode = autoLandscapeReturnMode
            if (returnMode != null && playerDisplayMode.isFullScreenVideo) {
                playerDisplayMode = returnMode
            }
            autoLandscapeReturnMode = null
        }
    }

    LaunchedEffect(currentTrack == null) {
        if (currentTrack == null) playerDisplayMode = PlayerDisplayModeTransitions.onPlayerDismissed()
    }

    // ---- Compact floating VibeVault Agent (account-scoped long-term memory) ----
    val agentMemoryStore = container.agentMemoryStore
    var agentMemory by remember { mutableStateOf(agentMemoryStore.loadActive()) }

    // ---- VibeVault Pro entitlements (Admin free access, Pro bundle, QA tier preview) ----
    // Shared with PlayBillingManager so Google Play purchases update the same observable state.
    val entitlementManager = container.entitlementManager
    val playBillingManager = container.playBillingManager
    val billingStatus by playBillingManager.status.collectAsStateWithLifecycle()
    val entitlementState by entitlementManager.state.collectAsStateWithLifecycle()
    var showProSheet by remember { mutableStateOf(false) }
    // The owner's own device defaults to Admin free access until another (non-admin) account connects.
    LaunchedEffect(agentMemory.profile.accountId, agentMemory.profile.displayName, agentMemory.profile.accountHandle) {
        val profile = agentMemory.profile
        if (profile.isGuest) {
            entitlementManager.recognizeAccount("Big Matrix", "BigMatrix")
        } else {
            entitlementManager.recognizeAccount(profile.displayName, profile.accountHandle)
        }
    }
    val offlineImportAllowed = EntitlementManager.canImportOfflineMedia(entitlementState) ==
        DownloadEligibility.ALLOWED_OFFLINE_DIRECT

    // ---- Audio Enhancement & EQ (attached only to the app-owned offline MediaPlayer session) ----
    val audioEnhancerEngine = remember { AudioEnhancerEngine() }
    val audioEnhanceStore = remember(appContext) { AudioEnhanceStore(appContext) }
    var audioEnhanceConfig by remember { mutableStateOf(audioEnhanceStore.load()) }
    var showAudioEqSheet by remember { mutableStateOf(false) }
    var audioHardwareAttached by remember { mutableStateOf(false) }
    LaunchedEffect(audioEnhanceConfig) { audioEnhancerEngine.apply(audioEnhanceConfig) }
    val offlineAudioSessionActive = currentTrack?.isOffline == true
    LaunchedEffect(offlineAudioSessionActive, currentTrack?.id) {
        val bridge = container.playbackController.offlineBridge
        if (!offlineAudioSessionActive) {
            audioEnhancerEngine.release()
            audioHardwareAttached = false
            return@LaunchedEffect
        }
        while (true) {
            val sessionId = bridge.audioSessionId
            if (sessionId > 0 && audioEnhancerEngine.attachedSession != sessionId) {
                audioEnhancerEngine.attachToSession(sessionId)
            } else if (sessionId <= 0 && audioEnhancerEngine.isHardwareAttached) {
                audioEnhancerEngine.release()
            }
            audioHardwareAttached = audioEnhancerEngine.isHardwareAttached
            delay(500L)
        }
    }
    DisposableEffect(audioEnhancerEngine) {
        onDispose { audioEnhancerEngine.release() }
    }

    // ---- Personalized first-launch onboarding (incl. "Admira's Vault" edition) ----
    val onboardingManager = remember(appContext) { OnboardingManager(appContext) }
    var showOnboarding by remember { mutableStateOf(onboardingManager.shouldShowOnboarding()) }
    var agentMemoryVersion by remember { mutableIntStateOf(0) }
    var agentOpen by remember { mutableStateOf(false) }
    var agentThinking by remember { mutableStateOf(false) }
    val agentFeed = remember { mutableStateListOf<AgentFeedEntry>() }
    val latestLiked by rememberUpdatedState(likedTracks)
    val latestRecent by rememberUpdatedState(recentlyPlayed)
    val latestMost by rememberUpdatedState(mostPlayed)
    val latestOffline by rememberUpdatedState(offlineTracks)
    val latestLocalHits by rememberUpdatedState(localTopHits)
    val latestTrending by rememberUpdatedState(trendingTracks)
    val agentSources = remember {
        object : AgentMusicSources {
            override suspend fun searchYouTube(query: String): List<Track> =
                container.repository.searchOnline(query).getOrDefault(emptyList())

            override suspend fun offlineTracks(): List<Track> = latestOffline

            override suspend fun vaultTracks(): List<Track> =
                (latestLiked + latestMost + latestRecent + latestOffline).distinctBy { it.id }

            override suspend fun localTopHits(region: DeviceRegion): List<Track> {
                latestLocalHits.takeIf { it.isNotEmpty() }?.let { return it }
                val loaded = container.repository.getLocalTopHits(region, 20).tracks
                return loaded.ifEmpty { latestTrending }
            }

            override fun hasYouTubeApiKey(): Boolean = container.repository.hasYouTubeApiKey()
        }
    }
    val agentEngine = remember { VibeAgentEngine(agentMemoryStore, agentSources, { deviceRegion }) }

    fun refreshAgentMemory() {
        agentMemory = agentMemoryStore.loadActive()
        agentMemoryVersion++
    }

    fun learnFromTrack(track: Track) {
        scope.launch {
            withContext(Dispatchers.IO) { agentMemoryStore.recordArtists(listOf(track.artist)) }
            refreshAgentMemory()
        }
    }

    fun persistAgentTurn(fromUser: Boolean, text: String, trackIds: List<String>) {
        val msg = AgentMessage(
            id = "m_" + System.currentTimeMillis() + "_" + agentFeed.size,
            fromUser = fromUser,
            text = text,
            trackIds = trackIds,
            timestampMs = System.currentTimeMillis()
        )
        scope.launch(Dispatchers.IO) { agentMemoryStore.appendMessage(msg) }
    }

    fun openAgent() {
        agentOpen = true
        if (agentFeed.isEmpty()) {
            scope.launch {
                val restored = withContext(Dispatchers.IO) { agentMemoryStore.loadActive() }
                agentMemory = restored
                val known = (latestLiked + latestRecent + latestMost + latestOffline + latestTrending + latestLocalHits)
                    .associateBy { it.id }
                restored.messages.forEach { m ->
                    agentFeed.add(
                        AgentFeedEntry(
                            id = m.id,
                            fromUser = m.fromUser,
                            text = m.text,
                            tracks = m.trackIds.mapNotNull { id ->
                                known[id]?.let { com.vibevault.app.core.agent.AgentTrackCard(it) }
                            }
                        )
                    )
                }
                val greet = agentEngine.greeting()
                agentFeed.add(AgentFeedEntry(id = "greet_" + System.currentTimeMillis(), fromUser = false, text = greet))
            }
        }
    }

    fun askAgent(text: String) {
        val q = text.trim()
        if (q.isEmpty() || agentThinking) return
        agentFeed.add(AgentFeedEntry(id = "u_" + System.currentTimeMillis() + "_" + agentFeed.size, fromUser = true, text = q))
        persistAgentTurn(fromUser = true, text = q, trackIds = emptyList())
        agentThinking = true
        scope.launch {
            val reply = runCatching { agentEngine.respond(q) }.getOrElse {
                com.vibevault.app.core.agent.AgentReply("Sorry, something went wrong while searching. Please try again.")
            }
            agentFeed.add(
                AgentFeedEntry(
                    id = "a_" + System.currentTimeMillis() + "_" + agentFeed.size,
                    fromUser = false,
                    text = reply.text,
                    tracks = reply.tracks
                )
            )
            persistAgentTurn(fromUser = false, text = reply.text, trackIds = reply.tracks.map { it.track.id })
            agentThinking = false
            refreshAgentMemory()
        }
    }

    fun agentSwitchAccount(block: () -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) { block() }
            val mem = withContext(Dispatchers.IO) { agentMemoryStore.loadActive() }
            agentMemory = mem
            agentFeed.clear()
            val known = (latestLiked + latestRecent + latestMost + latestOffline + latestTrending + latestLocalHits)
                .associateBy { it.id }
            mem.messages.takeLast(10).forEach { m ->
                agentFeed.add(
                    AgentFeedEntry(m.id, m.fromUser, m.text, m.trackIds.mapNotNull { id ->
                        known[id]?.let { com.vibevault.app.core.agent.AgentTrackCard(it) }
                    })
                )
            }
            agentFeed.add(AgentFeedEntry("greet_" + System.currentTimeMillis(), false, agentEngine.greeting()))
            // Account-aware recommendations right after switching / connecting.
            askAgent("recommend for me")
        }
    }

    val agentAccounts = remember(agentMemoryVersion, agentOpen) { agentMemoryStore.listAccounts() }
    val agentVisible = !isPlayerExpanded

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = VibeColors.OnyxDeep,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!isPlayerExpanded) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.75.dp)
                                .background(VibeBrushes.brushedPlatinumBorder(0.32f))
                        )
                        NavigationBar(
                            containerColor = VibeColors.OnyxMid,
                            contentColor = VibeColors.PlatinumBright
                        ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                            label = { Text("Home") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = VibeColors.EmeraldGlow,
                                selectedTextColor = VibeColors.EmeraldGlow,
                                unselectedIconColor = VibeColors.TextSecondary,
                                unselectedTextColor = VibeColors.TextSecondary,
                                indicatorColor = VibeColors.Emerald.copy(alpha = 0.16f)
                            )
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                            label = { Text("Search") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = VibeColors.EmeraldGlow,
                                selectedTextColor = VibeColors.EmeraldGlow,
                                unselectedIconColor = VibeColors.TextSecondary,
                                unselectedTextColor = VibeColors.TextSecondary,
                                indicatorColor = VibeColors.Emerald.copy(alpha = 0.16f)
                            )
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Default.Lock, contentDescription = "Your Vault") },
                            label = { Text("Vault") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = VibeColors.EmeraldGlow,
                                selectedTextColor = VibeColors.EmeraldGlow,
                                unselectedIconColor = VibeColors.TextSecondary,
                                unselectedTextColor = VibeColors.TextSecondary,
                                indicatorColor = VibeColors.Emerald.copy(alpha = 0.16f)
                            )
                        )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (selectedTab) {
                    0 -> HomeScreen(
                        discoveryState = discoveryState,
                        trendingTracks = trendingTracks,
                        hasYouTubeApiKey = hasYouTubeApiKey,
                        mostPlayed = mostPlayed,
                        likedIds = likedIds,
                        currentTrackId = currentTrack?.id,
                        isPlaying = playbackState.isPlaying,
                        bottomSpacer = bottomPlayerSpacer,
                        onPlayTrack = { track, queue ->
                            if (!track.isOffline && !isOnline) {
                                showOfflineYouTubeBlockedPrompt()
                            } else {
                                container.playbackController.playTrack(track, queue)
                                learnFromTrack(track)
                                playerDisplayMode = PlayerDisplayModeTransitions.onTrackSelected()
                            }
                        },
                        onToggleLike = { track ->
                            scope.launch {
                                val nowLiked = container.repository.toggleLike(track)
                                if (nowLiked) learnFromTrack(track)
                            }
                        },
                        onAddToPlaylist = { track -> trackForPlaylist = track },
                        onOpenSearch = { selectedTab = 1 },
                        onRefresh = { refreshTrigger++ },
                        localTopHits = localTopHits,
                        localTopHitsTitle = localTopHitsTitle,
                        localRegionLabel = deviceRegion.pillLabel
                    )

                    1 -> SearchScreen(
                        searchState = searchState,
                        likedIds = likedIds,
                        currentTrackId = currentTrack?.id,
                        isPlaying = playbackState.isPlaying,
                        hasYouTubeApiKey = hasYouTubeApiKey,
                        currentYouTubeApiKey = savedYouTubeKey,
                        bottomSpacer = bottomPlayerSpacer,
                        onSaveYouTubeApiKey = { newKey ->
                            prefs.edit().putString("youtube_api_key", newKey).apply()
                            savedYouTubeKey = newKey
                            searchCache.clear()
                            apiKeyVersion++
                        },
                        onQueryChange = { q -> searchState = searchState.copy(query = q) },
                        onFilterChange = { f -> searchState = searchState.copy(activeFilter = f) },
                        onPlayTrack = { track, queue ->
                            if (!track.isOffline && !isOnline) {
                                showOfflineYouTubeBlockedPrompt()
                            } else {
                                container.playbackController.playTrack(track, queue)
                                learnFromTrack(track)
                                playerDisplayMode = PlayerDisplayModeTransitions.onTrackSelected()
                            }
                        },
                        onToggleLike = { track ->
                            scope.launch {
                                val nowLiked = container.repository.toggleLike(track)
                                if (nowLiked) learnFromTrack(track)
                            }
                        },
                        onAddToPlaylist = { track -> trackForPlaylist = track }
                    )

                    else -> LibraryScreen(
                        playlists = playlists,
                        likedTracks = likedTracks,
                        recentTracks = recentlyPlayed,
                        selectedPlaylist = selectedPlaylist,
                        selectedPlaylistTracks = selectedPlaylistTracks,
                        likedIds = likedIds,
                        currentTrackId = currentTrack?.id,
                        isPlaying = playbackState.isPlaying,
                        bottomSpacer = bottomPlayerSpacer,
                        onSelectPlaylist = { selectedPlaylist = it },
                        onCreatePlaylist = { name ->
                            val validated = PlaylistQueueCoordinator.validatePlaylistName(name)
                            if (validated is PlaylistQueueCoordinator.ValidationResult.Valid) {
                                scope.launch { container.repository.createPlaylist(validated.sanitizedName) }
                            }
                        },
                        onDeletePlaylist = { playlistId ->
                            scope.launch {
                                container.database.dao().deletePlaylist(playlistId)
                                if (selectedPlaylist?.id == playlistId) selectedPlaylist = null
                            }
                        },
                        onRemoveTrackFromPlaylist = { playlistId, trackId ->
                            scope.launch {
                                container.database.dao().removeTrackFromPlaylist(playlistId, trackId)
                            }
                        },
                        onPlayTrack = { track, queue ->
                            if (!track.isOffline && !isOnline) {
                                showOfflineYouTubeBlockedPrompt()
                            } else {
                                container.playbackController.playTrack(track, queue)
                                learnFromTrack(track)
                                playerDisplayMode = PlayerDisplayModeTransitions.onTrackSelected()
                            }
                        },
                        onToggleLike = { track ->
                            scope.launch {
                                val nowLiked = container.repository.toggleLike(track)
                                if (nowLiked) learnFromTrack(track)
                            }
                        },
                        onAddToPlaylist = { track -> trackForPlaylist = track },
                        offlineTracks = offlineTracks,
                        downloadProgress = downloadProgress,
                        fileSizeProvider = { t -> container.offlineMediaRepository.getFileSizeBytes(t) },
                        onImportOfflineFiles = {
                            if (offlineImportAllowed) {
                                importOfflineLauncher.launch(arrayOf("audio/mpeg", "audio/*", "video/mp4"))
                            } else {
                                showProSheet = true
                            }
                        },
                        onDownloadDirectUrl = { url ->
                          if (!offlineImportAllowed) {
                            showProSheet = true
                          } else {
                            scope.launch {
                                val res = container.offlineMediaRepository.downloadDirectUrl(url)
                                res.onSuccess { saved ->
                                    snackbarHostState.showSnackbar(
                                        "Saved ${saved.title} to Offline Library.",
                                        duration = SnackbarDuration.Short
                                    )
                                }
                            }
                          }
                        },
                        onDismissDownloadError = { container.offlineMediaRepository.clearDownloadError() },
                        onAddOfflineToQueue = { offlineTrack ->
                            container.playbackController.addToQueue(offlineTrack)
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    "Added ${offlineTrack.title} to active queue.",
                                    duration = SnackbarDuration.Short
                                )
                            }
                        },
                        onDeleteOfflineTrack = { offlineTrack ->
                            scope.launch {
                                container.playbackController.removeTrackById(offlineTrack.id)
                                container.offlineMediaRepository.deleteOfflineTrack(offlineTrack)
                            }
                        },
                        openOfflineTabTick = openOfflineTabTick,
                        proBadgeLabel = when (entitlementState.effectiveTier) {
                            SubscriptionTier.ADMIN_FREE -> "Admin • Free"
                            SubscriptionTier.PRO_BUNDLE -> "Pro • Active"
                            SubscriptionTier.FREE -> "VibeVault Pro"
                        },
                        onOpenPro = { showProSheet = true },
                        onReplayWelcome = {
                            onboardingManager.resetOnboarding()
                            showOnboarding = true
                        },
                        offlineActionsLocked = !offlineImportAllowed,
                        onOfflineLocked = { showProSheet = true }
                    )
                }


            }
        }

        // Single Persistent Dual-Engine Player Host (never unmounts YouTubePlayerView on expand/collapse)
        if (currentTrack != null) {
            YouTubePlayerOverlay(
                playbackState = playbackState,
                displayMode = playerDisplayMode,
                dynamicColor = dynamicColor,
                isLiked = isCurrentLiked,
                youtubeBridge = container.playbackController.youtubeBridge,
                offlineBridge = container.playbackController.offlineBridge,
                onExpand = { playerDisplayMode = PlayerDisplayModeTransitions.onExpandMini() },
                onCollapse = { playerDisplayMode = PlayerDisplayModeTransitions.onCollapseNowPlaying() },
                onEnterFullScreen = { playerDisplayMode = PlayerDisplayModeTransitions.onEnterFullScreen() },
                onExitFullScreen = { playerDisplayMode = PlayerDisplayModeTransitions.onExitFullScreen() },
                onTogglePlayPause = { container.playbackController.togglePlayPause() },
                onRetry = { container.playbackController.retryCurrentTrack() },
                onSkipNext = { container.playbackController.skipNext() },
                onSkipPrevious = { container.playbackController.skipPrevious() },
                onSeekTo = { container.playbackController.seekTo(it) },
                onToggleShuffle = { container.playbackController.toggleShuffle() },
                onCycleRepeat = { container.playbackController.cycleRepeatMode() },
                onToggleLike = {
                    scope.launch { container.repository.toggleLike(currentTrack) }
                },
                onOpenQueue = {
                    if (playerDisplayMode.isFullScreenVideo) {
                        playerDisplayMode = PlayerDisplayModeTransitions.onOpenQueueFromFullScreen()
                    }
                    showQueueSheet = true
                },
                onAddToPlaylist = { trackForPlaylist = it },
                onOpenSpeedAndSleepTimer = {
                    if (playerDisplayMode.isFullScreenVideo) {
                        playerDisplayMode = PlayerDisplayModeTransitions.onOpenQueueFromFullScreen()
                    }
                    showSpeedSleepSheet = true
                },
                onOpenVideoQuality = {
                    qualitySheetOpenedFromFullScreen = playerDisplayMode.isFullScreenVideo
                    if (playerDisplayMode.isFullScreenVideo) {
                        playerDisplayMode = PlayerDisplayModeTransitions.onOpenQueueFromFullScreen()
                    }
                    showVideoQualitySheet = true
                },
                landscapeRequestTick = landscapeRequestTick,
                downloadAction = currentTrack?.let { EntitlementManager.playerDownloadAction(it, entitlementState) },
                onDownloadAction = currentTrack?.let { dlTrack ->
                    {
                        when (EntitlementManager.playerDownloadAction(dlTrack, entitlementState)) {
                            PlayerDownloadAction.ALREADY_OFFLINE -> scope.launch {
                                snackbarHostState.showSnackbar(
                                    dlTrack.title + " is already saved in your Offline Library.",
                                    duration = SnackbarDuration.Short
                                )
                            }
                            PlayerDownloadAction.OPEN_IN_YOUTUBE_PARTNER,
                            PlayerDownloadAction.SHOW_UPGRADE -> showProSheet = true
                        }
                    }
                }
            )
        }



        if (showSpeedSleepSheet) {
            SpeedAndSleepTimerSheet(
                playbackSpeed = playbackState.playbackSpeed,
                sleepTimerRemainingMs = playbackState.sleepTimerRemainingMs,
                sleepTimerEndOfTrack = playbackState.sleepTimerEndOfTrack,
                onSelectSpeed = { container.playbackController.setPlaybackSpeed(it) },
                onSelectSleepMinutes = { container.playbackController.setSleepTimerMinutes(it) },
                onSelectEndOfTrack = { container.playbackController.setSleepTimerEndOfTrack() },
                onDismiss = { showSpeedSleepSheet = false }
            )
        }

        if (showVideoQualitySheet) {
            val sheetAmbientLight = com.vibevault.app.ui.components.rememberAmbientLightState(
                enabled = playbackState.videoEnhancement.ambientAdaptive
            )
            VideoQualitySheet(
                preferredQuality = playbackState.preferredQuality,
                activeQuality = playbackState.activeQuality,
                onSelectQuality = { container.playbackController.setPreferredQuality(it) },
                onDismiss = { showVideoQualitySheet = false },
                videoEnhancement = playbackState.videoEnhancement,
                onSelectEnhancementPreset = { container.playbackController.setVideoEnhancementPreset(it) },
                onUpdateCustomEnhancement = { contrast, saturation, brightness, warmth, hdrBoost ->
                    container.playbackController.updateCustomVideoEnhancement(
                        contrast = contrast,
                        saturation = saturation,
                        brightness = brightness,
                        warmth = warmth,
                        hdrBoost = hdrBoost
                    )
                },
                onUpdateCustomEnhancementV2 = { sharpness, vibrance, filmicStrength, warmth, hdrBoost ->
                    container.playbackController.updateCustomVideoEnhancementV2(
                        sharpness = sharpness,
                        vibrance = vibrance,
                        filmicStrength = filmicStrength,
                        warmth = warmth,
                        hdrBoost = hdrBoost
                    )
                },
                onSetAmbientAdaptive = { container.playbackController.setVideoEnhancementAmbientAdaptive(it) },
                onSetCompareOriginal = { compare, split ->
                    container.playbackController.setVideoEnhancementCompareOriginal(compare, split)
                },
                onSetSplitPosition = { container.playbackController.setVideoEnhancementSplitPosition(it) },
                ambientLightBucket = sheetAmbientLight.bucket,
                onResetCustomEnhancement = { container.playbackController.resetCustomVideoEnhancement() },
                onToggleEnhancement = { container.playbackController.toggleVideoEnhancement() },
                onEnterFullScreen = {
                    showVideoQualitySheet = false
                    // Always lands in full-screen video: check the quality, press the button, get full screen.
                    // From Now Playing it also requests landscape side-playing (edge-to-edge fill); when the
                    // sheet was opened from full-screen it returns to full-screen in the current orientation.
                    playerDisplayMode = PlayerDisplayModeTransitions.onEnterFullScreen()
                    if (!qualitySheetOpenedFromFullScreen) {
                        landscapeRequestTick++
                    }
                    qualitySheetOpenedFromFullScreen = false
                },
                isOfflineTrack = currentTrack?.isOffline == true,
                onOpenInYouTube = currentTrack?.takeIf { !it.isOffline }?.let { ytTrack ->
                    {
                        showVideoQualitySheet = false
                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.youtube.com/watch?v=${ytTrack.externalId}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { appContext.startActivity(intent) }
                    }
                },
                copyLinkUrl = currentTrack?.shareableUrl(),
                downloadAction = currentTrack?.let { EntitlementManager.playerDownloadAction(it, entitlementState) },
                onDownloadAction = currentTrack?.let { dlTrack ->
                    {
                        when (EntitlementManager.playerDownloadAction(dlTrack, entitlementState)) {
                            PlayerDownloadAction.ALREADY_OFFLINE -> scope.launch {
                                snackbarHostState.showSnackbar(
                                    dlTrack.title + " is already saved in your Offline Library.",
                                    duration = SnackbarDuration.Short
                                )
                            }
                            PlayerDownloadAction.OPEN_IN_YOUTUBE_PARTNER,
                            PlayerDownloadAction.SHOW_UPGRADE -> {
                                showVideoQualitySheet = false
                                showProSheet = true
                            }
                        }
                    }
                },
                onOpenAudioEq = {
                    showVideoQualitySheet = false
                    showAudioEqSheet = true
                },
                audioEqEnabled = audioEnhanceConfig.enabled
            )
        }

        if (showAudioEqSheet) {
            AudioEnhanceSheet(
                config = audioEnhanceConfig,
                isHardwareAttached = audioHardwareAttached,
                onConfigChange = { next ->
                    audioEnhanceConfig = audioEnhancerEngine.apply(next)
                    audioEnhanceStore.save(audioEnhanceConfig)
                },
                onDismiss = { showAudioEqSheet = false }
            )
        }

        if (showProSheet) {
            VibeVaultProSheet(
                state = entitlementState,
                billingStatusMessage = billingStatus.message,
                onSubscribePro = {
                    val hostActivity = generateSequence(appContext) { (it as? android.content.ContextWrapper)?.baseContext }
                        .filterIsInstance<android.app.Activity>()
                        .firstOrNull()
                    playBillingManager.launchProPurchase(hostActivity)
                },
                onDismiss = { showProSheet = false },
                onSelectQaOverride = { entitlementManager.setQaOverride(it) },
                onClearQaOverride = { entitlementManager.clearQaOverride() }
            )
        }

        if (showQueueSheet) {
            QueueBottomSheet(
                queueState = queueState,
                isPlaying = playbackState.isPlaying,
                onSelectTrack = { track ->
                    if (!track.isOffline && !isOnline) {
                        showOfflineYouTubeBlockedPrompt()
                    } else {
                        container.playbackController.playTrack(track, queueState.items)
                        playerDisplayMode = PlayerDisplayModeTransitions.onTrackSelected()
                    }
                },
                onDismiss = { showQueueSheet = false }
            )
        }

        trackForPlaylist?.let { track ->
            AddToPlaylistSheet(
                track = track,
                playlists = playlists,
                onAddToPlaylist = { playlistId, t ->
                    scope.launch {
                            container.repository.addTrackToPlaylist(playlistId, t)
                            learnFromTrack(t)
                        }
                },
                onCreatePlaylistAndAdd = { name, t ->
                    val validated = PlaylistQueueCoordinator.validatePlaylistName(name)
                    if (validated is PlaylistQueueCoordinator.ValidationResult.Valid) {
                        scope.launch {
                            val id = container.repository.createPlaylist(validated.sanitizedName)
                            container.repository.addTrackToPlaylist(id, t)
                            learnFromTrack(t)
                        }
                    }
                },
                onDismiss = { trackForPlaylist = null }
            )
        }

        // Compact floating VibeVault Agent orb + window. Hidden while Now Playing / Full-Screen video
        // is expanded so it never overlaps video or player controls.
        if (agentVisible) {
            val agentBottomInset: Dp = when {
                currentTrack == null -> 92.dp
                currentTrack.source == TrackSource.YOUTUBE -> 300.dp
                else -> 176.dp
            }
            if (!agentOpen) {
                VibeAgentOrb(
                    onClick = { openAgent() },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 14.dp, bottom = agentBottomInset)
                )
            }
            VibeAgentFloatingWindow(
                visible = agentOpen,
                memory = agentMemory,
                accounts = agentAccounts,
                region = deviceRegion,
                feed = agentFeed,
                isThinking = agentThinking,
                likedIds = likedIds,
                bottomInset = if (currentTrack == null) 88.dp else 96.dp,
                onClose = { agentOpen = false },
                onSend = { askAgent(it) },
                onQuickAction = { askAgent(it) },
                onConnectAccount = { name, handle ->
                    agentSwitchAccount { agentMemoryStore.connectAccount(name, handle) }
                },
                onSwitchAccount = { id ->
                    agentSwitchAccount { agentMemoryStore.switchAccount(id) }
                },
                onPlayTrack = { track, queue ->
                    if (!track.isOffline && !isOnline) {
                        showOfflineYouTubeBlockedPrompt()
                    } else {
                        container.playbackController.playTrack(track, queue)
                        learnFromTrack(track)
                        agentOpen = false
                        playerDisplayMode = PlayerDisplayModeTransitions.onTrackSelected()
                    }
                },
                onQueueTrack = { track ->
                    container.playbackController.addToQueue(track)
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            "Added " + track.title + " to Up Next.",
                            duration = SnackbarDuration.Short
                        )
                    }
                },
                onSaveToVault = { track ->
                    scope.launch {
                        val nowLiked = if (track.id in likedIds) true else container.repository.toggleLike(track)
                        if (nowLiked) learnFromTrack(track)
                        snackbarHostState.showSnackbar(
                            if (track.id in likedIds) track.title + " is already in Your Vault." else "Saved " + track.title + " to Your Vault.",
                            duration = SnackbarDuration.Short
                        )
                    }
                }
            )
        }
    }
        // Personalized onboarding overlay: rendered over the root Box on first launch or replay.
        if (showOnboarding) {
            OnboardingOverlay(
                manager = onboardingManager,
                memoryStore = agentMemoryStore,
                onFinished = { _, starterQuery ->
                    showOnboarding = false
                    refreshAgentMemory()
                    val profile = onboardingManager.loadProfile()
                    if (profile.isAdmiraEdition || profile.displayName.isNotBlank()) {
                        entitlementManager.recognizeAccount(profile.displayName)
                    }
                    if (starterQuery.isNotBlank()) {
                        searchState = searchState.copy(query = starterQuery)
                        selectedTab = 1
                    }
                }
            )
        }
    }
