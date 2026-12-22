package com.vibevault.app.ui.components

import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.vibevault.app.core.model.PlaybackState
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.VideoEnhancementConfig
import com.vibevault.app.core.playback.OfflinePlayerBridge
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors

/**
 * Hardware-accelerated TextureView surface for offline MP4 videos with full landscape fillScale
 * and real-time GPU Video Enhancement parity.
 */
@Composable
internal fun OfflineVideoSurface(
    offlineBridge: OfflinePlayerBridge,
    videoEnhancement: VideoEnhancementConfig,
    isExpanded: Boolean,
    fillScale: Float,
    ambientLux: Float? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val offlineTextureView = remember(context) {
        TextureView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isOpaque = true
        }
    }
    LaunchedEffect(offlineTextureView, videoEnhancement, isExpanded, ambientLux) {
        applyVideoEnhancementToView(
            offlineTextureView,
            videoEnhancement,
            fullScreen = isExpanded,
            ambientLux = ambientLux
        )
    }
    DisposableEffect(offlineBridge, offlineTextureView) {
        offlineBridge.attachTextureView(offlineTextureView)
        onDispose {
            applyVideoEnhancementToView(
                offlineTextureView,
                VideoEnhancementConfig(),
                fullScreen = false
            )
            offlineBridge.attachTextureView(null)
        }
    }
    AndroidView(
        factory = { offlineTextureView },
        modifier = modifier
            .background(Color.Black)
            .graphicsLayer {
                scaleX = fillScale
                scaleY = fillScale
            }
    )
}

/**
 * Rare Materials surface for offline MP3 audio tracks (embedded album art + OFFLINE MP3 badge +
 * live audio visualizer bars).
 */
@Composable
internal fun OfflineMp3VisualSurface(
    track: Track,
    playbackState: PlaybackState,
    isExpanded: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        VibeColors.Emerald.copy(alpha = 0.24f),
                        VibeColors.OnyxMid,
                        VibeColors.OnyxDeep
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!track.artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (isExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(VibeColors.OnyxDeep.copy(alpha = 0.35f))
                )
            }
        }
        if (isExpanded) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(horizontal = 28.dp)
            ) {
                if (track.artworkUrl.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .size(136.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(VibeColors.SmokedGlass)
                            .border(1.2.dp, VibeBrushes.brushedPlatinumBorder(0.65f), RoundedCornerShape(28.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AudioFile,
                            contentDescription = "Offline MP3",
                            tint = VibeColors.EmeraldGlow,
                            modifier = Modifier.size(60.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = VibeColors.OnyxDeep.copy(alpha = 0.85f),
                    modifier = Modifier.border(0.8.dp, VibeBrushes.motherOfPearlInlay(0.55f), RoundedCornerShape(20.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.OfflinePin,
                            contentDescription = null,
                            tint = VibeColors.EmeraldGlow,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "OFFLINE MP3",
                            style = MaterialTheme.typography.labelMedium.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (playbackState.audioLevels.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.Bottom,
                        modifier = Modifier.height(40.dp)
                    ) {
                        playbackState.audioLevels.forEach { level ->
                            Box(
                                modifier = Modifier
                                    .width(5.dp)
                                    .height((8f + level * 30f).dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(VibeColors.EmeraldGlow.copy(alpha = 0.85f))
                            )
                        }
                    }
                }
            }
        } else if (track.artworkUrl.isNullOrBlank()) {
            Icon(
                imageVector = Icons.Default.AudioFile,
                contentDescription = "Offline MP3",
                tint = VibeColors.EmeraldGlow,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
