package com.vibevault.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.agent.AgentBlackboardState
import com.vibevault.app.core.agent.AgentNotification
import com.vibevault.app.core.agent.AgentTaskState
import com.vibevault.app.core.agent.BlackboardArtifact
import com.vibevault.app.core.agent.LearnedHeuristic
import com.vibevault.app.core.model.Track
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors
import kotlinx.coroutines.delay

enum class AgentPanelTab { CHAT, BOARD }

@Composable
fun AgentChatBoardToggle(
    selected: AgentPanelTab,
    onSelect: (AgentPanelTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(VibeColors.SmokedGlass)
            .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.32f), RoundedCornerShape(14.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        AgentPanelTab.entries.forEach { tab ->
            val active = tab == selected
            val label = if (tab == AgentPanelTab.CHAT) "Chat" else "Board"
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (active) VibeColors.Emerald.copy(alpha = 0.22f) else Color.Transparent,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(tab) }
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) VibeColors.EmeraldGlow else VibeColors.PlatinumMid,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
fun AgentStatusPill(
    notifications: List<AgentNotification>,
    modifier: Modifier = Modifier
) {
    val latest = notifications.lastOrNull()
    var dismissedId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(latest?.id) {
        val id = latest?.id ?: return@LaunchedEffect
        delay(AgentBlackboardUi.STATUS_PILL_MS)
        dismissedId = id
    }

    val showing = latest != null && latest.id != dismissedId
    AnimatedVisibility(visible = showing, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        if (latest != null) {
            val error = latest.isError
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (error) VibeColors.YouTubeCrimson.copy(alpha = 0.16f) else VibeColors.Emerald.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        0.75.dp,
                        if (error) VibeColors.YouTubeCrimson.copy(alpha = 0.45f) else VibeColors.Emerald.copy(alpha = 0.4f),
                        RoundedCornerShape(14.dp)
                    )
                    .clickable { dismissedId = latest.id }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = AgentBlackboardUi.statusPillText(latest),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (error) VibeColors.YouTubeCrimson else VibeColors.EmeraldGlow,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss agent status",
                        tint = VibeColors.PlatinumMid,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun AgentMemoryStrip(
    heuristics: List<LearnedHeuristic>,
    onRemoveHeuristic: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(heuristics.isNotEmpty()) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VibeColors.SmokedGlass,
        modifier = modifier
            .fillMaxWidth()
            .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.28f), RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (heuristics.isEmpty()) "Memory" else "Memory · " + heuristics.size,
                    style = MaterialTheme.typography.labelLarge,
                    color = VibeColors.PlatinumBright,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse memory" else "Expand memory",
                    tint = VibeColors.PlatinumMid,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                if (heuristics.isEmpty()) {
                    Text(
                        text = "No learned heuristics yet. Tell me what you like and I'll remember it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VibeColors.TextSecondary,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        heuristics.forEach { heuristic ->
                            HeuristicChip(
                                heuristic = heuristic,
                                onRemove = { onRemoveHeuristic(heuristic.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeuristicChip(
    heuristic: LearnedHeuristic,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(VibeColors.Emerald.copy(alpha = 0.14f))
            .border(0.5.dp, VibeColors.Emerald.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = AgentBlackboardUi.heuristicChipLabel(heuristic),
            style = MaterialTheme.typography.labelSmall,
            color = VibeColors.EmeraldGlow,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(22.dp)
                .clip(CircleShape)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Remove heuristic " + heuristic.rule,
                tint = VibeColors.PlatinumMid,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

@Composable
fun AgentBoardTab(
    blackboardState: AgentBlackboardState,
    likedIds: Set<String>,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onQueueTrack: (Track) -> Unit,
    onSaveToVault: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val artifacts = remember(blackboardState.artifacts) {
        AgentBlackboardUi.sortedArtifacts(blackboardState.artifacts)
    }
    val tasks = remember(blackboardState.tasks) {
        AgentBlackboardUi.sortedTasks(blackboardState.tasks)
    }
    if (artifacts.isEmpty() && tasks.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "Board is empty",
                    style = MaterialTheme.typography.titleSmall,
                    color = VibeColors.PlatinumBright
                )
                Text(
                    text = "Ask for a search, mix, or local hits and source results will land here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VibeColors.TextSecondary
                )
            }
        }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp)
    ) {
        if (tasks.isNotEmpty()) {
            item(key = "tasks") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Tasks",
                        style = MaterialTheme.typography.labelLarge,
                        color = VibeColors.PlatinumBright
                    )
                    tasks.forEach { task ->
                        val tint = when (task.state) {
                            AgentTaskState.RUNNING -> VibeColors.EmeraldGlow
                            AgentTaskState.FAILED -> VibeColors.YouTubeCrimson
                            AgentTaskState.COMPLETED -> VibeColors.TextSecondary
                        }
                        Text(
                            text = AgentBlackboardUi.taskStatusLabel(task),
                            style = MaterialTheme.typography.bodySmall,
                            color = tint,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        items(artifacts, key = { it.key }) { artifact ->
            when (artifact) {
                is BlackboardArtifact.TrackList -> BoardTrackListCard(
                    artifact = artifact,
                    likedIds = likedIds,
                    onPlayTrack = onPlayTrack,
                    onQueueTrack = onQueueTrack,
                    onSaveToVault = onSaveToVault
                )
                is BlackboardArtifact.Note -> BoardNoteCard(artifact = artifact)
            }
        }
    }
}

@Composable
private fun BoardTrackListCard(
    artifact: BlackboardArtifact.TrackList,
    likedIds: Set<String>,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onQueueTrack: (Track) -> Unit,
    onSaveToVault: (Track) -> Unit
) {
    val queue = artifact.tracks.map { it.track }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = VibeColors.OnyxMid,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.28f), RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = AgentBlackboardUi.artifactTitle(artifact),
                        style = MaterialTheme.typography.titleSmall,
                        color = VibeColors.PlatinumBright,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = AgentBlackboardUi.trackCountLabel(artifact),
                        style = MaterialTheme.typography.labelSmall,
                        color = VibeColors.TextSecondary,
                        maxLines = 1
                    )
                }
                if (queue.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(VibeColors.Emerald)
                            .clickable { onPlayTrack(queue.first(), queue) }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play all tracks",
                            tint = Color.Black,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Play All",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.Black,
                            maxLines = 1
                        )
                    }
                }
            }
            artifact.tracks.forEach { card ->
                AgentTrackCardRow(
                    card = card,
                    isLiked = card.track.id in likedIds || card.track.isLiked,
                    onPlay = { onPlayTrack(card.track, queue) },
                    onQueue = { onQueueTrack(card.track) },
                    onSave = { onSaveToVault(card.track) }
                )
            }
        }
    }
}

