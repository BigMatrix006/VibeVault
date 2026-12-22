package com.vibevault.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import coil.compose.AsyncImage
import com.vibevault.app.core.data.OfflineDownloadProgress
import com.vibevault.app.core.data.OfflineUrlValidator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.model.PlaylistSummary
import com.vibevault.app.core.model.Track
import com.vibevault.app.ui.components.TrackRowItem
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors

private enum class VaultTab(val label: String) {
    MOOD_VAULTS("Mood Vaults"),
    VAULTED_VIBES("Vaulted Vibes"),
    OFFLINE("Offline"),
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
    onAddToPlaylist: (Track) -> Unit,
    offlineTracks: List<Track> = emptyList(),
    downloadProgress: OfflineDownloadProgress = OfflineDownloadProgress(),
    fileSizeProvider: (Track) -> Long = { 0L },
    onImportOfflineFiles: () -> Unit = {},
    onDownloadDirectUrl: (String) -> Unit = {},
    onDismissDownloadError: () -> Unit = {},
    onAddOfflineToQueue: (Track) -> Unit = {},
    onDeleteOfflineTrack: (Track) -> Unit = {},
    openOfflineTabTick: Int = 0,
    proBadgeLabel: String? = null,
    onOpenPro: (() -> Unit)? = null,
    onReplayWelcome: (() -> Unit)? = null,
    offlineActionsLocked: Boolean = false,
    onOfflineLocked: () -> Unit = {}
) {
    var activeTab by remember { mutableStateOf(VaultTab.MOOD_VAULTS) }
    var showDirectUrlSheet by remember { mutableStateOf(false) }
    // Free plan: offline import / direct-URL download open the VibeVault Pro sheet instead.
    val gatedImportOfflineFiles: () -> Unit = { if (offlineActionsLocked) onOfflineLocked() else onImportOfflineFiles() }
    LaunchedEffect(openOfflineTabTick) {
        if (openOfflineTabTick > 0) activeTab = VaultTab.OFFLINE
    }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var vaultFilterQuery by remember { mutableStateOf("") }

    if (showDirectUrlSheet) {
        DirectUrlDownloadSheet(
            downloadProgress = downloadProgress,
            onDownload = { url ->
                onDownloadDirectUrl(url)
            },
            onDismiss = {
                onDismissDownloadError()
                showDirectUrlSheet = false
            }
        )
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = VibeColors.SmokedGlass,
            titleContentColor = VibeColors.PlatinumBright,
            textContentColor = VibeColors.TextSecondary,
            title = { Text("New Mood Vault") },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text("Midnight Drive, Focus Vault...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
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
        val filteredDetailTracks = remember(selectedPlaylistTracks, vaultFilterQuery) {
            val q = vaultFilterQuery.trim()
            if (q.isEmpty()) selectedPlaylistTracks
            else selectedPlaylistTracks.filter {
                it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            VibeColors.Emerald.copy(alpha = 0.16f),
                            VibeColors.OnyxMid,
                            VibeColors.OnyxDeep
                        )
                    )
                )
                .padding(top = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(onClick = {
                        vaultFilterQuery = ""
                        onSelectPlaylist(null)
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Your Vault",
                            tint = VibeColors.PlatinumBright
                        )
                    }
                    Column {
                        Text(
                            text = selectedPlaylist.name,
                            style = MaterialTheme.typography.headlineMedium.copy(brush = VibeBrushes.platinumTextBrush),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${selectedPlaylistTracks.size} vaulted vibes",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VibeColors.TextSecondary
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = {
                        val id = selectedPlaylist.id
                        vaultFilterQuery = ""
                        onSelectPlaylist(null)
                        onDeletePlaylist(id)
                    }) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete Mood Vault",
                            tint = VibeColors.YouTubeCrimson
                        )
                    }
                    if (selectedPlaylistTracks.isNotEmpty()) {
                        Button(
                            onClick = { onPlayTrack(selectedPlaylistTracks.first(), selectedPlaylistTracks) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VibeColors.Emerald,
                                contentColor = Color.Black
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Play", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            if (selectedPlaylistTracks.size >= 4) {
                VaultInlineFilterField(
                    query = vaultFilterQuery,
                    placeholder = "Filter ${selectedPlaylist.name}...",
                    onQueryChange = { vaultFilterQuery = it }
                )
            }

            if (filteredDetailTracks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (selectedPlaylistTracks.isEmpty()) {
                            "This Mood Vault is ready for your vibes. Tap + on any YouTube track to vault it here."
                        } else {
                            "No vibes in ${selectedPlaylist.name} match \"$vaultFilterQuery\"."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = VibeColors.TextSecondary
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
                    items(filteredDetailTracks, key = { "pl_${selectedPlaylist.id}_${it.id}" }) { track ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackRowItem(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying,
                                isLiked = track.id in likedIds || track.isLiked,
                                onClick = { onPlayTrack(track, filteredDetailTracks) },
                                onLikeClick = { onToggleLike(track) },
                                onAddToPlaylistClick = { onAddToPlaylist(track) },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onRemoveTrackFromPlaylist(selectedPlaylist.id, track.id) },
                                modifier = Modifier.minimumInteractiveComponentSize().size(36.dp)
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
            .background(
                Brush.verticalGradient(
                    listOf(
                        VibeColors.Emerald.copy(alpha = 0.14f),
                        VibeColors.OnyxMid,
                        VibeColors.OnyxDeep
                    )
                )
            )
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
                    style = MaterialTheme.typography.headlineLarge.copy(brush = VibeBrushes.platinumTextBrush)
                )
                Text(
                    text = "Every song & video you treasure, kept safe",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VibeColors.TextSecondary
                )
            }
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .border(0.75.dp, VibeColors.Emerald.copy(alpha = 0.5f), CircleShape)
                    .clickable { showCreateDialog = true },
                shape = CircleShape,
                color = VibeColors.SmokedGlass
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "New Mood Vault",
                    tint = VibeColors.EmeraldGlow,
                    modifier = Modifier.padding(10.dp).size(20.dp)
                )
            }
        }

        // Rare Materials action pills: VibeVault Pro / Admin status + Welcome / Admira's Vault replay.
        if (onOpenPro != null || onReplayWelcome != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onOpenPro != null) {
                    VaultHeaderPill(
                        icon = Icons.Rounded.WorkspacePremium,
                        label = proBadgeLabel ?: "VibeVault Pro",
                        contentDescription = "VibeVault Pro and Admin access",
                        highlighted = true,
                        onClick = onOpenPro
                    )
                }
                if (onReplayWelcome != null) {
                    VaultHeaderPill(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "Welcome / Admira's Vault",
                        contentDescription = "Replay the Welcome and Admira's Vault onboarding",
                        highlighted = false,
                        onClick = onReplayWelcome
                    )
                }
            }
        }

        // Rare Materials Vault Stats Strip (one-tap tab navigation)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VaultStatPill(
                count = playlists.size,
                label = "Mood Vaults",
                selected = activeTab == VaultTab.MOOD_VAULTS,
                onClick = { activeTab = VaultTab.MOOD_VAULTS },
                modifier = Modifier.weight(1f)
            )
            VaultStatPill(
                count = likedTracks.size,
                label = "Vaulted",
                selected = activeTab == VaultTab.VAULTED_VIBES,
                onClick = { activeTab = VaultTab.VAULTED_VIBES },
                modifier = Modifier.weight(1f)
            )
            VaultStatPill(
                count = offlineTracks.size,
                label = "Offline",
                selected = activeTab == VaultTab.OFFLINE,
                onClick = { activeTab = VaultTab.OFFLINE },
                modifier = Modifier.weight(1f)
            )
            VaultStatPill(
                count = recentTracks.size,
                label = "History",
                selected = activeTab == VaultTab.HISTORY,
                onClick = { activeTab = VaultTab.HISTORY },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VaultTab.entries.forEach { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    label = { Text(tab.label, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = VibeColors.SmokedGlass,
                        labelColor = VibeColors.PlatinumMid,
                        selectedContainerColor = VibeColors.Emerald,
                        selectedLabelColor = Color.Black
                    )
                )
            }
        }

        AnimatedContent(
            targetState = activeTab,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "vault_tab_transition",
            modifier = Modifier.fillMaxSize()
        ) { tab ->
            when (tab) {
                VaultTab.MOOD_VAULTS -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 10.dp,
                            bottom = bottomSpacer + 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Pinned Vaulted Vibes Hero Card
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                VibeColors.Emerald.copy(alpha = 0.34f),
                                                VibeColors.SmokedGlass,
                                                VibeColors.VaultViolet.copy(alpha = 0.28f)
                                            )
                                        )
                                    )
                                    .border(1.dp, VibeBrushes.motherOfPearlInlay(0.45f), RoundedCornerShape(18.dp))
                                    .clickable { activeTab = VaultTab.VAULTED_VIBES }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(VibeColors.Emerald),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Favorite,
                                        contentDescription = null,
                                        tint = Color.Black,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Vaulted Vibes",
                                        style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush)
                                    )
                                    Text(
                                        text = "${likedTracks.size} treasured YouTube songs & music videos",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VibeColors.TextSecondary
                                    )
                                }
                            }
                        }

                        if (playlists.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = VibeColors.SmokedGlass,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(0.75.dp, VibeColors.PlatinumSlate.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Create your first Mood Vault",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = VibeColors.PlatinumBright
                                        )
                                        Text(
                                            text = "Collect your favorite YouTube songs and music videos inside curated Mood Vaults.",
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
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("New Mood Vault", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        } else {
                            items(playlists, key = { "pl_row_${it.id}" }) { playlist ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(VibeColors.SmokedGlass)
                                        .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.32f), RoundedCornerShape(16.dp))
                                        .clickable { onSelectPlaylist(playlist) }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(VibeColors.SurfaceElevated),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = VibeColors.EmeraldGlow
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = playlist.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = VibeColors.PlatinumBright,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val subtitle = buildString {
                                            if (playlist.trackCount > 0) append("${playlist.trackCount} vibes")
                                            if (playlist.description.isNotBlank()) {
                                                if (isNotEmpty()) append(" • ")
                                                append(playlist.description)
                                            }
                                        }
                                        if (subtitle.isNotBlank()) {
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = VibeColors.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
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
                    val filteredLiked = remember(likedTracks, vaultFilterQuery) {
                        val q = vaultFilterQuery.trim()
                        if (q.isEmpty()) likedTracks
                        else likedTracks.filter {
                            it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true)
                        }
                    }
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (likedTracks.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { onPlayTrack(filteredLiked.firstOrNull() ?: likedTracks.first(), filteredLiked.ifEmpty { likedTracks }) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VibeColors.Emerald,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Play Vault", maxLines = 1, softWrap = false)
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .border(0.75.dp, VibeColors.PlatinumSlate.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                                        .clickable {
                                            val shuffled = likedTracks.shuffled()
                                            shuffled.firstOrNull()?.let { first -> onPlayTrack(first, shuffled) }
                                        },
                                    shape = RoundedCornerShape(20.dp),
                                    color = VibeColors.SmokedGlass
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Default.Shuffle, contentDescription = null, tint = VibeColors.PlatinumBright, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Shuffle", style = MaterialTheme.typography.labelLarge, color = VibeColors.PlatinumBright, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                            if (likedTracks.size >= 4) {
                                VaultInlineFilterField(
                                    query = vaultFilterQuery,
                                    placeholder = "Filter Vaulted Vibes...",
                                    onQueryChange = { vaultFilterQuery = it }
                                )
                            }
                        }

                        if (filteredLiked.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (likedTracks.isEmpty()) {
                                        "Tap the heart on any song or music video to keep it safe in your Vault."
                                    } else {
                                        "No Vaulted Vibes match \"$vaultFilterQuery\"."
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = VibeColors.TextSecondary
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 4.dp,
                                    bottom = bottomSpacer + 16.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredLiked, key = { "liked_${it.id}" }) { track ->
                                    TrackRowItem(
                                        track = track,
                                        isCurrent = track.id == currentTrackId,
                                        isPlaying = isPlaying,
                                        isLiked = true,
                                        onClick = { onPlayTrack(track, filteredLiked) },
                                        onLikeClick = { onToggleLike(track) },
                                        onAddToPlaylistClick = { onAddToPlaylist(track) }
                                    )
                                }
                            }
                        }
                    }
                }

                VaultTab.OFFLINE -> {
                    OfflineDownloadsTab(
                        offlineTracks = offlineTracks,
                        downloadProgress = downloadProgress,
                        currentTrackId = currentTrackId,
                        isPlaying = isPlaying,
                        bottomSpacer = bottomSpacer,
                        fileSizeProvider = fileSizeProvider,
                        onImportFiles = gatedImportOfflineFiles,
                        onOpenDownloadSheet = { if (offlineActionsLocked) onOfflineLocked() else showDirectUrlSheet = true },
                        onDismissError = onDismissDownloadError,
                        onPlayTrack = { track -> onPlayTrack(track, offlineTracks) },
                        onAddToQueue = onAddOfflineToQueue,
                        onDeleteTrack = onDeleteOfflineTrack
                    )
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
                                text = "Your recently played YouTube vibes will appear here.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = VibeColors.TextSecondary
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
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
}

