package com.vibevault.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import com.vibevault.app.core.entitlement.PlayerDownloadAction
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.QueueState
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.AmbientLightBucket
import com.vibevault.app.core.model.VideoEnhancementConfig
import com.vibevault.app.core.model.VideoEnhancementEngineTier
import com.vibevault.app.core.model.VideoEnhancementPreset
import com.vibevault.app.core.model.VideoQuality
import com.vibevault.app.core.playback.VideoEnhancer
import kotlin.math.roundToInt
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
    queueState: QueueState,
    isPlaying: Boolean,
    onSelectTrack: (Track) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = VibeColors.OnyxMid,
        contentColor = VibeColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = VibeColors.Emerald)
                Text("Up Next (${queueState.items.size})", style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.platinumTextBrush))
            }

            if (queueState.items.isEmpty()) {
                Text(
                    text = "Your queue is empty. Tap any YouTube song or music video to start listening.",
                    color = VibeColors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(queueState.items, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                        TrackRowItem(
                            track = track,
                            isCurrent = idx == queueState.currentIndex,
                            isPlaying = isPlaying,
                            onClick = {
                                onSelectTrack(track)
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    track: Track,
    playlists: List<PlaylistSummary>,
    onAddToPlaylist: (Long, Track) -> Unit,
    onCreatePlaylistAndAdd: (String, Track) -> Unit,
    onDismiss: () -> Unit
) {
    var newPlaylistName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = VibeColors.OnyxMid,
        contentColor = VibeColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Save to Mood Vault", style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush))
            Text(
                text = "${track.title} — ${track.artist}",
                style = MaterialTheme.typography.bodyMedium,
                color = VibeColors.TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text("New playlist name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                Button(
                    onClick = {
                        val trimmed = newPlaylistName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreatePlaylistAndAdd(trimmed, track)
                            onDismiss()
                        }
                    },
                    enabled = newPlaylistName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VibeColors.Emerald,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            if (playlists.isNotEmpty()) {
                HorizontalDivider(color = VibeColors.BorderSubtle)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(playlists, key = { _, p -> p.id }) { _, playlist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(VibeColors.SurfaceCard)
                                .clickable {
                                    onAddToPlaylist(playlist.id, track)
                                    onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(playlist.name, style = MaterialTheme.typography.titleMedium)
                                if (playlist.description.isNotBlank()) {
                                    Text(
                                        playlist.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VibeColors.TextSecondary
                                    )
                                }
                            }
                            Icon(Icons.Default.Add, contentDescription = "Add", tint = VibeColors.Emerald)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeedAndSleepTimerSheet(
    playbackSpeed: Float,
    sleepTimerRemainingMs: Long?,
    sleepTimerEndOfTrack: Boolean,
    onSelectSpeed: (Float) -> Unit,
    onSelectSleepMinutes: (Int?) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onDismiss: () -> Unit
) {
    val speedOptions = listOf(0.75f, 1.0f, 1.25f, 1.5f)
    val timerOptions = listOf(15, 30, 45, 60)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = VibeColors.OnyxMid,
        contentColor = VibeColors.PlatinumBright
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Playback Speed & Sleep Timer",
                style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.platinumTextBrush),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Playback Speed",
                    style = MaterialTheme.typography.titleMedium.copy(brush = VibeBrushes.motherOfPearlTextBrush)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    speedOptions.forEach { speed ->
                        val selected = kotlin.math.abs(playbackSpeed - speed) < 0.01f
                        val label = if (speed == 1.0f) "1×" else "${speed}×"
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectSpeed(speed) },
                            label = {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = VibeColors.SmokedGlass,
                                labelColor = VibeColors.PlatinumMid,
                                selectedContainerColor = VibeColors.Emerald,
                                selectedLabelColor = Color.Black
                            )
                        )
                    }
                }
            }

            HorizontalDivider(color = VibeColors.PlatinumSlate.copy(alpha = 0.25f))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val timerStatus = when {
                    sleepTimerEndOfTrack -> "Sleep Timer • Ends after current track"
                    sleepTimerRemainingMs != null && sleepTimerRemainingMs > 0L -> {
                        val mins = ((sleepTimerRemainingMs + 59_999L) / 60_000L).coerceAtLeast(1L)
                        "Sleep Timer • ${mins}m left"
                    }
                    else -> "Sleep Timer • Off"
                }
                Text(
                    text = timerStatus,
                    style = MaterialTheme.typography.titleMedium.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !sleepTimerEndOfTrack && sleepTimerRemainingMs == null,
                        onClick = { onSelectSleepMinutes(null) },
                        label = { Text("Off", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = VibeColors.SmokedGlass,
                            labelColor = VibeColors.PlatinumMid,
                            selectedContainerColor = VibeColors.Emerald,
                            selectedLabelColor = Color.Black
                        )
                    )
                    timerOptions.forEach { mins ->
                        val activeMins = sleepTimerRemainingMs?.let { ((it + 59_999L) / 60_000L).toInt() }
                        FilterChip(
                            selected = !sleepTimerEndOfTrack && activeMins == mins,
                            onClick = { onSelectSleepMinutes(mins) },
                            label = { Text("${mins}m", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = VibeColors.SmokedGlass,
                                labelColor = VibeColors.PlatinumMid,
                                selectedContainerColor = VibeColors.Emerald,
                                selectedLabelColor = Color.Black
                            )
                        )
                    }
                    FilterChip(
                        selected = sleepTimerEndOfTrack,
                        onClick = onSelectEndOfTrack,
                        label = { Text("End of Track", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = VibeColors.SmokedGlass,
                            labelColor = VibeColors.PlatinumMid,
                            selectedContainerColor = VibeColors.Emerald,
                            selectedLabelColor = Color.Black
                        )
                    )
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoQualitySheet(
    preferredQuality: VideoQuality,
    activeQuality: VideoQuality,
    onSelectQuality: (VideoQuality) -> Unit,
    onDismiss: () -> Unit,
    onEnterFullScreen: () -> Unit = onDismiss,
    videoEnhancement: VideoEnhancementConfig = VideoEnhancementConfig(),
    onSelectEnhancementPreset: (VideoEnhancementPreset) -> Unit = { _ -> },
    onUpdateCustomEnhancement: (contrast: Float, saturation: Float, brightness: Float, warmth: Float, hdrBoost: Boolean) -> Unit =
        { _, _, _, _, _ -> },
    onUpdateCustomEnhancementV2: (sharpness: Float, vibrance: Float, filmicStrength: Float, warmth: Float, hdrBoost: Boolean) -> Unit =
        { _, _, _, _, _ -> },
    onSetAmbientAdaptive: (Boolean) -> Unit = { _ -> },
    onSetCompareOriginal: (compare: Boolean, splitPosition: Float) -> Unit = { _, _ -> },
    onSetSplitPosition: (Float) -> Unit = { _ -> },
    ambientLightBucket: AmbientLightBucket? = null,
    engineTier: VideoEnhancementEngineTier = currentVideoEnhancementTier(),
    onResetCustomEnhancement: () -> Unit = onDismiss,
    onToggleEnhancement: () -> Unit = onDismiss,
    isOfflineTrack: Boolean = false,
    onOpenInYouTube: (() -> Unit)? = null,
    copyLinkUrl: String? = null,
    downloadAction: PlayerDownloadAction? = null,
    onDownloadAction: (() -> Unit)? = null,
    onOpenAudioEq: (() -> Unit)? = null,
    audioEqEnabled: Boolean = false
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    var linkCopiedTick by remember { mutableIntStateOf(0) }
    var linkCopied by remember { mutableStateOf(false) }
    LaunchedEffect(linkCopiedTick) {
        if (linkCopiedTick > 0) {
            linkCopied = true
            delay(1800L)
            linkCopied = false
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrimColor = Color.Black.copy(alpha = 0.28f),
        containerColor = VibeColors.OnyxDeep.copy(alpha = 0.94f),
        contentColor = VibeColors.PlatinumBright
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.HighQuality, contentDescription = null, tint = VibeColors.EmeraldGlow)
                Text(
                    text = "Video Quality & Enhance",
                    style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.platinumTextBrush),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Live stream badge: native file badge for offline tracks, or real YouTube live quality.
            val liveLabel = when {
                isOfflineTrack -> "Native Offline File (Full Source Quality)"
                activeQuality == VideoQuality.AUTO -> "Live stream: Auto (adaptive)"
                else -> "Live stream: " + activeQuality.label
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = VibeColors.SmokedGlass.copy(alpha = 0.88f),
                modifier = Modifier.border(0.8.dp, VibeBrushes.motherOfPearlInlay(0.5f), RoundedCornerShape(20.dp))
            ) {
                Text(
                    text = liveLabel,
                    style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }

            if (!isOfflineTrack) Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.38f), RoundedCornerShape(16.dp)),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                VideoQuality.MENU_OPTIONS.forEach { quality ->
                    val selected = quality == preferredQuality
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (selected) VibeColors.Emerald.copy(alpha = 0.16f) else VibeColors.SmokedGlass.copy(alpha = 0.55f)
                            )
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectQuality(quality)
                                }
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = quality.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (selected) VibeColors.EmeraldGlow else VibeColors.PlatinumBright,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = VibeColors.EmeraldGlow,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Video Enhance section: real-time GPU enhancement presets, right below the quality picker
            // and above the Full Screen button.
            VideoEnhanceSection(
                videoEnhancement = videoEnhancement,
                engineTier = engineTier,
                ambientLightBucket = ambientLightBucket,
                onSelectPreset = onSelectEnhancementPreset,
                onUpdateCustomV2 = onUpdateCustomEnhancementV2,
                onUpdateCustomLegacy = onUpdateCustomEnhancement,
                onSetAmbientAdaptive = onSetAmbientAdaptive,
                onSetCompareOriginal = onSetCompareOriginal,
                onSetSplitPosition = onSetSplitPosition,
                onResetCustom = onResetCustomEnhancement,
                onToggleEnhancement = onToggleEnhancement
            )

            // Full Screen action: check the quality, then jump straight into edge-to-edge full-screen video.
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onEnterFullScreen()
                },
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VibeColors.Emerald,
                    contentColor = Color.Black
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .border(0.9.dp, VibeBrushes.brushedPlatinumBorder(0.55f), RoundedCornerShape(24.dp))
            ) {
                Icon(
                    imageVector = Icons.Default.Fullscreen,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = "Full Screen",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!isOfflineTrack && onOpenInYouTube != null) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                OutlinedButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenInYouTube()
                    },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = VibeColors.PlatinumBright,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        // Shorter label when the Copy Link pill shares the row, so neither label gets cut off.
                        text = if (copyLinkUrl != null) "Open in YouTube" else "Open in YouTube (Official Offline)",
                        color = VibeColors.PlatinumBright,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Copy Link pill beside Open in YouTube: only for tracks with a real shareable URL.
                if (copyLinkUrl != null) {
                    val pillShape = RoundedCornerShape(24.dp)
                    Surface(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                            val written = clipboard != null && runCatching {
                                clipboard.setPrimaryClip(
                                    android.content.ClipData.newPlainText("VibeVault Track Link", copyLinkUrl)
                                )
                            }.isSuccess
                            if (written) linkCopiedTick++
                        },
                        shape = pillShape,
                        color = VibeColors.OnyxDeep,
                        modifier = Modifier
                            .height(46.dp)
                            .border(
                                width = 0.9.dp,
                                brush = if (linkCopied) VibeBrushes.motherOfPearlInlay(0.72f) else VibeBrushes.brushedPlatinumBorder(0.52f),
                                shape = pillShape
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .height(46.dp)
                                .background(VibeColors.SmokedGlass.copy(alpha = 0.72f))
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (linkCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = "Copy link",
                                tint = VibeColors.PearlWarm,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (linkCopied) "Link copied" else "Copy Link",
                                style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
              }
            }

            // Rare Materials Offline / Download + Audio EQ pills (single-line, equal width, zero overlap).
            if ((downloadAction != null && onDownloadAction != null) || onOpenAudioEq != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (downloadAction != null && onDownloadAction != null) {
                        val alreadyOffline = downloadAction == PlayerDownloadAction.ALREADY_OFFLINE
                        RareMaterialsSheetPill(
                            icon = if (alreadyOffline) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                            label = when (downloadAction) {
                                PlayerDownloadAction.ALREADY_OFFLINE -> "Saved Offline"
                                PlayerDownloadAction.OPEN_IN_YOUTUBE_PARTNER -> "Offline"
                                PlayerDownloadAction.SHOW_UPGRADE -> "Offline • Pro"
                            },
                            contentDescription = when (downloadAction) {
                                PlayerDownloadAction.ALREADY_OFFLINE -> "Already saved in the Offline Library"
                                PlayerDownloadAction.OPEN_IN_YOUTUBE_PARTNER -> "Offline with YouTube Premium"
                                PlayerDownloadAction.SHOW_UPGRADE -> "Offline downloads need VibeVault Pro"
                            },
                            highlighted = alreadyOffline,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDownloadAction()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (onOpenAudioEq != null) {
                        RareMaterialsSheetPill(
                            icon = Icons.Rounded.Equalizer,
                            label = if (audioEqEnabled) "Audio EQ • On" else "Audio EQ",
                            contentDescription = "Audio Enhancement and EQ",
                            highlighted = audioEqEnabled,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenAudioEq()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Text(
                text = if (isOfflineTrack) {
                    "Playing directly from your device's Offline Library. GPU Video Enhance works 100% offline."
                } else {
                    "YouTube's adaptive player may step down quality on slower connections."
                },
                style = MaterialTheme.typography.bodySmall,
                color = VibeColors.TextSecondary
            )
        }
    }
}


/**
 * Rare Materials v2 "Video Enhance" section hosted inside the Video Quality & Enhance sheet.
 * Features an honest hardware tier badge ("AGSL HDR" vs "Color Matrix"), a 3-way Off | Auto | On
 * control, curated presets (Cinema HDR, Vivid, Night OLED, Concert Live, Custom), Ambient Adaptive
 * room-light toggle, live Before/After Compare with draggable Split Wipe (uSplitX), and 4 Custom
 * tuning sliders (Sharpness, Vibrance, Contrast, Warmth) + Reset.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoEnhanceSection(
    videoEnhancement: VideoEnhancementConfig,
    engineTier: VideoEnhancementEngineTier,
    ambientLightBucket: AmbientLightBucket?,
    onSelectPreset: (VideoEnhancementPreset) -> Unit,
    onUpdateCustomV2: (sharpness: Float, vibrance: Float, filmicStrength: Float, warmth: Float, hdrBoost: Boolean) -> Unit,
    onUpdateCustomLegacy: (contrast: Float, saturation: Float, brightness: Float, warmth: Float, hdrBoost: Boolean) -> Unit,
    onSetAmbientAdaptive: (Boolean) -> Unit,
    onSetCompareOriginal: (compare: Boolean, splitPosition: Float) -> Unit,
    onSetSplitPosition: (Float) -> Unit,
    onResetCustom: () -> Unit,
    onToggleEnhancement: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val preset = videoEnhancement.preset
    val enhanceOn = preset != VideoEnhancementPreset.OFF
    val isManualOn = preset != VideoEnhancementPreset.OFF && preset != VideoEnhancementPreset.AUTO
    val isAgslTier = engineTier == VideoEnhancementEngineTier.AGSL_SHADER

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(VibeColors.SmokedGlass.copy(alpha = 0.62f))
            .border(0.8.dp, VibeBrushes.brushedPlatinumBorder(0.42f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header row: title + honest hardware engine badge ("AGSL HDR" vs "Color Matrix")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = if (enhanceOn) VibeColors.EmeraldGlow else VibeColors.PlatinumMid,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Video Enhance",
                style = MaterialTheme.typography.titleMedium.copy(brush = VibeBrushes.platinumTextBrush),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VibeColors.OnyxMid.copy(alpha = 0.92f),
                modifier = Modifier.border(
                    0.8.dp,
                    if (isAgslTier && enhanceOn) VibeBrushes.motherOfPearlInlay(0.68f)
                    else VibeBrushes.brushedPlatinumBorder(0.40f),
                    RoundedCornerShape(14.dp)
                )
            ) {
                Text(
                    text = engineTier.badgeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        }

        // Clean 3-way control: Off | Auto | On
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(VibeColors.OnyxDeep.copy(alpha = 0.85f))
                .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.35f), RoundedCornerShape(14.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val modeItems = listOf(
                Triple("Off", preset == VideoEnhancementPreset.OFF) {
                    if (preset != VideoEnhancementPreset.OFF) onToggleEnhancement()
                },
                Triple("Auto", preset == VideoEnhancementPreset.AUTO) {
                    onSelectPreset(VideoEnhancementPreset.AUTO)
                },
                Triple("On", isManualOn) {
                    if (!isManualOn) onSelectPreset(VideoEnhancementPreset.CINEMA_HDR)
                }
            )
            modeItems.forEach { (label, selected, onClick) ->
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    },
                    shape = RoundedCornerShape(11.dp),
                    color = if (selected) VibeColors.SmokedGlass else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .border(
                            width = if (selected) 0.9.dp else 0.dp,
                            brush = if (selected) VibeBrushes.motherOfPearlInlay(0.72f)
                            else VibeBrushes.brushedPlatinumBorder(0f),
                            shape = RoundedCornerShape(11.dp)
                        )
                ) {
                    Text(
                        text = label,
                        style = if (selected) {
                            MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush)
                        } else {
                            MaterialTheme.typography.labelLarge.copy(color = VibeColors.PlatinumMid)
                        },
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp, horizontal = 6.dp)
                    )
                }
            }
        }

        // Curated preset pills with Mother-of-Pearl inlay active border & haptic tick
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            VideoEnhancementPreset.CURATED_PRESETS.forEach { option ->
                val selected = option == preset
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectPreset(option)
                    },
                    shape = RoundedCornerShape(18.dp),
                    color = if (selected) VibeColors.OnyxDeep else VibeColors.OnyxMid.copy(alpha = 0.82f),
                    modifier = Modifier.border(
                        width = if (selected) 1.0.dp else 0.7.dp,
                        brush = if (selected) VibeBrushes.motherOfPearlInlay(0.80f)
                        else VibeBrushes.brushedPlatinumBorder(0.32f),
                        shape = RoundedCornerShape(18.dp)
                    )
                ) {
                    Text(
                        text = option.label,
                        style = if (selected) {
                            MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush)
                        } else {
                            MaterialTheme.typography.labelLarge.copy(color = VibeColors.PlatinumMid)
                        },
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Text(
            text = when (preset) {
                VideoEnhancementPreset.AUTO -> "Auto: Cinema HDR while watching full-screen, neutral in the Mini-Player."
                VideoEnhancementPreset.OFF -> "Enhancement is off (bit-exact original video)."
                VideoEnhancementPreset.CINEMA_HDR -> "Cinema HDR: CAS crispness, filmic tone mapping & skin-safe color."
                VideoEnhancementPreset.VIVID_CLARITY -> "Vivid: punchy local detail and vibrant color with highlight protection."
                VideoEnhancementPreset.NIGHT_OLED -> "Night OLED: warm, eye-comfortable curve with true OLED blacks."
                VideoEnhancementPreset.CONCERT_LIVE -> "Concert Live: crisp stage detail with protected bright stage lights."
                VideoEnhancementPreset.CUSTOM -> "Custom: fine-tune sharpness, vibrance, contrast and warmth."
            },
            style = MaterialTheme.typography.bodySmall,
            color = VibeColors.TextSecondary
        )

        // Ambient Adaptive room-light switch + live bucket badge
        if (enhanceOn) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ambient Adaptive",
                        style = MaterialTheme.typography.labelLarge,
                        color = VibeColors.PlatinumBright,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (videoEnhancement.ambientAdaptive) {
                            ambientLightBucket?.let { "Room light: " + it.label } ?: "Adapts to room light automatically"
                        } else {
                            "Fixed preset brightness & contrast"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VibeColors.TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = videoEnhancement.ambientAdaptive,
                    onCheckedChange = { checked ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSetAmbientAdaptive(checked)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = VibeColors.Emerald,
                        uncheckedThumbColor = VibeColors.PlatinumMid,
                        uncheckedTrackColor = VibeColors.OnyxMid
                    )
                )
            }

            // Before / After Compare toggle + sleek draggable Split Wipe slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Before / After Compare",
                    style = MaterialTheme.typography.labelLarge,
                    color = VibeColors.PlatinumBright,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val nextCompare = !videoEnhancement.compareOriginal
                        val defaultSplit = if (nextCompare && isAgslTier) 0.5f else 0f
                        onSetCompareOriginal(nextCompare, defaultSplit)
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = if (videoEnhancement.compareOriginal) VibeColors.OnyxDeep else VibeColors.OnyxMid,
                    modifier = Modifier.border(
                        0.85.dp,
                        if (videoEnhancement.compareOriginal) VibeBrushes.motherOfPearlInlay(0.78f)
                        else VibeBrushes.brushedPlatinumBorder(0.36f),
                        RoundedCornerShape(16.dp)
                    )
                ) {
                    Text(
                        text = if (videoEnhancement.compareOriginal) "Comparing" else "Compare",
                        style = if (videoEnhancement.compareOriginal) {
                            MaterialTheme.typography.labelMedium.copy(brush = VibeBrushes.motherOfPearlTextBrush)
                        } else {
                            MaterialTheme.typography.labelMedium.copy(color = VibeColors.PlatinumMid)
                        },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            if (videoEnhancement.compareOriginal && isAgslTier) {
                EnhancementSlider(
                    label = "Split Wipe (Original | Enhanced)",
                    value = videoEnhancement.splitPosition,
                    range = VideoEnhancer.SPLIT_MIN..VideoEnhancer.SPLIT_MAX,
                    valueText = (videoEnhancement.splitPosition * 100f).roundToInt().toString() + "%",
                    onChange = { onSetSplitPosition(it) }
                )
            }
        }

        // 4 Tactile Sliders when Custom is selected: Sharpness, Vibrance, Contrast, Warmth + Reset
        if (preset == VideoEnhancementPreset.CUSTOM) {
            val custom = videoEnhancement
            EnhancementSlider(
                label = "Sharpness",
                value = custom.sharpness,
                range = VideoEnhancer.SHARPNESS_MIN..VideoEnhancer.SHARPNESS_MAX,
                valueText = (custom.sharpness * 100f).roundToInt().toString() + "%",
                onChange = {
                    onUpdateCustomV2(it, custom.vibrance, custom.filmicStrength, custom.warmth, custom.hdrBoost)
                }
            )
            EnhancementSlider(
                label = "Vibrance",
                value = custom.vibrance,
                range = VideoEnhancer.VIBRANCE_MIN..VideoEnhancer.VIBRANCE_MAX,
                valueText = (if (custom.vibrance > 0f) "+" else "") + (custom.vibrance * 100f).roundToInt() + "%",
                onChange = {
                    onUpdateCustomV2(custom.sharpness, it, custom.filmicStrength, custom.warmth, custom.hdrBoost)
                }
            )
            EnhancementSlider(
                label = "Contrast",
                value = custom.filmicStrength,
                range = VideoEnhancer.FILMIC_MIN..VideoEnhancer.FILMIC_MAX,
                valueText = (custom.filmicStrength * 100f).roundToInt().toString() + "%",
                onChange = {
                    onUpdateCustomV2(custom.sharpness, custom.vibrance, it, custom.warmth, custom.hdrBoost)
                }
            )
            EnhancementSlider(
                label = "Warmth",
                value = custom.warmth,
                range = VideoEnhancer.WARMTH_MIN..VideoEnhancer.WARMTH_MAX,
                valueText = (if (custom.warmth > 0f) "+" else "") + (custom.warmth * 100f).roundToInt(),
                onChange = {
                    onUpdateCustomV2(custom.sharpness, custom.vibrance, custom.filmicStrength, it, custom.hdrBoost)
                    if (!isAgslTier) {
                        onUpdateCustomLegacy(custom.contrast, custom.saturation, custom.brightness, it, custom.hdrBoost)
                    }
                }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HDR Screen Boost",
                    style = MaterialTheme.typography.bodyLarge,
                    color = VibeColors.PlatinumBright,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = custom.hdrBoost,
                    onCheckedChange = { checked ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onUpdateCustomV2(custom.sharpness, custom.vibrance, custom.filmicStrength, custom.warmth, checked)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = VibeColors.Emerald,
                        uncheckedThumbColor = VibeColors.PlatinumMid,
                        uncheckedTrackColor = VibeColors.OnyxMid
                    )
                )
                Spacer(modifier = Modifier.width(10.dp))
                OutlinedButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onResetCustom()
                    },
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text("Reset", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun EnhancementSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = VibeColors.PlatinumMid,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = VibeColors.EmeraldGlow,
                activeTrackColor = VibeColors.Emerald,
                inactiveTrackColor = VibeColors.OnyxMid
            ),
            modifier = Modifier.fillMaxWidth().height(32.dp)
        )
    }
}

/** Rare Materials pill used for the Offline / Download and Audio EQ actions in the Quality sheet. */
@Composable
private fun RareMaterialsSheetPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(24.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = VibeColors.OnyxDeep,
        modifier = modifier
            .height(46.dp)
            .border(
                width = 0.9.dp,
                brush = if (highlighted) VibeBrushes.motherOfPearlInlay(0.72f) else VibeBrushes.brushedPlatinumBorder(0.52f),
                shape = shape
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .background(VibeColors.SmokedGlass.copy(alpha = 0.72f))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (highlighted) VibeColors.EmeraldGlow else VibeColors.PearlWarm,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