@Composable
private fun BoardNoteCard(artifact: BlackboardArtifact.Note) {
    var expanded by remember(artifact.key, artifact.body) { mutableStateOf(false) }
    val needsToggle = AgentBlackboardUi.noteNeedsTruncation(artifact.body)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = VibeColors.SmokedGlass,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.24f), RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = AgentBlackboardUi.artifactTitle(artifact),
                style = MaterialTheme.typography.titleSmall,
                color = VibeColors.PlatinumBright,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = AgentBlackboardUi.truncateNote(artifact.body, expanded),
                style = MaterialTheme.typography.bodySmall,
                color = VibeColors.TextPrimary
            )
            if (needsToggle) {
                Text(
                    text = if (expanded) "Show less" else "Show more",
                    style = MaterialTheme.typography.labelMedium,
                    color = VibeColors.EmeraldGlow,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { expanded = !expanded }
                        .padding(vertical = 2.dp)
                )
            }
        }
    }
}

/** Combined Chat/Board chrome used by the floating agent window. */
@Composable
fun AgentBlackboardChrome(
    selectedTab: AgentPanelTab,
    onSelectTab: (AgentPanelTab) -> Unit,
    notifications: List<AgentNotification>,
    heuristics: List<LearnedHeuristic>,
    onRemoveHeuristic: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AgentChatBoardToggle(selected = selectedTab, onSelect = onSelectTab)
        AgentStatusPill(notifications = notifications)
        AgentMemoryStrip(heuristics = heuristics, onRemoveHeuristic = onRemoveHeuristic)
    }
}
