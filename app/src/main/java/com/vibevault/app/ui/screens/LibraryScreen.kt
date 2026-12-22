package com.vibevault.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.Track
import com.vibevault.app.ui.components.TrackRowItem
import com.vibevault.app.ui.theme.VibeColors

private enum class VaultTab(val label: String) {
    MOOD_VAULTS("Mood Vaults"),
    VAULTED_VIBES("Vaulted Vibes"),
    HISTORY("History")
}

@Composable
fun LibraryScreen(
    playlists: List<PlaylistSummary>,
    likedTracks: List<Track>,
    recentTracks: List<Track>,
    selectedPlaylist: PlaylistSummary?,
    selectedPlaylistTracks: List<Track>,
    likedIds: Set<String>,
    currentTrackId: String?,
    isPlaying: Boolean,
    bottomSpacer: Dp,
    onSelectPlaylist: (PlaylistSummary?) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onRemoveTrackFromPlaylist: (Long, String) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit
) {
    var activeTab by remember { mutableStateOf(VaultTab.MOOD_VAULTS) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = VibeColors.SurfaceElevated,
            titleContentColor = VibeColors.TextPrimary,
            textContentColor = VibeColors.TextSecondary,
            title = { Text("New Mood Vault") },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text("Midnight Drive, Focus Vault...") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newPlaylistName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreatePlaylist(trimmed)
                            newPlaylistName = ""
                            showCreateDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VibeColors.Emerald,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel", color = VibeColors.TextSecondary)
                }
            }
        )
    }

    // Inline Mood Vault Detail View
    if (selectedPlaylist != null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VibeColors.ObsidianBg)
                .padding(top = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onSelectPlaylist(null) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = VibeColors.TextPrimary)
                    }
                    Column {
                        Text(selectedPlaylist.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${selectedPlaylistTracks.size} vaulted vibes",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VibeColors.TextSecondary
                        )
                    }
                }
                if (selectedPlaylistTracks.isNotEmpty()) {
                    Button(
                        onClick = { onPlayTrack(selectedPlaylistTracks.first(), selectedPlaylistTracks) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VibeColors.Emerald,
                            contentColor = Color.Black
                        ),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Play")
                    }
                }
            }

            if (selectedPlaylistTracks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "This Mood Vault is ready for your vibes. Tap + on any YouTube or Audius track to vault it here.",
                        color = VibeColors.TextSecondary,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = bottomSpacer + 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(selectedPlaylistTracks, key = { "pl_${selectedPlaylist.id}_${it.id}" }) { track ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackRowItem(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying,
                                isLiked = track.id in likedIds || track.isLiked,
                                onClick = { onPlayTrack(track, selectedPlaylistTracks) },
                                onLikeClick = { onToggleLike(track) },
                                onAddToPlaylistClick = { onAddToPlaylist(track) },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onRemoveTrackFromPlaylist(selectedPlaylist.id, track.id) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RemoveCircleOutline,
                                    contentDescription = "Remove from Mood Vault",
                                    tint = VibeColors.TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VibeColors.ObsidianBg)
            .padding(top = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Your Vault",
                    style = MaterialTheme.typography.headlineLarge,
                    color = VibeColors.TextPrimary
                )
                Text(
                    text = "Every song & video you treasure, kept safe",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VibeColors.TextSecondary
                )
            }
            IconButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "New Mood Vault", tint = VibeColors.Emerald)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VaultTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = VibeColors.SurfaceCard,
                        labelColor = VibeColors.TextSecondary,
                        selectedContainerColor = VibeColors.Emerald,
                        selectedLabelColor = Color.Black
                    )
                )
            }
        }

        when (activeTab) {
            VaultTab.MOOD_VAULTS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = bottomSpacer + 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Pinned Vaulted Vibes Hero Card
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            VibeColors.Emerald.copy(alpha = 0.36f),
                                            VibeColors.AudiusViolet.copy(alpha = 0.32f)
                                        )
                                    )
                                )
                                .border(0.75.dp, VibeColors.Emerald.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                .clickable { activeTab = VaultTab.VAULTED_VIBES }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(VibeColors.Emerald),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Favorite, contentDescription = null, tint = Color.Black)
                            }
                            Column {
                                Text("Vaulted Vibes", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "${likedTracks.size} treasured songs & videos across YouTube & Audius",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VibeColors.TextSecondary
                                )
                            }
                        }
                    }

                    if (playlists.isEmpty()) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = VibeColors.SurfaceCard
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Create your first Mood Vault", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Blend YouTube music videos and Audius tracks inside one curated Vault with seamless playback handoff.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VibeColors.TextSecondary
                                    )
                                    Button(
                                        onClick = { showCreateDialog = true },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VibeColors.Emerald,
                                            contentColor = Color.Black
                                        )
                                    ) {
                                        Text("Create Mood Vault")
                                    }
                                }
                            }
                        }
                    } else {
                        items(playlists, key = { "lib_pl_${it.id}" }) { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(VibeColors.SurfaceCard)
                                    .clickable { onSelectPlaylist(playlist) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(VibeColors.SurfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = VibeColors.Emerald)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(playlist.name, style = MaterialTheme.typography.titleMedium)
                                    val subtitle = buildString {
                                        if (playlist.trackCount > 0) append("${playlist.trackCount} vibes")
                                        if (playlist.description.isNotBlank()) {
                                            if (isNotEmpty()) append(" • ")
                                            append(playlist.description)
                                        }
                                    }
                                    if (subtitle.isNotBlank()) {
                                        Text(
                                            subtitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = VibeColors.TextSecondary
                                        )
                                    }
                                }
                                IconButton(onClick = { onDeletePlaylist(playlist.id) }) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete Mood Vault",
                                        tint = VibeColors.TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }

            VaultTab.VAULTED_VIBES -> {
                if (likedTracks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Tap the heart on any song or music video to vault it here.",
                            color = VibeColors.TextSecondary,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 6.dp,
                            bottom = bottomSpacer + 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(likedTracks, key = { "liked_${it.id}" }) { track ->
                            TrackRowItem(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying,
                                isLiked = true,
                                onClick = { onPlayTrack(track, likedTracks) },
                                onLikeClick = { onToggleLike(track) },
                                onAddToPlaylistClick = { onAddToPlaylist(track) }
                            )
                        }
                    }
                }
            }

            VaultTab.HISTORY -> {
                if (recentTracks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Your recently played YouTube and Audius vibes will appear here.",
                            color = VibeColors.TextSecondary,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 6.dp,
                            bottom = bottomSpacer + 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(recentTracks, key = { "hist_${it.id}" }) { track ->
                            TrackRowItem(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying,
                                isLiked = track.id in likedIds || track.isLiked,
                                onClick = { onPlayTrack(track, recentTracks) },
                                onLikeClick = { onToggleLike(track) },
                                onAddToPlaylistClick = { onAddToPlaylist(track) }
                            )
                        }
                    }
                }
            }
        }
    }
}
