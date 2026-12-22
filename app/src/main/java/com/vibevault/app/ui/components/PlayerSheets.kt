package com.vibevault.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.model.DspState
import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.QueueState
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.playback.AudioDspController
import com.vibevault.app.ui.theme.VibeColors

private val eqPresets = listOf(
    Triple("Flat", listOf(0, 0, 0, 0, 0), 0 to 0),
    Triple("Bass Boost", listOf(650, 420, 0, 120, 260), 650 to 250),
    Triple("Vocal", listOf(-150, 120, 480, 380, 150), 100 to 200),
    Triple("Electronic", listOf(520, 260, -100, 320, 560), 500 to 300),
    Triple("Late Night", listOf(300, 150, -120, -80, 120), 250 to 150)
)

private val bandLabels = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DspEqualizerSheet(
    dspState: DspState,
    dspController: AudioDspController,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VibeColors.SurfaceLow,
        contentColor = VibeColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Equalizer,
                        contentDescription = null,
                        tint = VibeColors.Emerald
                    )
                    Column {
                        Text("Audio DSP & Equalizer", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Active for native Audius Media3 playback",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VibeColors.TextSecondary
                        )
                    }
                }
                Switch(
                    checked = dspState.enabled,
                    onCheckedChange = { dspController.setEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = VibeColors.Emerald
                    )
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                eqPresets.forEach { (name, bands, extras) ->
                    FilterChip(
                        selected = dspState.presetName == name,
                        onClick = {
                            dspController.setEnabled(true)
                            dspController.applyPreset(name, bands, extras.first, extras.second)
                        },
                        label = { Text(name) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VibeColors.Emerald,
                            selectedLabelColor = Color.Black
                        )
                    )
                }
            }

            HorizontalDivider(color = VibeColors.BorderSubtle)

            dspState.bandLevelsMb.forEachIndexed { idx, levelMb ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = bandLabels.getOrElse(idx) { "B${idx + 1}" },
                        style = MaterialTheme.typography.labelLarge,
                        color = VibeColors.TextSecondary,
                        modifier = Modifier.size(width = 50.dp, height = 20.dp)
                    )
                    Slider(
                        value = levelMb.toFloat(),
                        onValueChange = { dspController.setBandLevel(idx, it.toInt()) },
                        valueRange = -1500f..1500f,
                        enabled = dspState.enabled,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = VibeColors.Emerald,
                            activeTrackColor = VibeColors.Emerald
                        )
                    )
                    Text(
                        text = "${levelMb / 100} dB",
                        style = MaterialTheme.typography.labelSmall,
                        color = VibeColors.TextPrimary
                    )
                }
            }

            HorizontalDivider(color = VibeColors.BorderSubtle)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Bass", style = MaterialTheme.typography.labelLarge, color = VibeColors.TextSecondary)
                Slider(
                    value = dspState.bassBoostStrength.toFloat(),
                    onValueChange = { dspController.setBassBoost(it.toInt()) },
                    valueRange = 0f..1000f,
                    enabled = dspState.enabled,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = VibeColors.AudiusViolet,
                        activeTrackColor = VibeColors.AudiusViolet
                    )
                )
                Text("${dspState.bassBoostStrength / 10}%", style = MaterialTheme.typography.labelSmall)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Gain", style = MaterialTheme.typography.labelLarge, color = VibeColors.TextSecondary)
                Slider(
                    value = dspState.loudnessGainMb.toFloat(),
                    onValueChange = { dspController.setLoudnessGain(it.toInt()) },
                    valueRange = 0f..1000f,
                    enabled = dspState.enabled,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = VibeColors.EmeraldGlow,
                        activeTrackColor = VibeColors.EmeraldGlow
                    )
                )
                Text("+${dspState.loudnessGainMb / 100} dB", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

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
        containerColor = VibeColors.SurfaceLow,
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
                Text("Up Next (${queueState.items.size})", style = MaterialTheme.typography.titleLarge)
            }

            if (queueState.items.isEmpty()) {
                Text(
                    text = "Your queue is empty. Tap any YouTube or Audius track to start listening.",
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
        containerColor = VibeColors.SurfaceLow,
        contentColor = VibeColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Save to Playlist", style = MaterialTheme.typography.titleLarge)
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
