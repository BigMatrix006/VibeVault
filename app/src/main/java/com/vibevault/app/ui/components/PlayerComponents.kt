package com.vibevault.app.ui.components

import android.content.Intent
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.vibevault.app.core.playback.PlayerDisplayMode
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import com.vibevault.app.core.entitlement.PlayerDownloadAction
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import com.vibevault.app.core.model.PlaybackState
import com.vibevault.app.core.model.RepeatMode
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.core.model.VideoQuality
import com.vibevault.app.core.playback.OfflinePlayerBridge
import com.vibevault.app.core.playback.YouTubePlayerBridge
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors

/**
 * Persistent player host:
 * - Mounts exactly ONE YouTubePlayerView for the whole app lifetime of the current track.
 * - The player lives in ONE stable container inside this root Box. Switching between MINI,
 *   NOW_PLAYING and FULLSCREEN_VIDEO only animates that container's bounds (position, size and
 *   corner radius) with animateDpAsState, so the AndroidView is never removed, moved between
 *   parents, or recreated: playback continues seamlessly with zero reload or buffering.
 * - The chrome for each mode is drawn UNDER the player container (with an empty placeholder where
 *   the video sits), so app controls never cover the official YouTube player in MINI / NOW_PLAYING.
 */
@Composable
fun YouTubePlayerOverlay(
    playbackState: PlaybackState,
    displayMode: PlayerDisplayMode,
    dynamicColor: Color,
    isLiked: Boolean,
    youtubeBridge: YouTubePlayerBridge,
    modifier: Modifier = Modifier,
    offlineBridge: OfflinePlayerBridge? = null,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onEnterFullScreen: () -> Unit,
    onExitFullScreen: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onRetry: () -> Unit = {},
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenQueue: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenSpeedAndSleepTimer: () -> Unit = {},
    onOpenVideoQuality: () -> Unit = {},
    downloadAction: PlayerDownloadAction? = null,
    onDownloadAction: (() -> Unit)? = null,
    landscapeRequestTick: Int = 0
) {
    val track = playbackState.currentTrack ?: return
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isExpanded = displayMode.isExpanded
    val isFullScreenVideo = displayMode.isFullScreenVideo

    // Single persistent YouTubePlayerView instance across Mini-Player, Now Playing and Full-Screen Video.
    // Attach lifecycle observer BEFORE initialize() and use IFramePlayerOptions.Builder(context)
    // so android-youtube-player 13.1.0+ sends the required app-package origin/Referer (fixes Error 153).
    val ytPlayerView = remember(context, lifecycleOwner) {
        YouTubePlayerView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            enableAutomaticInitialization = false
            lifecycleOwner.lifecycle.addObserver(this)
            // controls(0): VibeVault draws its own native controls over the full-screen video, so
            // YouTube's duplicate HTML title bar, center button and scrubber must not render.
            // Origin stays the 13.1.0 app-package origin (Error 153 fix) because no origin() is forced.
            val options = IFramePlayerOptions.Builder(context)
                .controls(0)
                .rel(0)
                .ivLoadPolicy(3)
                .ccLoadPolicy(0)
                .build()
            initialize(youtubeBridge.listener, true, options)
        }
    }

    // Video quality hint channel: android-youtube-player 13.1.0 has no quality setter on its
    // YouTubePlayer interface, but its WebViewYouTubePlayer is a WebView hosting the official IFrame
    // page (global JS `player`). Locate that WebView through the public view hierarchy (no reflection)
    // and run YouTube's official setPlaybackQualityRange / setPlaybackQuality calls on the main thread.
    DisposableEffect(ytPlayerView, youtubeBridge) {
        youtubeBridge.setQualityHintExecutor { script ->
            val webView = findYouTubeIFrameWebView(ytPlayerView)
            webView?.post { webView.evaluateJavascript(script, null) }
        }
        onDispose {
            youtubeBridge.setQualityHintExecutor(null)
        }
    }

    // Real-time GPU Video Enhancement v2: single-pass AGSL RuntimeShader (API 33+) with automatic
    // ColorMatrixColorFilter fallback (API 26-32), ambient-light adaptive scaling (Sensor.TYPE_LIGHT),
    // Wide Color Gamut while expanded, and full cleanup on dispose / minimize.
    val enhancementActive = com.vibevault.app.core.playback.VideoEnhancer.isEffectivelyActive(
        playbackState.videoEnhancement,
        fullScreen = isExpanded
    )
    val ambientLight = rememberAmbientLightState(
        enabled = isExpanded && enhancementActive && playbackState.videoEnhancement.ambientAdaptive
    )
    val latestEnhancement by rememberUpdatedState(playbackState.videoEnhancement)
    val latestExpanded by rememberUpdatedState(isExpanded)
    val latestAmbientLux by rememberUpdatedState(ambientLight.lux)

    LaunchedEffect(ytPlayerView, playbackState.videoEnhancement, isExpanded, ambientLight.lux) {
        applyVideoEnhancementToView(
            ytPlayerView,
            playbackState.videoEnhancement,
            fullScreen = isExpanded,
            ambientLux = ambientLight.lux
        )
    }
    DisposableEffect(ytPlayerView) {
        val layoutListener = android.view.View.OnLayoutChangeListener { v, l, t, r, b, ol, ot, or, ob ->
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                applyVideoEnhancementToView(
                    v,
                    latestEnhancement,
                    fullScreen = latestExpanded,
                    ambientLux = latestAmbientLux
                )
            }
        }
        ytPlayerView.addOnLayoutChangeListener(layoutListener)
        onDispose {
            ytPlayerView.removeOnLayoutChangeListener(layoutListener)
            applyVideoEnhancementToView(
                ytPlayerView,
                com.vibevault.app.core.model.VideoEnhancementConfig(),
                fullScreen = false
            )
        }
    }
    // Wide Color Gamut while watching enhanced video in expanded / full-screen player; restored on dispose.
    WideColorGamutEffect(
        enabled = isExpanded && !com.vibevault.app.core.playback.VideoEnhancer.shouldBypassRenderEffect(
            playbackState.videoEnhancement,
            fullScreen = isExpanded
        )
    )
    // Ambient-adapted HDR Screen Boost while watching in expanded / full-screen; always restored after.
    val hdrBrightnessTarget = com.vibevault.app.core.playback.VideoEnhancer.ambientBrightnessTarget(
        playbackState.videoEnhancement,
        fullScreen = isExpanded,
        ambientLux = ambientLight.lux
    )
    HdrScreenBoostEffect(
        enabled = hdrBrightnessTarget != null,
        targetBrightness = hdrBrightnessTarget ?: HDR_SCREEN_BRIGHTNESS
    )

    DisposableEffect(ytPlayerView, lifecycleOwner) {
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(ytPlayerView)
            youtubeBridge.detach()
            ytPlayerView.release()
        }
    }

    // Landscape lock requested from the full-screen overlay; always released outside full-screen.
    var landscapeRequested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isExpanded) {
        if (!isExpanded) landscapeRequested = false
    }
    // Full Screen action from the Video Quality sheet asks for landscape side-playing explicitly,
    // the same explicit lock as the rotate button (released when leaving the expanded player).
    var handledLandscapeRequestTick by rememberSaveable { mutableIntStateOf(landscapeRequestTick) }
    LaunchedEffect(landscapeRequestTick) {
        if (landscapeRequestTick != handledLandscapeRequestTick) {
            handledLandscapeRequestTick = landscapeRequestTick
            landscapeRequested = true
        }
    }
    FullScreenVideoWindowEffect(
        active = isFullScreenVideo,
        landscape = isExpanded && landscapeRequested
    )

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val systemBars = WindowInsets.systemBars
    // While full-screen hides the system bars, keep the inset sizes the bars had when visible so the
    // mini / Now Playing geometry stays stable and the exit animation lands exactly on target.
    val barsVisible = systemBars.getTop(density) > 0 || systemBars.getBottom(density) > 0
    var stableInsets by remember {
        mutableStateOf(
            StableBarInsets(
                top = systemBars.getTop(density),
                bottom = systemBars.getBottom(density),
                left = systemBars.getLeft(density, layoutDirection),
                right = systemBars.getRight(density, layoutDirection)
            )
        )
    }
    SideEffect {
        if (barsVisible || !isFullScreenVideo) {
            val next = StableBarInsets(
                top = systemBars.getTop(density),
                bottom = systemBars.getBottom(density),
                left = systemBars.getLeft(density, layoutDirection),
                right = systemBars.getRight(density, layoutDirection)
            )
            if (next != stableInsets) stableInsets = next
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val rootWidth = maxWidth
        val rootHeight = maxHeight

        // Landscape Edge-to-Edge Fill: on wide landscape screens (e.g. 20:9) the official 16:9 YouTube
        // player pillarboxes the music video with black side bars. Fill mode (default ON in landscape)
        // uniformly scales the player so the video covers the full width with zero distortion; Fit keeps
        // the original 16:9 framing. Portrait always stays at scale 1.
        val isLandscape = maxWidth > maxHeight
        var landscapeFillScreen by rememberSaveable { mutableStateOf(true) }
        val screenAspect = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
        val fillScale = if (
            isExpanded && isLandscape && landscapeFillScreen && screenAspect > (VIDEO_ASPECT_16_9 + 0.01f)
        ) {
            (screenAspect / VIDEO_ASPECT_16_9).coerceAtMost(MAX_LANDSCAPE_FILL_SCALE)
        } else {
            1f
        }
        val bounds = playerContainerBounds(
            mode = displayMode,
            rootWidth = rootWidth,
            rootHeight = rootHeight,
            insets = stableInsets
        )

        val animSpec = spring<Dp>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        val containerX by animateDpAsState(bounds.x, animSpec, label = "playerContainerX")
        val containerY by animateDpAsState(bounds.y, animSpec, label = "playerContainerY")
        val containerWidth by animateDpAsState(bounds.width, animSpec, label = "playerContainerWidth")
        val containerHeight by animateDpAsState(bounds.height, animSpec, label = "playerContainerHeight")
        val containerCorner by animateDpAsState(bounds.corner, animSpec, label = "playerContainerCorner")

        // Chrome layer (drawn beneath the persistent player container).
        // Mutually exclusive branches; none of them hosts the YouTubePlayerView.
        if (isExpanded) {
            // NOW_PLAYING and FULLSCREEN_VIDEO: pure black edge-to-edge canvas; the music video is the
            // dominant, full-screen element and the controls are layered above it (see overlay below).
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
            )
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 10.dp, end = 10.dp, bottom = 86.dp)
            ) {
                CompliantYouTubeMiniPlayer(
                    track = track,
                    playbackState = playbackState,
                    dynamicColor = dynamicColor,
                    onExpand = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExpand()
                    },
                    onTogglePlayPause = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePlayPause()
                    },
                    onSkipNext = onSkipNext,
                    youtubeSlot = null
                )
            }
        }

        // The ONE stable player container. Always composed, never re-parented.
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(containerX.roundToPx(), containerY.roundToPx())
                }
                .size(width = containerWidth, height = containerHeight)
                .clip(RoundedCornerShape(containerCorner))
                .clipToBounds()
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { ytPlayerView },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = fillScale
                        scaleY = fillScale
                    }
            )
            if (track.isOfflineVideo && offlineBridge != null) {
                OfflineVideoSurface(
                    offlineBridge = offlineBridge,
                    videoEnhancement = playbackState.videoEnhancement,
                    isExpanded = isExpanded,
                    fillScale = fillScale,
                    ambientLux = ambientLight.lux,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (track.isOfflineAudio) {
                OfflineMp3VisualSurface(
                    track = track,
                    playbackState = playbackState,
                    isExpanded = isExpanded,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // Before/After compare cue: its own independent block so the offline video/audio chain above stays intact.
            if (isExpanded && enhancementActive && playbackState.videoEnhancement.compareOriginal) {
                val split = playbackState.videoEnhancement.splitPosition
                val cueLabel = if (split in 0.01f..0.99f) "ORIGINAL  |  ENHANCED" else "ORIGINAL"
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VibeColors.OnyxDeep.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .border(0.75.dp, VibeBrushes.motherOfPearlInlay(0.65f), RoundedCornerShape(14.dp))
                ) {
                    Text(
                        text = cueLabel,
                        style = MaterialTheme.typography.labelSmall.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        if (isExpanded) {
            FullScreenVideoOverlay(
                track = track,
                playbackState = playbackState,
                isLiked = isLiked,
                immersive = isFullScreenVideo,
                landscapeRequested = landscapeRequested,
                onMinimizeToMini = onCollapse,
                onEnterFullScreen = onEnterFullScreen,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                shuffleEnabled = playbackState.shuffleEnabled,
                repeatMode = playbackState.repeatMode,
                onExitFullScreen = onExitFullScreen,
                onToggleLandscape = { landscapeRequested = !landscapeRequested },
                onTogglePlayPause = onTogglePlayPause,
                onRetry = onRetry,
                onSkipNext = onSkipNext,
                onSkipPrevious = onSkipPrevious,
                onSeekTo = onSeekTo,
                onToggleLike = onToggleLike,
                onOpenQueue = onOpenQueue,
                onSaveToVault = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onAddToPlaylist(track)
                },
                onOpenSpeedAndSleepTimer = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenSpeedAndSleepTimer()
                },
                onOpenVideoQuality = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenVideoQuality()
                },
                downloadAction = downloadAction,
                onDownloadAction = onDownloadAction,
                landscapeFillAvailable = isLandscape && screenAspect > (VIDEO_ASPECT_16_9 + 0.01f),
                landscapeFillScreen = landscapeFillScreen,
                onToggleLandscapeFill = { landscapeFillScreen = !landscapeFillScreen }
            )
        }
    }
}

/** System bar sizes (px) captured while the bars are visible. */
private data class StableBarInsets(val top: Int, val bottom: Int, val left: Int, val right: Int)

/** Target bounds of the persistent player container, in dp relative to the overlay root. */
internal data class PlayerContainerBounds(
    val x: Dp,
    val y: Dp,
    val width: Dp,
    val height: Dp,
    val corner: Dp
)

@Composable
private fun playerContainerBounds(
    mode: PlayerDisplayMode,
    rootWidth: Dp,
    rootHeight: Dp,
    insets: StableBarInsets
): PlayerContainerBounds {
    val density = LocalDensity.current
    val topInset = with(density) { insets.top.toDp() }
    val bottomInset = with(density) { insets.bottom.toDp() }
    val leftInset = with(density) { insets.left.toDp() }
    val rightInset = with(density) { insets.right.toDp() }
    return when (mode) {
        PlayerDisplayMode.FULLSCREEN_VIDEO -> PlayerContainerBounds(
            x = 0.dp,
            y = 0.dp,
            width = rootWidth,
            height = rootHeight,
            corner = 0.dp
        )
        PlayerDisplayMode.MINI -> PlayerContainerBounds(
            // Dock: 10dp outer margin + 8dp inner padding; video slot 204x200dp.
            x = leftInset + 18.dp,
            y = rootHeight - bottomInset - 86.dp - 8.dp - 200.dp,
            width = 204.dp,
            height = 200.dp,
            corner = 12.dp
        )
        PlayerDisplayMode.NOW_PLAYING -> PlayerContainerBounds(
            // The full Now Playing view is edge-to-edge too: the video fills the whole player screen.
            x = 0.dp,
            y = 0.dp,
            width = rootWidth,
            height = rootHeight,
            corner = 0.dp
        )
    }
}


/**
 * Immersive system bars + orientation for full-screen video. Hides status/navigation bars with
 * transient-bars-by-swipe while active and ALWAYS restores the bars and
 * SCREEN_ORIENTATION_UNSPECIFIED when leaving full-screen or leaving composition.
 */
@Composable
private fun FullScreenVideoWindowEffect(active: Boolean, landscape: Boolean) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }
    // Immersive system bars only while in FULLSCREEN_VIDEO; restored on exit or dispose.
    DisposableEffect(activity, active) {
        val window = activity?.window
        if (activity != null && window != null && active) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (activity != null && window != null && active) {
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    // Rotate toggle works in both expanded views; leaving them ALWAYS restores UNSPECIFIED.
    DisposableEffect(activity, landscape) {
        if (activity != null && landscape) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            if (activity != null && landscape) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

/**
 * Play Store-compliant minimized YouTube PiP dock:
 * Keeps the official YouTubePlayerView strictly visible at >= 200dp x 200dp while browsing.
 */
@Composable
private fun CompliantYouTubeMiniPlayer(
    track: Track,
    playbackState: PlaybackState,
    dynamicColor: Color,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    youtubeSlot: (@Composable (Modifier) -> Unit)?
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(18.dp))
            .border(1.dp, dynamicColor.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = VibeColors.SurfaceElevated
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            dynamicColor.copy(alpha = 0.22f),
                            VibeColors.SurfaceElevated
                        )
                    )
                )
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Strictly >= 200dp x 200dp visible YouTube IFrame viewport
            Box(
                modifier = Modifier
                    .width(204.dp)
                    .height(200.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
            ) {
                // Placeholder: the persistent player container is drawn on top at these exact bounds.
                youtubeSlot?.invoke(Modifier.fillMaxSize())
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(200.dp)
                    .clickable(onClick = onExpand)
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SourceBadge(source = TrackSource.YOUTUBE)
                        IconButton(onClick = onExpand, modifier = Modifier.minimumInteractiveComponentSize().size(28.dp)) {
                            Icon(
                                imageVector = Icons.Default.OpenInFull,
                                contentDescription = "Expand player",
                                tint = VibeColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = track.title,
                        color = VibeColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        color = VibeColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(VibeColors.Emerald)
                    ) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(
                                color = Color.Black,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.Black,
                                modifier = Modifier.minimumInteractiveComponentSize().size(24.dp)
                            )
                        }
                    }
                    IconButton(onClick = onSkipNext) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Next",
                            tint = VibeColors.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenNowPlaying(
    track: Track,
    playbackState: PlaybackState,
    dynamicColor: Color,
    isLiked: Boolean,
    onCollapse: () -> Unit,
    onEnterFullScreen: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onRetry: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    youtubeSlot: (@Composable (Modifier) -> Unit)?
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var isDraggingSlider by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    // Deferred position provider: positionMs is read lazily where it is consumed (slider / time label)
    // instead of eagerly in the composable body on every progress tick.
    val positionMsProvider: () -> Long = { playbackState.positionMs }
    val durationMs = playbackState.durationMs.coerceAtLeast(1L)
    val sliderValue: () -> Float = {
        if (isDraggingSlider) {
            dragFraction
        } else {
            (positionMsProvider().toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        }
    }

    // Copy Link (only for tracks with a real shareable URL, i.e. YouTube tracks).
    val shareableUrl = track.shareableUrl()
    var linkCopiedTick by remember(track.id) { mutableIntStateOf(0) }
    var linkCopied by remember(track.id) { mutableStateOf(false) }
    LaunchedEffect(linkCopiedTick) {
        if (linkCopiedTick > 0) {
            linkCopied = true
            delay(LINK_COPIED_BADGE_MS)
            linkCopied = false
        }
    }
    val copyLink: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (shareableUrl != null && copyTrackLinkToClipboard(context, shareableUrl)) {
            linkCopiedTick++
        }
    }

    // 100% opaque ObsidianBg base underneath the dynamic artwork gradient + pointer consumption
    // so Home/Search/Vault screens underneath can NEVER visually bleed through or receive taps.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VibeColors.ObsidianBg)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        dynamicColor.copy(alpha = 0.58f),
                        dynamicColor.copy(alpha = 0.22f),
                        VibeColors.ObsidianBg,
                        VibeColors.ObsidianBg
                    )
                )
            )
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCollapse, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Minimize",
                        tint = VibeColors.TextPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "NOW PLAYING",
                        style = MaterialTheme.typography.labelSmall,
                        color = VibeColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(Dp(2f)))
                    SourceBadge(source = track.source)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (shareableUrl != null) {
                        CopyLinkIconButton(
                            copied = linkCopied,
                            onClick = copyLink,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    IconButton(onClick = onAddToPlaylist) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = "Add to playlist",
                            tint = VibeColors.TextPrimary
                        )
                    }
                }
            }

            // Stage: Compliant 16:9 YouTube Video Viewport (placeholder beneath the persistent
            // player container, which is drawn on top at these exact bounds).
            if (track.source == TrackSource.YOUTUBE) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 216.dp)
                        .aspectRatio(16f / 9f)
                        .shadow(24.dp, RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.dp, dynamicColor.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                        .background(Color.Black)
                ) {
                    youtubeSlot?.invoke(Modifier.fillMaxSize())
                }
                // Full-Screen expand control sits directly beneath the video card (never over the player).
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onEnterFullScreen,
                        shape = RoundedCornerShape(20.dp),
                        color = VibeColors.SurfaceElevated.copy(alpha = 0.85f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Full-screen video",
                                tint = VibeColors.EmeraldGlow,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Full Screen",
                                style = MaterialTheme.typography.labelLarge,
                                color = VibeColors.TextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                playbackState.errorMessage?.let { err ->
                    PlaybackErrorRecoveryCard(
                        errorMessage = err,
                        onRetry = onRetry,
                        onSkipNext = onSkipNext,
                        onOpenInYouTube = {
                            val ytIntent = Intent(
                                Intent.ACTION_VIEW,
                                "https://www.youtube.com/watch?v=${track.externalId}".toUri()
                            )
                            runCatching { context.startActivity(ytIntent) }
                        }
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    TrackArtwork(
                        url = track.artworkUrl,
                        source = track.source,
                        size = 300.dp,
                        cornerRadius = 22.dp,
                        modifier = Modifier
                            .shadow(28.dp, RoundedCornerShape(22.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
                    )
                }
            }

            // Track Info + Like
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = VibeColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyLarge,
                        color = VibeColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (playbackState.isPlaying) {
                        AnimatedEqualizerBars(
                            isPlaying = playbackState.isPlaying,
                            color = VibeColors.EmeraldGlow,
                            barCount = 4,
                            maxHeight = 20.dp,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                    IconButton(onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleLike()
                    }) {
                        Icon(
                            imageVector = if (isLiked) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Like",
                            tint = if (isLiked) VibeColors.Emerald else VibeColors.TextPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            // Error banner if stream fails
            playbackState.errorMessage?.let { err ->
                Text(
                    text = err,
                    color = VibeColors.YouTubeCrimson,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(VibeColors.YouTubeCrimson.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            // Interactive Seek Bar
            Column(modifier = Modifier.fillMaxWidth()) {
                Slider(
                    value = sliderValue(),
                    onValueChange = {
                        isDraggingSlider = true
                        dragFraction = it
                    },
                    onValueChangeFinished = {
                        isDraggingSlider = false
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSeekTo((dragFraction * durationMs).toLong())
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = VibeColors.EmeraldGlow,
                        inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val displayedPos = if (isDraggingSlider) (dragFraction * durationMs).toLong() else positionMsProvider()
                    Text(
                        text = formatDurationMs(displayedPos),
                        style = MaterialTheme.typography.labelSmall,
                        color = VibeColors.TextSecondary
                    )
                    Text(
                        text = formatDurationMs(playbackState.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = VibeColors.TextSecondary
                    )
                }
            }

            // Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (playbackState.shuffleEnabled) VibeColors.EmeraldGlow else VibeColors.TextSecondary
                    )
                }
                IconButton(onClick = onSkipPrevious, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "Previous",
                        tint = VibeColors.TextPrimary,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onTogglePlayPause()
                    },
                    shape = CircleShape,
                    color = VibeColors.TextPrimary,
                    modifier = Modifier.size(68.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(
                                color = Color.Black,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.Black,
                                modifier = Modifier.minimumInteractiveComponentSize().size(38.dp)
                            )
                        }
                    }
                }
                IconButton(onClick = onSkipNext, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Next",
                        tint = VibeColors.TextPrimary,
                        modifier = Modifier.minimumInteractiveComponentSize().size(34.dp)
                    )
                }
                IconButton(onClick = onCycleRepeat) {
                    Icon(
                        imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                            Icons.Default.RepeatOne
                        } else {
                            Icons.Default.Repeat
                        },
                        contentDescription = "Repeat",
                        tint = if (playbackState.repeatMode != RepeatMode.OFF) {
                            VibeColors.EmeraldGlow
                        } else {
                            VibeColors.TextSecondary
                        }
                    )
                }
            }

            // Bottom Action Bar (Save to Mood Vault + Queue)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onAddToPlaylist,
                    shape = RoundedCornerShape(20.dp),
                    color = VibeColors.SmokedGlass.copy(alpha = 0.88f),
                    modifier = Modifier.border(0.85.dp, VibeBrushes.motherOfPearlInlay(0.42f), RoundedCornerShape(20.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = "Save to Mood Vault",
                            tint = VibeColors.EmeraldGlow,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Save to Vault",
                            style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    onClick = onOpenQueue,
                    shape = RoundedCornerShape(20.dp),
                    color = VibeColors.SmokedGlass.copy(alpha = 0.88f),
                    modifier = Modifier.border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.42f), RoundedCornerShape(20.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Queue",
                            tint = VibeColors.PlatinumBright,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Up Next",
                            style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.platinumTextBrush),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Brief "Link copied" confirmation, pinned under the header and never covering controls.
        if (linkCopied) {
            LinkCopiedBadge(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp)
            )
        }
    }
}

@Composable
private fun PlaybackErrorRecoveryCard(
    errorMessage: String,
    onRetry: () -> Unit,
    onSkipNext: () -> Unit,
    onOpenInYouTube: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, VibeColors.YouTubeCrimson.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        color = VibeColors.SurfaceCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = errorMessage,
                color = VibeColors.YouTubeCrimson,
                style = MaterialTheme.typography.bodyMedium
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = onRetry,
                    shape = RoundedCornerShape(18.dp),
                    color = VibeColors.Emerald
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Retry playback",
                            tint = Color.Black,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Retry",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.Black
                        )
                    }
                }
                Surface(
                    onClick = onSkipNext,
                    shape = RoundedCornerShape(18.dp),
                    color = VibeColors.SurfaceElevated
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Skip track",
                            tint = VibeColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Skip",
                            style = MaterialTheme.typography.labelLarge,
                            color = VibeColors.TextPrimary
                        )
                    }
                }
                Surface(
                    onClick = onOpenInYouTube,
                    shape = RoundedCornerShape(18.dp),
                    color = VibeColors.SurfaceElevated
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open in YouTube",
                            tint = VibeColors.YouTubeCrimson,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "YouTube",
                            style = MaterialTheme.typography.labelLarge,
                            color = VibeColors.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

private const val LINK_COPIED_BADGE_MS = 1800L

/** Writes [url] to the system clipboard as plain text labelled "VibeVault Track Link". */
private fun copyTrackLinkToClipboard(context: Context, url: String): Boolean {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        ?: return false
    return runCatching {
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("VibeVault Track Link", url))
    }.isSuccess
}

