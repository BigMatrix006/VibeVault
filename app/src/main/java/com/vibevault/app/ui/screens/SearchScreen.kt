package com.vibevault.app.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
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
import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.SearchUiState
import com.vibevault.app.core.model.Track
import com.vibevault.app.ui.components.TrackRowItem
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors

private data class VibeDiscoveryCard(
    val title: String,
    val subtitle: String,
    val query: String,
    val accent: Color
)

private val curatedVibeCards = listOf(
    VibeDiscoveryCard("Late Night Drive", "Moody synth & R&B", "late night drive music video", VibeColors.Emerald),
    VibeDiscoveryCard("Lofi Sanctuary", "Warm study & focus beats", "lofi hip hop beats", VibeColors.VaultViolet),
    VibeDiscoveryCard("Official Videos", "4K premieres & hits", "official music video 2026", VibeColors.YouTubeCrimson),
    VibeDiscoveryCard("Hip Hop & Trap", "Heavy bass & flows", "hip hop official music video", VibeColors.PlatinumMid),
    VibeDiscoveryCard("Synthwave Neon", "Retrowave & dark electro", "synthwave darkwave mix", VibeColors.PearlMist),
    VibeDiscoveryCard("Chill House", "Deep melodic grooves", "chill deep house mix", VibeColors.EmeraldGlow)
)

