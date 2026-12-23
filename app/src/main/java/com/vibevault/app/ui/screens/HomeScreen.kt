package com.vibevault.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.model.DiscoveryUiState
import com.vibevault.app.core.model.SmartMix
import com.vibevault.app.core.model.Track
import com.vibevault.app.ui.components.TrackArtwork
import com.vibevault.app.ui.components.TrackRowItem
import com.vibevault.app.ui.components.TrackSquareCard
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors
import java.util.Calendar

@Composable
fun HomeScreen(
    discoveryState: DiscoveryUiState,
    trendingTracks: List<Track>,
    hasYouTubeApiKey: Boolean,
    mostPlayed: List<Track>,
    likedIds: Set<String>,
    currentTrackId: String?,
    isPlaying: Boolean,
    bottomSpacer: Dp,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenSearch: () -> Unit,
    onRefresh: () -> Unit,
    localTopHits: List<Track> = emptyList(),
    localTopHitsTitle: String = "Top Hits Near You",
    localRegionLabel: String? = null
) {
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val quickPicks = discoveryState.quickPicks.take(6)

    LazyColumn(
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
            ),
        contentPadding = PaddingValues(top = 16.dp, bottom = bottomSpacer + 16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.headlineLarge.copy(brush = VibeBrushes.platinumTextBrush)
                    )
                    Text(
                        text = "VibeVault • Your Personal Vibe Sanctuary",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VibeColors.EmeraldGlow
                    )
                }
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.35f), CircleShape)
                        .clickable(onClick = onRefresh),
                    shape = CircleShape,
                    color = VibeColors.SmokedGlass
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh discovery",
                        tint = VibeColors.PlatinumMid,
                        modifier = Modifier.padding(10.dp).size(18.dp)
                    )
                }
            }
        }

        // Top Hits in [Country/City] - instant zero-setup local recommendations on app open
        if (localTopHits.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = localTopHitsTitle,
                            style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.platinumTextBrush),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!localRegionLabel.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = VibeColors.Emerald.copy(alpha = 0.16f),
                                modifier = Modifier.border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.32f), RoundedCornerShape(10.dp))
                            ) {
                                Text(
                                    text = localRegionLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VibeColors.EmeraldGlow,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(localTopHits.take(12), key = { "local_" + it.id }) { track ->
                            TrackSquareCard(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying,
                                onClick = { onPlayTrack(track, localTopHits) }
                            )
                        }
                    }
                }
            }
        }

        // Quick-Picks 2-Column Spotify Grid
        if (quickPicks.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickPicks.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { track ->
                                QuickPickTile(
                                    track = track,
                                    isCurrent = track.id == currentTrackId,
                                    onClick = { onPlayTrack(track, quickPicks) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Loading / Error Banner
        if (discoveryState.isLoading && trendingTracks.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = VibeColors.Emerald)
                        Text(
                            text = "Opening your Vault & tuning live streams...",
                            color = VibeColors.TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        } else if (!hasYouTubeApiKey && trendingTracks.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.32f), RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    color = VibeColors.SmokedGlass
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Connect YouTube to unlock live discovery",
                            style = MaterialTheme.typography.titleMedium,
                            color = VibeColors.TextPrimary
                        )
                        Text(
                            text = "Enter your YouTube Data API v3 key in Search—or paste any YouTube link right now to start playing inside Your Vault.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VibeColors.TextSecondary
                        )
                        Button(
                            onClick = onOpenSearch,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VibeColors.Emerald,
                                contentColor = Color.Black
                            )
                        ) {
                            Text("Open Search & Setup")
                        }
                    }
                }
            }
        } else if (discoveryState.error != null && trendingTracks.isEmpty()) {
            val discoveryError = discoveryState.error ?: "Couldn't load live discovery feed"
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.32f), RoundedCornerShape(14.dp)),
                    shape = RoundedCornerShape(14.dp),
                    color = VibeColors.SmokedGlass
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Couldn't load live discovery feed",
                            style = MaterialTheme.typography.titleMedium,
                            color = VibeColors.TextPrimary
                        )
                        Text(
                            text = discoveryError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = VibeColors.TextSecondary
                        )
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VibeColors.Emerald,
                                contentColor = Color.Black
                            )
                        ) {
                            Text("Retry")
                        }
                    }
                }
            }
        }

        // Curated Vault Mixes (from Kalista's SmartMixGenerator)
        if (discoveryState.smartMixes.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Curated for Your Vault",
                        style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.platinumTextBrush),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(discoveryState.smartMixes, key = { it.id }) { mix ->
                            SmartMixCard(
                                mix = mix,
                                onClick = {
                                    mix.tracks.firstOrNull()?.let { first ->
                                        onPlayTrack(first, mix.tracks)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // Jump Back In (Recently Played)
        if (discoveryState.recentlyPlayed.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Jump Back In",
                        style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.platinumTextBrush),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(discoveryState.recentlyPlayed, key = { "recent_${it.id}" }) { track ->
                            TrackSquareCard(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying,
                                onClick = { onPlayTrack(track, discoveryState.recentlyPlayed) }
                            )
                        }
                    }
                }
            }
        }

        // Trending on YouTube
        if (trendingTracks.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Trending on YouTube",
                        style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.platinumTextBrush),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(trendingTracks.take(12), key = { "trend_${it.id}" }) { track ->
                            TrackSquareCard(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying,
                                onClick = { onPlayTrack(track, trendingTracks) }
                            )
                        }
                    }
                }
            }
        }

        // Fresh Picks / On Repeat
        val featuredList = if (mostPlayed.isNotEmpty()) mostPlayed else trendingTracks.drop(6)
        if (featuredList.isNotEmpty()) {
            item {
                Text(
                    text = if (mostPlayed.isNotEmpty()) "Vaulted Heavy Rotation" else "Fresh Vibes to Vault",
                    style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.platinumTextBrush),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            items(featuredList.take(10), key = { "feat_${it.id}" }) { track ->
                TrackRowItem(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    isPlaying = isPlaying,
                    isLiked = track.id in likedIds || track.isLiked,
                    onClick = { onPlayTrack(track, featuredList) },
                    onLikeClick = { onToggleLike(track) },
                    onAddToPlaylistClick = { onAddToPlaylist(track) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun SmartMixCard(
    mix: SmartMix,
    onClick: () -> Unit
) {
    val accent = when {
        mix.id.contains("video") -> VibeColors.YouTubeCrimson
        mix.id.contains("fresh") || mix.id.contains("discovery") -> VibeColors.VaultViolet
        else -> VibeColors.Emerald
    }
    Column(
        modifier = Modifier
            .width(190.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = 0.30f),
                        VibeColors.SmokedGlass
                    )
                )
            )
            .border(0.75.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${mix.tracks.size} VIBES",
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play mix",
                    tint = Color.Black,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = mix.title,
                style = MaterialTheme.typography.titleMedium,
                color = VibeColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = mix.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = VibeColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickPickTile(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = if (isCurrent) VibeColors.Emerald.copy(alpha = 0.22f) else VibeColors.SmokedGlass,
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TrackArtwork(
                url = track.artworkUrl,
                source = track.source,
                size = 56.dp,
                cornerRadius = 0.dp
            )
            Text(
                text = track.title,
                color = if (isCurrent) VibeColors.EmeraldGlow else VibeColors.TextPrimary,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            )
        }
    }
}
