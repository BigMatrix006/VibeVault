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

@Composable
fun VibeVaultApp(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val playbackState by container.playbackController.playbackState.collectAsStateWithLifecycle()
    val queueState by container.playbackController.queueState.collectAsStateWithLifecycle()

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
                                playerDisplayMode = PlayerDisplayModeTransitions.onTrackSelected()
                            }
                        },
                        onToggleLike = { track ->
                            scope.launch { container.repository.toggleLike(track) }
                        },
                        onAddToPlaylist = { track -> trackForPlaylist = track },
                        onOpenSearch = { selectedTab = 1 },
                        onRefresh = { refreshTrigger++ }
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
                                playerDisplayMode = PlayerDisplayModeTransitions.onTrackSelected()
                            }
                        },
                        onToggleLike = { track ->
                            scope.launch { container.repository.toggleLike(track) }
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
                                playerDisplayMode = PlayerDisplayModeTransitions.onTrackSelected()
                            }
                        },
                        onToggleLike = { track ->
                            scope.launch { container.repository.toggleLike(track) }
                        },
                        onAddToPlaylist = { track -> trackForPlaylist = track },
                        offlineTracks = offlineTracks,
                        downloadProgress = downloadProgress,
                        fileSizeProvider = { t -> container.offlineMediaRepository.getFileSizeBytes(t) },
                        onImportOfflineFiles = {
                            importOfflineLauncher.launch(arrayOf("audio/mpeg", "audio/*", "video/mp4"))
                        },
                        onDownloadDirectUrl = { url ->
                            scope.launch {
                                val res = container.offlineMediaRepository.downloadDirectUrl(url)
                                res.onSuccess { saved ->
                                    snackbarHostState.showSnackbar(
                                        "Saved ${saved.title} to Offline Library.",
                                        duration = SnackbarDuration.Short
                                    )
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
                        openOfflineTabTick = openOfflineTabTick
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
                landscapeRequestTick = landscapeRequestTick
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
                }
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
                    scope.launch { container.repository.addTrackToPlaylist(playlistId, t) }
                },
                onCreatePlaylistAndAdd = { name, t ->
                    val validated = PlaylistQueueCoordinator.validatePlaylistName(name)
                    if (validated is PlaylistQueueCoordinator.ValidationResult.Valid) {
                        scope.launch {
                            val id = container.repository.createPlaylist(validated.sanitizedName)
                            container.repository.addTrackToPlaylist(id, t)
                        }
                    }
                },
                onDismiss = { trackForPlaylist = null }
            )
        }
    }
}