@Composable
fun SearchScreen(
    searchState: SearchUiState,
    likedIds: Set<String>,
    currentTrackId: String?,
    isPlaying: Boolean,
    hasYouTubeApiKey: Boolean,
    currentYouTubeApiKey: String,
    bottomSpacer: Dp,
    onSaveYouTubeApiKey: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (SearchFilter) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit
) {
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var apiKeyDraft by remember(currentYouTubeApiKey) { mutableStateOf(currentYouTubeApiKey) }

    if (showApiKeyDialog) {
        AlertDialog(
            onDismissRequest = { showApiKeyDialog = false },
            containerColor = VibeColors.SmokedGlass,
            titleContentColor = VibeColors.PlatinumBright,
            textContentColor = VibeColors.TextSecondary,
            title = { Text("Configure YouTube API Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paste your YouTube Data API v3 key to unlock live YouTube song & music video search instantly.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        placeholder = { Text("AIzaSy...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveYouTubeApiKey(apiKeyDraft.trim())
                        showApiKeyDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VibeColors.Emerald,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (currentYouTubeApiKey.isNotBlank()) {
                        TextButton(onClick = {
                            apiKeyDraft = ""
                            onSaveYouTubeApiKey("")
                            showApiKeyDialog = false
                        }) {
                            Text("Clear", color = VibeColors.YouTubeCrimson)
                        }
                    }
                    TextButton(onClick = { showApiKeyDialog = false }) {
                        Text("Cancel", color = VibeColors.TextSecondary)
                    }
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        VibeColors.Emerald.copy(alpha = 0.13f),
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
                    text = "Search",
                    style = MaterialTheme.typography.headlineLarge.copy(brush = VibeBrushes.platinumTextBrush)
                )
                Text(
                    text = "Explore YouTube songs, videos, or paste any link",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VibeColors.TextSecondary
                )
            }
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .border(
                        0.75.dp,
                        if (hasYouTubeApiKey) VibeColors.Emerald.copy(alpha = 0.5f) else VibeColors.YouTubeCrimson.copy(alpha = 0.6f),
                        CircleShape
                    )
                    .clickable { showApiKeyDialog = true },
                shape = CircleShape,
                color = VibeColors.SmokedGlass
            ) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = "Configure YouTube API Key",
                    tint = if (hasYouTubeApiKey) VibeColors.EmeraldGlow else VibeColors.YouTubeCrimson,
                    modifier = Modifier.padding(10.dp).size(18.dp)
                )
            }
        }

        OutlinedTextField(
            value = searchState.query,
            onValueChange = onQueryChange,
            placeholder = { Text("Songs, artists, or youtube.com link...", color = VibeColors.TextMuted) },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, tint = VibeColors.PlatinumMid)
            },
            trailingIcon = {
                if (searchState.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = VibeColors.TextSecondary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = VibeColors.SmokedGlass,
                unfocusedContainerColor = VibeColors.SmokedGlass,
                focusedBorderColor = VibeColors.EmeraldGlow,
                unfocusedBorderColor = VibeColors.PlatinumSlate.copy(alpha = 0.35f),
                focusedTextColor = VibeColors.PlatinumBright,
                unfocusedTextColor = VibeColors.PlatinumBright
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )

        // Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SearchFilter.entries) { filter ->
                val label = when (filter) {
                    SearchFilter.ALL -> "All"
                    SearchFilter.SONGS -> "Songs"
                    SearchFilter.VIDEOS -> "Music Videos"
                    SearchFilter.ARTISTS -> "Artists"
                }
                FilterChip(
                    selected = searchState.activeFilter == filter,
                    onClick = { onFilterChange(filter) },
                    label = { Text(label, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = VibeColors.SmokedGlass,
                        labelColor = VibeColors.PlatinumMid,
                        selectedContainerColor = VibeColors.Emerald,
                        selectedLabelColor = Color.Black
                    )
                )
            }
        }

        // Live Typeahead Suggestions (from SearchRankingEngine)
        if (searchState.suggestions.isNotEmpty() && searchState.query.isNotBlank()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(searchState.suggestions, key = { "sug_$it" }) { suggestion ->
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.36f), RoundedCornerShape(16.dp))
                            .clickable { onQueryChange(suggestion) },
                        shape = RoundedCornerShape(16.dp),
                        color = VibeColors.SmokedGlass
                    ) {
                        Text(
                            text = suggestion,
                            style = MaterialTheme.typography.labelSmall,
                            color = VibeColors.PearlWarm,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Show setup banner prominently only when YouTube API key isn't connected yet
        if (!hasYouTubeApiKey) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(0.75.dp, VibeColors.YouTubeCrimson.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .clickable { showApiKeyDialog = true },
                shape = RoundedCornerShape(14.dp),
                color = VibeColors.SmokedGlass
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = "Configure YouTube API Key",
                        tint = VibeColors.YouTubeCrimson,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Tap to enter YouTube API Key for live search, or paste any YouTube link",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VibeColors.PlatinumMid
                    )
                }
            }
        }

        // Surface real search errors with Retry & API Key recovery actions
        searchState.error?.let { err ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .border(0.75.dp, VibeColors.YouTubeCrimson.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                color = VibeColors.SmokedGlass
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = err,
                        color = VibeColors.YouTubeCrimson,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { onQueryChange(searchState.query) }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = VibeColors.EmeraldGlow)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Retry", color = VibeColors.EmeraldGlow, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        if (searchState.isLoading) {
            SearchSkeletonList()
        } else if (searchState.query.isBlank()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = bottomSpacer + 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "Explore Vibes",
                        style = MaterialTheme.typography.titleMedium.copy(brush = VibeBrushes.platinumTextBrush)
                    )
                }
                items(curatedVibeCards.chunked(2)) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { card ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(82.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                card.accent.copy(alpha = 0.24f),
                                                VibeColors.SmokedGlass
                                            )
                                        )
                                    )
                                    .border(0.85.dp, VibeBrushes.motherOfPearlInlay(0.34f), RoundedCornerShape(16.dp))
                                    .clickable { onQueryChange(card.query) }
                                    .padding(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = card.title,
                                        style = MaterialTheme.typography.titleMedium.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = card.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VibeColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (searchState.results.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 48.dp, start = 24.dp, end = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = VibeColors.SmokedGlass,
                    modifier = Modifier.border(0.75.dp, VibeColors.PlatinumSlate.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "No results for \"${searchState.query}\"",
                            style = MaterialTheme.typography.titleMedium,
                            color = VibeColors.PlatinumBright
                        )
                        Text(
                            text = "Try another keyword, switch filter chips, or paste a direct YouTube link.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VibeColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            // Live result count + Play All bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${searchState.results.size} YouTube vibes",
                    style = MaterialTheme.typography.labelLarge,
                    color = VibeColors.PlatinumMid
                )
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable {
                            searchState.results.firstOrNull()?.let { first ->
                                onPlayTrack(first, searchState.results)
                            }
                        },
                    shape = RoundedCornerShape(20.dp),
                    color = VibeColors.Emerald
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play all results",
                            tint = Color.Black,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Play All",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.Black,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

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
                items(searchState.results, key = { "search_${it.id}" }) { track ->
                    TrackRowItem(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isPlaying = isPlaying,
                        isLiked = track.id in likedIds || track.isLiked,
                        onClick = { onPlayTrack(track, searchState.results) },
                        onLikeClick = { onToggleLike(track) },
                        onAddToPlaylistClick = { onAddToPlaylist(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchSkeletonList() {
    val transition = rememberInfiniteTransition(label = "search_shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "shimmer_alpha"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(5) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(VibeColors.SmokedGlass.copy(alpha = alpha))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(VibeColors.SurfaceElevated)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(VibeColors.SurfaceElevated)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(VibeColors.SurfaceElevated.copy(alpha = 0.7f))
                    )
                }
            }
        }
    }
}
