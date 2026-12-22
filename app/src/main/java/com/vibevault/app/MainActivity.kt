package com.vibevault.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import kotlinx.coroutines.launch

private val VibeVaultDarkScheme = darkColorScheme(
    primary = Color(0xFF1DB954),
    background = Color(0xFF0B0B0F),
    surface = Color(0xFF14141B),
    onBackground = Color(0xFFF5F5F7),
    onSurface = Color(0xFFF5F5F7)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as VibeVaultApplication).container
        setContent {
            MaterialTheme(colorScheme = VibeVaultDarkScheme) {
                VibeVaultStarterShell(container = container)
            }
        }
    }
}

/**
 * Minimal Sprint 1 starter shell proving end-to-end YouTube IFrame + Audius Media3 playback.
 * @Vayne owns replacing this shell with the full Spotify-style obsidian dark UI & motion system.
 */
@Composable
private fun VibeVaultStarterShell(container: AppContainer) {
    val playbackState by container.playbackController.playbackState.collectAsStateWithLifecycle()
    val likedTracks by container.repository.observeLikedTracks().collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var trending by remember { mutableStateOf<List<Track>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<Track>>(emptyList()) }

    LaunchedEffect(Unit) {
        container.repository.getTrendingAudius().onSuccess { trending = it }
    }

    Scaffold(
        containerColor = Color(0xFF0B0B0F),
        bottomBar = {
            Column {
                // Compliant visible YouTube IFrame surface (min 200x200dp) when playing a YouTube track
                if (playbackState.currentTrack?.source == TrackSource.YOUTUBE) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                YouTubePlayerView(ctx).apply {
                                    lifecycleOwner.lifecycle.addObserver(this)
                                    addYouTubePlayerListener(container.playbackController.youtubeBridge.listener)
                                }
                            }
                        )
                    }
                }

                // Mini-Player bar
                playbackState.currentTrack?.let { current ->
                    Surface(
                        color = Color(0xFF1A1A24),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = current.title,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${current.artist} • ${current.source.name}",
                                    color = Color(0xFFA0A0B0),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { container.playbackController.togglePlayPause() }) {
                                Icon(
                                    imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play or Pause",
                                    tint = Color.White
                                )
                            }
                            IconButton(onClick = { container.playbackController.skipNext() }) {
                                Icon(
                                    imageVector = Icons.Default.SkipNext,
                                    contentDescription = "Next",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }

                NavigationBar(containerColor = Color(0xFF101017)) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                        label = { Text("Home") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                        label = { Text("Search") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.LibraryMusic, contentDescription = "Library") },
                        label = { Text("Library") }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = when (selectedTab) {
                    0 -> "VibeVault • Trending"
                    1 -> "Search Online"
                    else -> "Your Library"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(Modifier.height(12.dp))

            when (selectedTab) {
                0 -> TrackList(
                    tracks = trending,
                    emptyText = "Loading trending Audius tracks...",
                    onSelect = { track -> container.playbackController.playTrack(track, trending) }
                )
                1 -> {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { q ->
                            searchQuery = q
                            scope.launch {
                                searchResults = container.repository.searchOnline(q)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Search YouTube & Audius...") }
                    )
                    Spacer(Modifier.height(12.dp))
                    TrackList(
                        tracks = searchResults,
                        emptyText = "Type to search YouTube Music & Audius",
                        onSelect = { track -> container.playbackController.playTrack(track, searchResults) }
                    )
                }
                else -> TrackList(
                    tracks = likedTracks,
                    emptyText = "No liked tracks yet.",
                    onSelect = { track -> container.playbackController.playTrack(track, likedTracks) }
                )
            }
        }
    }
}

@Composable
private fun TrackList(
    tracks: List<Track>,
    emptyText: String,
    onSelect: (Track) -> Unit
) {
    if (tracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text = emptyText, color = Color(0xFF8C8C9E))
        }
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(tracks, key = { it.id }) { track ->
            Surface(
                color = Color(0xFF16161F),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(track) }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF252536)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (track.source == TrackSource.YOUTUBE) "YT" else "AU",
                            color = Color(0xFF1DB954),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .weight(1f)
                    ) {
                        Text(
                            text = track.title,
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            color = Color(0xFFA0A0B0),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
