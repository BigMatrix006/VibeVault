package com.vibevault.app.ui.components

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.vibevault.app.core.playback.YouTubePlayerBridge
import com.vibevault.app.ui.theme.VibeColors

/**
 * Dual-engine persistent player host:
 * - For TrackSource.YOUTUBE: mounts ONE persistent YouTubePlayerView via movableContentOf so
 *   expanding/collapsing between the compliant >=200x200dp docked PiP Mini-Player and Full-Screen
 *   Now Playing never reloads or interrupts video playback.
 */
@Composable
fun YouTubePlayerOverlay(
    playbackState: PlaybackState,
    isExpanded: Boolean,
    dynamicColor: Color,
    isLiked: Boolean,
    youtubeBridge: YouTubePlayerBridge,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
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
    modifier: Modifier = Modifier
) {
    val track = playbackState.currentTrack ?: return
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Single persistent YouTubePlayerView instance across PiP Mini-Player and Full-Screen Now Playing.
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
            val options = IFramePlayerOptions.Builder(context)
                .controls(1)
                .rel(0)
                .ivLoadPolicy(3)
                .build()
            initialize(youtubeBridge.listener, true, options)
        }
    }

    DisposableEffect(ytPlayerView, lifecycleOwner) {
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(ytPlayerView)
            youtubeBridge.detach()
            ytPlayerView.release()
        }
    }

    val persistentYouTubeSlot = remember(ytPlayerView) {
        movableContentOf { slotModifier: Modifier ->
            AndroidView(
                factory = { ytPlayerView },
                modifier = slotModifier
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Mutually exclusive slots guarantee persistentYouTubeSlot is NEVER mounted twice
        // simultaneously (preventing WebView detach/black-screen races during expand/collapse).
        if (isExpanded) {
            FullScreenNowPlaying(
                track = track,
                playbackState = playbackState,
                dynamicColor = dynamicColor,
                isLiked = isLiked,
                onCollapse = onCollapse,
                onTogglePlayPause = onTogglePlayPause,
                onRetry = onRetry,
                onSkipNext = onSkipNext,
                onSkipPrevious = onSkipPrevious,
                onSeekTo = onSeekTo,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onToggleLike = onToggleLike,
                onOpenQueue = onOpenQueue,
                onAddToPlaylist = { onAddToPlaylist(track) },
                youtubeSlot = { persistentYouTubeSlot(it) }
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
                    onExpand = onExpand,
                    onTogglePlayPause = onTogglePlayPause,
                    onSkipNext = onSkipNext,
                    youtubeSlot = { persistentYouTubeSlot(it) }
                )
            }
        }
    }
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
    youtubeSlot: @Composable (Modifier) -> Unit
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
                youtubeSlot(Modifier.fillMaxSize())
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
                        IconButton(onClick = onExpand, modifier = Modifier.size(28.dp)) {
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
                                modifier = Modifier.size(24.dp)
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

    val durationMs = playbackState.durationMs.coerceAtLeast(1L)
    val sliderValue = if (isDraggingSlider) {
        dragFraction
    } else {
        (playbackState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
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
                IconButton(onClick = onCollapse) {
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
                    Spacer(modifier = Modifier.height(2.dp))
                    SourceBadge(source = track.source)
                }
                IconButton(onClick = onAddToPlaylist) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                        contentDescription = "Add to playlist",
                        tint = VibeColors.TextPrimary
                    )
                }
            }

            // Stage: Compliant 16:9 YouTube Video Viewport OR Dynamic Album Art
            if (youtubeSlot != null) {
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
                    youtubeSlot(Modifier.fillMaxSize())
                }
                playbackState.errorMessage?.let { err ->
                    PlaybackErrorRecoveryCard(
                        errorMessage = err,
                        onRetry = onRetry,
                        onSkipNext = onSkipNext,
                        onOpenInYouTube = {
                            val ytIntent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://www.youtube.com/watch?v=${track.externalId}")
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
                    value = sliderValue,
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
                    val displayedPos = if (isDraggingSlider) (dragFraction * durationMs).toLong() else playbackState.positionMs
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
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                }
                IconButton(onClick = onSkipNext, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Next",
                        tint = VibeColors.TextPrimary,
                        modifier = Modifier.size(34.dp)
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
                    color = VibeColors.SurfaceElevated.copy(alpha = 0.85f)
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
                            style = MaterialTheme.typography.labelLarge,
                            color = VibeColors.TextPrimary
                        )
                    }
                }

                Surface(
                    onClick = onOpenQueue,
                    shape = RoundedCornerShape(20.dp),
                    color = VibeColors.SurfaceElevated.copy(alpha = 0.85f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Queue",
                            tint = VibeColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Up Next",
                            style = MaterialTheme.typography.labelLarge,
                            color = VibeColors.TextPrimary
                        )
                    }
                }
            }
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
