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
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.QueueState
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.VideoQuality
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
    onEnterFullScreen: () -> Unit = onDismiss
) {
    val haptics = LocalHapticFeedback.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = VibeColors.OnyxDeep,
        contentColor = VibeColors.PlatinumBright
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.HighQuality, contentDescription = null, tint = VibeColors.EmeraldGlow)
                Text(
                    text = "Video Quality",
                    style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.platinumTextBrush),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Live stream badge: the real quality YouTube reports through onPlaybackQualityChange.
            val liveLabel = if (activeQuality == VideoQuality.AUTO) {
                "Live stream: Auto (adaptive)"
            } else {
                "Live stream: " + activeQuality.label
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

            Column(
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

            Text(
                text = "YouTube's adaptive player may step down quality on slower connections.",
                style = MaterialTheme.typography.bodySmall,
                color = VibeColors.TextSecondary
            )
        }
    }
}