@Composable
private fun VaultStatPill(
    count: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = 0.75.dp,
                color = if (selected) VibeColors.Emerald.copy(alpha = 0.55f) else VibeColors.PlatinumSlate.copy(alpha = 0.25f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = VibeColors.SmokedGlass
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge.copy(
                    brush = if (selected) VibeBrushes.emeraldPlatinumTextBrush else VibeBrushes.platinumTextBrush
                )
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = VibeColors.TextSecondary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun VaultInlineFilterField(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, color = VibeColors.TextMuted) },
        leadingIcon = {
            Icon(Icons.Default.Search, contentDescription = null, tint = VibeColors.TextSecondary, modifier = Modifier.size(18.dp))
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Default.Close, contentDescription = "Clear filter", tint = VibeColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = VibeColors.SmokedGlass,
            unfocusedContainerColor = VibeColors.SmokedGlass,
            focusedBorderColor = VibeColors.EmeraldGlow,
            unfocusedBorderColor = VibeColors.PlatinumSlate.copy(alpha = 0.3f),
            focusedTextColor = VibeColors.PlatinumBright,
            unfocusedTextColor = VibeColors.PlatinumBright
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    )
}


@Composable
private fun OfflineDownloadsTab(
    offlineTracks: List<Track>,
    downloadProgress: OfflineDownloadProgress,
    currentTrackId: String?,
    isPlaying: Boolean,
    bottomSpacer: Dp,
    fileSizeProvider: (Track) -> Long,
    onImportFiles: () -> Unit,
    onOpenDownloadSheet: () -> Unit,
    onDismissError: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onDeleteTrack: (Track) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Rare Materials action bar: Import MP3/MP4 + Download Direct URL
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onImportFiles,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VibeColors.Emerald,
                    contentColor = Color.Black
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FileOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Import MP3/MP4",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onOpenDownloadSheet,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = VibeColors.PlatinumBright,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Download URL",
                    color = VibeColors.PlatinumBright,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (downloadProgress.isDownloading) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VibeColors.SmokedGlass,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.45f), RoundedCornerShape(14.dp))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Downloading " + downloadProgress.fileName,
                            style = MaterialTheme.typography.labelLarge,
                            color = VibeColors.PlatinumBright,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = OfflineUrlValidator.formatFileSize(downloadProgress.bytesDownloaded),
                            style = MaterialTheme.typography.labelMedium,
                            color = VibeColors.EmeraldGlow,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (downloadProgress.progress >= 0f) {
                        LinearProgressIndicator(
                            progress = { downloadProgress.progress.coerceIn(0f, 1f) },
                            color = VibeColors.EmeraldGlow,
                            trackColor = VibeColors.OnyxMid,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(
                            color = VibeColors.EmeraldGlow,
                            trackColor = VibeColors.OnyxMid,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        downloadProgress.errorMessage?.let { err ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VibeColors.SmokedGlass,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .border(0.75.dp, VibeColors.YouTubeCrimson.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = VibeColors.PlatinumBright,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissError) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss error",
                            tint = VibeColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (offlineTracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.OfflinePin,
                        contentDescription = null,
                        tint = VibeColors.EmeraldGlow,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "Your Offline Library",
                        style = MaterialTheme.typography.titleMedium.copy(brush = VibeBrushes.platinumTextBrush)
                    )
                    Text(
                        text = "Import MP3 or MP4 files from your device, or download direct HTTPS media links. Offline files mix seamlessly into your YouTube queue and play with zero internet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VibeColors.TextSecondary
                    )
                }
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
                items(offlineTracks, key = { "offline_${it.id}" }) { track ->
                    OfflineTrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying && track.id == currentTrackId,
                        fileSizeBytes = fileSizeProvider(track),
                        onClick = { onPlayTrack(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onDelete = { onDeleteTrack(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OfflineTrackRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    fileSizeBytes: Long,
    onClick: () -> Unit,
    onAddToQueue: () -> Unit,
    onDelete: () -> Unit
) {
    val borderBrush = if (isCurrent) {
        VibeBrushes.motherOfPearlInlay(0.75f)
    } else {
        VibeBrushes.brushedPlatinumBorder(0.35f)
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = VibeColors.SmokedGlass,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(0.8.dp, borderBrush, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(VibeColors.OnyxMid),
                contentAlignment = Alignment.Center
            ) {
                if (!track.artworkUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = track.artworkUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (track.isOfflineVideo) Icons.Default.Movie else Icons.Default.AudioFile,
                        contentDescription = null,
                        tint = VibeColors.EmeraldGlow,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (isCurrent) VibeColors.EmeraldGlow else VibeColors.PlatinumBright,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (track.isOfflineVideo) {
                            VibeColors.Emerald.copy(alpha = 0.22f)
                        } else {
                            VibeColors.OnyxDeep
                        },
                        modifier = Modifier.border(
                            0.6.dp,
                            if (track.isOfflineVideo) VibeColors.EmeraldGlow.copy(alpha = 0.7f)
                            else VibeColors.PlatinumSlate.copy(alpha = 0.45f),
                            RoundedCornerShape(6.dp)
                        )
                    ) {
                        Text(
                            text = track.offlineFormatLabel ?: "OFFLINE",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (track.isOfflineVideo) VibeColors.EmeraldGlow else VibeColors.PlatinumBright,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    val sizeText = if (fileSizeBytes > 0L) OfflineUrlValidator.formatFileSize(fileSizeBytes) else ""
                    val subtitle = buildString {
                        append(track.artist)
                        if (sizeText.isNotEmpty()) {
                            append(" • ")
                            append(sizeText)
                        }
                        if (isPlaying) append(" • Playing")
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = VibeColors.TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(onClick = onAddToQueue, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = "Add to Queue",
                    tint = VibeColors.PlatinumBright,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete Offline File",
                    tint = VibeColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DirectUrlDownloadSheet(
    downloadProgress: OfflineDownloadProgress,
    onDownload: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var urlInput by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, tint = VibeColors.EmeraldGlow)
                Text(
                    text = "Download Direct MP3 / MP4",
                    style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.platinumTextBrush),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Paste a direct HTTPS .mp3 or .mp4 file link. YouTube videos play online only — use Open in YouTube for official YouTube Premium offline.",
                style = MaterialTheme.typography.bodySmall,
                color = VibeColors.TextSecondary
            )
            OutlinedTextField(
                value = urlInput,
                onValueChange = {
                    urlInput = it
                    localError = null
                },
                placeholder = { Text("https://example.com/track.mp3", color = VibeColors.TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = VibeColors.SmokedGlass,
                    unfocusedContainerColor = VibeColors.SmokedGlass,
                    focusedBorderColor = VibeColors.EmeraldGlow,
                    unfocusedBorderColor = VibeColors.PlatinumSlate.copy(alpha = 0.35f),
                    focusedTextColor = VibeColors.PlatinumBright,
                    unfocusedTextColor = VibeColors.PlatinumBright
                ),
                modifier = Modifier.fillMaxWidth()
            )
            val errToShow = localError ?: downloadProgress.errorMessage
            if (!errToShow.isNullOrBlank()) {
                Text(
                    text = errToShow,
                    style = MaterialTheme.typography.bodySmall,
                    color = VibeColors.YouTubeCrimson
                )
            }
            Button(
                onClick = {
                    val result = OfflineUrlValidator.validateDirectMediaUrl(urlInput)
                    if (result is OfflineUrlValidator.ValidationResult.Invalid) {
                        localError = result.reason
                    } else {
                        localError = null
                        onDownload(urlInput.trim())
                        onDismiss()
                    }
                },
                enabled = !downloadProgress.isDownloading && urlInput.isNotBlank(),
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VibeColors.Emerald,
                    contentColor = Color.Black
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = if (downloadProgress.isDownloading) "Downloading..." else "Download to Offline Library",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Compact Rare Materials header pill: Black Onyx + Smoked Glass with Brushed Platinum / Mother-of-Pearl hairline. */
@Composable
private fun VaultHeaderPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = VibeColors.OnyxDeep,
        modifier = Modifier
            .height(34.dp)
            .border(
                width = 0.8.dp,
                brush = if (highlighted) VibeBrushes.motherOfPearlInlay(0.62f) else VibeBrushes.brushedPlatinumBorder(0.46f),
                shape = shape
            )
    ) {
        Row(
            modifier = Modifier
                .height(34.dp)
                .background(VibeColors.SmokedGlass.copy(alpha = 0.78f))
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (highlighted) VibeColors.PearlWarm else VibeColors.PlatinumBright,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    brush = if (highlighted) VibeBrushes.motherOfPearlTextBrush else VibeBrushes.platinumTextBrush
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