/**
 * Rare Materials one-tap Copy Link icon button: Black Onyx circle, Smoked Glass depth, Brushed
 * Platinum hairline (Mother-of-Pearl inlay once copied) and a Mother-of-Pearl tinted copy icon.
 */
@Composable
private fun CopyLinkIconButton(
    copied: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = CircleShape
    Surface(
        onClick = onClick,
        shape = shape,
        color = VibeColors.OnyxDeep,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .border(
                width = 0.85.dp,
                brush = if (copied) VibeBrushes.motherOfPearlInlay(0.72f) else VibeBrushes.brushedPlatinumBorder(0.52f),
                shape = shape
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VibeColors.SmokedGlass.copy(alpha = 0.62f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                contentDescription = "Copy link",
                tint = VibeColors.PearlWarm,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

/** Transient "Link copied" confirmation badge in the Rare Materials palette. */
@Composable
private fun LinkCopiedBadge(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        color = VibeColors.OnyxDeep,
        modifier = modifier.border(0.9.dp, VibeBrushes.motherOfPearlInlay(0.66f), shape)
    ) {
        Row(
            modifier = Modifier
                .background(VibeColors.SmokedGlass.copy(alpha = 0.78f))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = VibeColors.PearlWarm,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "Link copied",
                style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private const val FULLSCREEN_CONTROLS_AUTO_HIDE_MS = 3500L

/**
 * Full-screen music video controls: an overlay with a solid opaque Black Onyx top header
 * (Exit Full-Screen / Minimize, title + artist, Rotate, Save to Vault) and a solid opaque Black Onyx
 * bottom control dock (seek bar with live time, Previous / Play-Pause / Next, Up Next). Even with
 * controls(0), YouTube's IFrame player can still paint its own title/channel bar at the top of the
 * player viewport and its watermark / caption strip at the bottom; the opaque Onyx chrome is drawn
 * above the persistent player container, so that native YouTube text can never bleed through behind
 * VibeVault's title, artist or action pills. The center of the video stays
 * clear. Controls auto-hide after ~3.5s of playback; tapping the dedicated toggle button in the top
 * bar hides them, and the slim edge strips reveal them again, so the YouTube player itself keeps
 * receiving its own touches (play/pause, YouTube controls, branding) untouched.
 */
@Composable
private fun FullScreenVideoOverlay(
    track: Track,
    playbackState: PlaybackState,
    isLiked: Boolean,
    immersive: Boolean,
    landscapeRequested: Boolean,
    onMinimizeToMini: () -> Unit,
    onEnterFullScreen: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onExitFullScreen: () -> Unit,
    onToggleLandscape: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onRetry: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleLike: () -> Unit,
    onOpenQueue: () -> Unit,
    onSaveToVault: () -> Unit,
    onOpenSpeedAndSleepTimer: () -> Unit = {},
    onOpenVideoQuality: () -> Unit = {},
    downloadAction: PlayerDownloadAction? = null,
    onDownloadAction: (() -> Unit)? = null,
    landscapeFillAvailable: Boolean = false,
    landscapeFillScreen: Boolean = true,
    onToggleLandscapeFill: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var isDraggingSlider by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val hasError = playbackState.errorMessage != null

    fun bumpInteraction() {
        interactionTick++
    }

    // Leaving immersive mode always brings the controls back.
    LaunchedEffect(immersive) {
        controlsVisible = true
        interactionTick++
    }

    // Immersive full-screen only: auto-hide after ~3.5s while playing; paused, scrubbing or error
    // states keep controls visible. The Now Playing view keeps its controls visible.
    LaunchedEffect(
        immersive,
        controlsVisible,
        interactionTick,
        playbackState.isPlaying,
        isDraggingSlider,
        hasError
    ) {
        if (immersive && controlsVisible && playbackState.isPlaying && !isDraggingSlider && !hasError) {
            delay(FULLSCREEN_CONTROLS_AUTO_HIDE_MS)
            controlsVisible = false
        }
    }

    // Deferred position provider: positionMs is read lazily where it is consumed (slider / time label)
    // instead of eagerly in the composable body on every progress tick.
    val positionMsProvider: () -> Long = { playbackState.positionMs }
    val durationMs = playbackState.durationMs.coerceAtLeast(1L)
    val sliderValue: () -> Float = {
        if (isDraggingSlider) {
            dragFraction
        } else {
            (positionMsProvider().toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        }
    }
    val openInYouTube: () -> Unit = {
        val ytIntent = Intent(
            Intent.ACTION_VIEW,
            ("https://www.youtube.com/watch?v=" + track.externalId).toUri()
        )
        runCatching { context.startActivity(ytIntent) }
    }

    // Copy Link: always shown in the top bar, in portrait and landscape, for tracks with a real
    // shareable URL (YouTube). The title column (weight(1f), single-line ellipsis) absorbs the space.
    val shareableUrl = track.shareableUrl()
    var linkCopiedTick by remember(track.id) { mutableIntStateOf(0) }
    var linkCopied by remember(track.id) { mutableStateOf(false) }
    LaunchedEffect(linkCopiedTick) {
        if (linkCopiedTick > 0) {
            linkCopied = true
            delay(LINK_COPIED_BADGE_MS)
            linkCopied = false
        }
    }
    val copyLink: () -> Unit = {
        bumpInteraction()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (shareableUrl != null && copyTrackLinkToClipboard(context, shareableUrl)) {
            linkCopiedTick++
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Tap anywhere on the video toggles VibeVault's controls in immersive full-screen (YouTube's
        // own HTML controls are disabled with controls(0), so this layer never steals a YouTube control).
        if (immersive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        controlsVisible = !controlsVisible
                        interactionTick++
                    }
            )
        }

        // Slim edge reveal strips: fallback reveal while controls are hidden outside immersive mode.
        if (!controlsVisible && !immersive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(28.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { controlsVisible = true }
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(28.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { controlsVisible = true }
            )
        }

        // Buffering indicator: a small spinner pinned to the top-center edge, never covering the picture.
        if (playbackState.isBuffering && !hasError && !controlsVisible) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 6.dp)
                    .size(20.dp)
            )
        }

        // Buffering watchdog recovery (Retry / Skip / Open in YouTube) works in full-screen too.
        playbackState.errorMessage?.let { err ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .safeDrawingPadding()
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 460.dp)
            ) {
                PlaybackErrorRecoveryCard(
                    errorMessage = err,
                    onRetry = onRetry,
                    onSkipNext = onSkipNext,
                    onOpenInYouTube = openInYouTube
                )
            }
        }

        if (controlsVisible) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top gradient bar (now solid opaque Black Onyx header): fully covers YouTube's native title/channel bar.
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(VibeColors.OnyxDeep)
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (immersive) {
                        IconButton(onClick = onExitFullScreen, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(
                                imageVector = Icons.Default.FullscreenExit,
                                contentDescription = "Exit full screen",
                                tint = Color.White,
                                modifier = Modifier.minimumInteractiveComponentSize().size(28.dp)
                            )
                        }
                    } else {
                        IconButton(onClick = onMinimizeToMini) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Minimize",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (immersive) {
                            IconButton(
                                modifier = Modifier.minimumInteractiveComponentSize().size(40.dp),
                            onClick = {
                                bumpInteraction()
                                controlsVisible = false
                            }) {
                                Icon(
                                    imageVector = Icons.Default.VisibilityOff,
                                    contentDescription = "Hide controls",
                                    tint = Color.White
                                )
                            }
                        } else {
                            IconButton(onClick = onEnterFullScreen, modifier = Modifier.minimumInteractiveComponentSize().size(40.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Fullscreen,
                                    contentDescription = "Full-screen video",
                                    tint = Color.White
                                )
                            }
                        }
                        if (landscapeFillAvailable) {
                            IconButton(
                                modifier = Modifier.minimumInteractiveComponentSize().size(40.dp),
                            onClick = {
                                bumpInteraction()
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleLandscapeFill()
                            }) {
                                Icon(
                                    imageVector = if (landscapeFillScreen) {
                                        Icons.Default.FitScreen
                                    } else {
                                        Icons.Default.CropFree
                                    },
                                    contentDescription = if (landscapeFillScreen) {
                                        "Fit video to 16:9"
                                    } else {
                                        "Fill screen edge-to-edge"
                                    },
                                    tint = if (landscapeFillScreen) VibeColors.EmeraldGlow else Color.White
                                )
                            }
                        }
                        IconButton(
                                modifier = Modifier.minimumInteractiveComponentSize().size(40.dp),
                            onClick = {
                            bumpInteraction()
                            onToggleLandscape()
                        }) {
                            Icon(
                                imageVector = Icons.Default.ScreenRotation,
                                contentDescription = if (landscapeRequested) {
                                    "Rotate to portrait"
                                } else {
                                    "Rotate to landscape"
                                },
                                tint = if (landscapeRequested) VibeColors.EmeraldGlow else Color.White
                            )
                        }
                        IconButton(
                                modifier = Modifier.minimumInteractiveComponentSize().size(40.dp),
                            onClick = {
                            bumpInteraction()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleLike()
                        }) {
                            Icon(
                                imageVector = if (isLiked) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Like",
                                tint = if (isLiked) VibeColors.Emerald else Color.White
                            )
                        }
                        IconButton(
                                modifier = Modifier.minimumInteractiveComponentSize().size(40.dp),
                            onClick = {
                            bumpInteraction()
                            onSaveToVault()
                        }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                contentDescription = "Save to Vault",
                                tint = Color.White
                            )
                        }
                        if (shareableUrl != null) {
                            CopyLinkIconButton(
                                copied = linkCopied,
                                onClick = copyLink
                            )
                        }
                    }
                }
                // Subtle Brushed Platinum bottom hairline separating the header from the video.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(VibeBrushes.brushedPlatinumBorder(0.42f))
                )
                }

                // Bottom gradient bar (now solid opaque Black Onyx control dock): fully covers YouTube's native watermark
                // and bottom caption strip so they never bleed behind the seek bar or action pills.
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(VibeColors.OnyxDeep)
                ) {
                // Subtle Brushed Platinum top hairline separating the dock from the video.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(VibeBrushes.brushedPlatinumBorder(0.42f))
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp)
                ) {
                    val displayedPos = if (isDraggingSlider) {
                        (dragFraction * durationMs).toLong()
                    } else {
                        positionMsProvider()
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    Text(
                        text = formatDurationMs(displayedPos) + " / " + formatDurationMs(playbackState.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    // Rare Materials Download / Offline icon button in the player video window: sits on the
                    // otherwise empty right side of the time row, so the top bar and pill row never crowd on
                    // 360dp portrait phones. Wired to EntitlementManager.playerDownloadAction.
                    if (downloadAction != null && onDownloadAction != null) {
                        PlayerDownloadIconButton(
                            action = downloadAction,
                            onClick = {
                                bumpInteraction()
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDownloadAction()
                            }
                        )
                    }
                    }
                    Slider(
                        value = sliderValue(),
                        onValueChange = {
                            bumpInteraction()
                            isDraggingSlider = true
                            dragFraction = it
                        },
                        onValueChangeFinished = {
                            isDraggingSlider = false
                            bumpInteraction()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSeekTo((dragFraction * durationMs).toLong())
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = VibeColors.EmeraldGlow,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        )
                    )
                    // Balanced transport row: Shuffle, Previous, Play/Pause, Next, Repeat.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            bumpInteraction()
                            onToggleShuffle()
                        }) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (shuffleEnabled) VibeColors.EmeraldGlow else Color.White.copy(alpha = 0.8f)
                            )
                        }
                        IconButton(onClick = {
                            bumpInteraction()
                            onSkipPrevious()
                        }) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = "Previous",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Surface(
                            onClick = {
                                bumpInteraction()
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onTogglePlayPause()
                            },
                            shape = CircleShape,
                            color = Color.White,
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .size(60.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (playbackState.isBuffering) {
                                    CircularProgressIndicator(
                                        color = Color.Black,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(24.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = Color.Black,
                                        modifier = Modifier.minimumInteractiveComponentSize().size(34.dp)
                                    )
                                }
                            }
                        }
                        IconButton(onClick = {
                            bumpInteraction()
                            onSkipNext()
                        }) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = "Next",
                                tint = Color.White,
                                modifier = Modifier.minimumInteractiveComponentSize().size(32.dp)
                            )
                        }
                        IconButton(onClick = {
                            bumpInteraction()
                            onCycleRepeat()
                        }) {
                            Icon(
                                imageVector = if (repeatMode == RepeatMode.ONE) {
                                    Icons.Default.RepeatOne
                                } else {
                                    Icons.Default.Repeat
                                },
                                contentDescription = "Repeat",
                                tint = if (repeatMode != RepeatMode.OFF) {
                                    VibeColors.EmeraldGlow
                                } else {
                                    Color.White.copy(alpha = 0.8f)
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Secondary pill row: Save to Vault, Speed/Sleep Timer, Video Quality, and Up Next — single-line, zero wrapping.
                    val speedSleepActive = kotlin.math.abs(playbackState.playbackSpeed - 1.0f) > 0.01f ||
                        playbackState.sleepTimerEndOfTrack ||
                        playbackState.sleepTimerRemainingMs != null
                    val speedLabel = if (kotlin.math.abs(playbackState.playbackSpeed - 1.0f) < 0.01f) {
                        "1×"
                    } else {
                        "${playbackState.playbackSpeed}×"
                    }
                    val sleepTimerRemainingMs = playbackState.sleepTimerRemainingMs
                    val speedSleepLabel = when {
                        playbackState.sleepTimerEndOfTrack -> "$speedLabel • EOT"
                        sleepTimerRemainingMs != null && sleepTimerRemainingMs > 0L -> {
                            val mins = ((sleepTimerRemainingMs + 59_999L) / 60_000L).coerceAtLeast(1L)
                            "$speedLabel • ${mins}m"
                        }
                        else -> speedLabel
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                bumpInteraction()
                                onSaveToVault()
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = VibeColors.SmokedGlass.copy(alpha = 0.88f),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .border(0.85.dp, VibeBrushes.motherOfPearlInlay(0.42f), RoundedCornerShape(20.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                    contentDescription = "Save to Vault",
                                    tint = VibeColors.EmeraldGlow,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = "Save to Vault",
                                    style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                bumpInteraction()
                                onOpenSpeedAndSleepTimer()
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = VibeColors.SmokedGlass.copy(alpha = 0.88f),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .border(
                                width = 0.8.dp,
                                brush = if (speedSleepActive) VibeBrushes.motherOfPearlInlay(0.55f) else VibeBrushes.brushedPlatinumBorder(0.38f),
                                shape = RoundedCornerShape(20.dp)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Speed,
                                    contentDescription = "Playback speed and sleep timer",
                                    tint = if (speedSleepActive) VibeColors.EmeraldGlow else VibeColors.PlatinumMid,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = speedSleepLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        brush = if (speedSleepActive) VibeBrushes.emeraldPlatinumTextBrush else VibeBrushes.platinumTextBrush
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Video Quality pill: shows the preferred quality, or the live quality YouTube
                        // reports while on Auto. Single-line, weighted so it never collides on narrow screens.
                        val qualityActive = playbackState.preferredQuality != VideoQuality.AUTO
                        val baseQualityPillLabel = when {
                            qualityActive -> playbackState.preferredQuality.shortLabel
                            playbackState.activeQuality != VideoQuality.AUTO -> playbackState.activeQuality.shortLabel
                            else -> "Auto"
                        }
                        // Enhancement badge (e.g. "4K • HDR", "Auto • Auto HDR") so the user always knows it is live.
                        val enhancementBadge = com.vibevault.app.core.playback.VideoEnhancer.badgeLabel(
                            playbackState.videoEnhancement,
                            fullScreen = true
                        )
                        val qualityPillLabel = if (enhancementBadge != null) {
                            baseQualityPillLabel + " • " + enhancementBadge
                        } else {
                            baseQualityPillLabel
                        }
                        val enhancementLive = enhancementBadge != null
                        Surface(
                            onClick = {
                                bumpInteraction()
                                onOpenVideoQuality()
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = VibeColors.SmokedGlass.copy(alpha = 0.88f),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .border(
                                    width = 0.8.dp,
                                    brush = if (qualityActive || enhancementLive) VibeBrushes.motherOfPearlInlay(0.55f) else VibeBrushes.brushedPlatinumBorder(0.38f),
                                    shape = RoundedCornerShape(20.dp)
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.HighQuality,
                                    contentDescription = "Video quality",
                                    tint = if (qualityActive || enhancementLive) VibeColors.EmeraldGlow else VibeColors.PlatinumMid,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = qualityPillLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.platinumTextBrush),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            onClick = onOpenQueue,
                            shape = RoundedCornerShape(20.dp),
                            color = VibeColors.SmokedGlass.copy(alpha = 0.88f),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.42f), RoundedCornerShape(20.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                    contentDescription = "Up Next",
                                    tint = VibeColors.PlatinumBright,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = "Up Next",
                                    style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.platinumTextBrush),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                }
            }
        }

        // Brief "Link copied" confirmation just beneath the solid Onyx header (never over the controls).
        if (linkCopied) {
            LinkCopiedBadge(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(top = 72.dp)
            )
        }
    }
}

private const val VIDEO_ASPECT_16_9 = 16f / 9f
private const val MAX_LANDSCAPE_FILL_SCALE = 1.5f

/**
 * Depth-first search of the public view hierarchy for the WebView that hosts the official YouTube
 * IFrame player inside a YouTubePlayerView. Uses only public ViewGroup APIs (no reflection).
 */
internal fun findYouTubeIFrameWebView(root: View): WebView? {
    if (root is WebView) return root
    if (root is ViewGroup) {
        for (index in 0 until root.childCount) {
            findYouTubeIFrameWebView(root.getChildAt(index))?.let { return it }
        }
    }
    return null
}

/**
 * Compact Rare Materials Download / Offline icon button for the player video window:
 * Black Onyx circle, Smoked Glass depth, Brushed Platinum hairline (Mother-of-Pearl inlay and
 * DownloadDone glyph when the track is already saved in the Offline Library).
 */
@Composable
private fun PlayerDownloadIconButton(
    action: PlayerDownloadAction,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = CircleShape
    val alreadyOffline = action == PlayerDownloadAction.ALREADY_OFFLINE
    Surface(
        onClick = onClick,
        shape = shape,
        color = VibeColors.OnyxDeep,
        modifier = modifier
            .size(34.dp)
            .border(
                width = 0.85.dp,
                brush = if (alreadyOffline) VibeBrushes.motherOfPearlInlay(0.72f) else VibeBrushes.brushedPlatinumBorder(0.52f),
                shape = shape
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VibeColors.SmokedGlass.copy(alpha = 0.62f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (alreadyOffline) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                contentDescription = when (action) {
                    PlayerDownloadAction.ALREADY_OFFLINE -> "Saved offline"
                    PlayerDownloadAction.OPEN_IN_YOUTUBE_PARTNER -> "Offline with YouTube Premium"
                    PlayerDownloadAction.SHOW_UPGRADE -> "Offline downloads (VibeVault Pro)"
                },
                tint = if (alreadyOffline) VibeColors.EmeraldGlow else VibeColors.PearlWarm,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
