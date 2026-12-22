package com.vibevault.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.model.SearchFilter
import com.vibevault.app.core.model.SearchUiState
import com.vibevault.app.core.model.Track
import com.vibevault.app.ui.components.TrackRowItem
import com.vibevault.app.ui.theme.VibeColors

private val quickSearchTags = listOf(
    "lofi beats",
    "synthwave",
    "electronic",
    "hip hop",
    "chill house",
    "official music video"
)

@OptIn(ExperimentalLayoutApi::class)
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
            containerColor = VibeColors.SurfaceElevated,
            titleContentColor = VibeColors.TextPrimary,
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
            .background(VibeColors.ObsidianBg)
            .padding(top = 16.dp)
    ) {
        Text(
            text = "Search",
            style = MaterialTheme.typography.headlineLarge,
            color = VibeColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        OutlinedTextField(
            value = searchState.query,
            onValueChange = onQueryChange,
            placeholder = { Text("Songs, music videos, or artists...", color = VibeColors.TextMuted) },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, tint = VibeColors.TextSecondary)
            },
            trailingIcon = {
                if (searchState.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = VibeColors.TextSecondary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = VibeColors.SurfaceCard,
                unfocusedContainerColor = VibeColors.SurfaceCard,
                focusedBorderColor = VibeColors.Emerald,
                unfocusedBorderColor = VibeColors.BorderSubtle,
                focusedTextColor = VibeColors.TextPrimary,
                unfocusedTextColor = VibeColors.TextPrimary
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
                    SearchFilter.YOUTUBE -> "YouTube"
                    SearchFilter.AUDIUS -> "Audius"
                    SearchFilter.VIDEOS -> "Videos"
                    SearchFilter.ARTISTS -> "Artists"
                }
                FilterChip(
                    selected = searchState.activeFilter == filter,
                    onClick = { onFilterChange(filter) },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = VibeColors.SurfaceCard,
                        labelColor = VibeColors.TextSecondary,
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
                            .clickable { onQueryChange(suggestion) },
                        shape = RoundedCornerShape(16.dp),
                        color = VibeColors.SurfaceElevated
                    ) {
                        Text(
                            text = suggestion,
                            style = MaterialTheme.typography.labelSmall,
                            color = VibeColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Clickable YouTube API Key banner (live on-device configuration)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { showApiKeyDialog = true },
            shape = RoundedCornerShape(12.dp),
            color = VibeColors.SurfaceElevated
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = "Configure YouTube API Key",
                    tint = if (hasYouTubeApiKey) VibeColors.Emerald else VibeColors.YouTubeCrimson,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (hasYouTubeApiKey) {
                        "YouTube Data API v3 connected • Tap to update key"
                    } else {
                        "Audius live now • Tap here to enter YouTube API Key or paste a YouTube link"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = VibeColors.TextSecondary
                )
            }
        }

        // Surface real search errors instead of swallowing them
        searchState.error?.let { err ->
            Text(
                text = err,
                color = VibeColors.YouTubeCrimson,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (searchState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 40.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = VibeColors.Emerald)
            }
        } else if (searchState.query.isBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Quick Vibes",
                    style = MaterialTheme.typography.titleMedium,
                    color = VibeColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickSearchTags.forEach { tag ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onQueryChange(tag) },
                            shape = RoundedCornerShape(20.dp),
                            color = VibeColors.SurfaceCard
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelLarge,
                                color = VibeColors.TextPrimary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                            )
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
                Text(
                    text = "No results found for \"${searchState.query}\". Try another keyword or switch filters.",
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
                    top = 10.dp,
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
