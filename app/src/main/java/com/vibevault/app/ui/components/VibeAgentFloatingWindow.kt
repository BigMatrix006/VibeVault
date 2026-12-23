package com.vibevault.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.agent.AccountProfile
import com.vibevault.app.core.agent.AgentBlackboardState
import com.vibevault.app.core.agent.AgentLongTermMemory
import com.vibevault.app.core.agent.AgentNotification
import com.vibevault.app.core.agent.AgentTrackCard
import com.vibevault.app.core.agent.LearnedHeuristic
import com.vibevault.app.core.location.DeviceRegion
import com.vibevault.app.core.model.Track
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors

/** One rendered agent turn: text plus optional playable track cards. */
data class AgentFeedEntry(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val tracks: List<AgentTrackCard> = emptyList()
)

/** Small Rare Materials floating orb (Black Onyx + Brushed Platinum ring + emerald glow). */
@Composable
fun VibeAgentOrb(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeTaskCount: Int = 0
) {
    val badge = AgentBlackboardUi.orbBadgeText(activeTaskCount)
    val pulse = rememberInfiniteTransition(label = "orb_pulse")
    val ringAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "orb_ring_alpha"
    )
    val ringScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "orb_ring_scale"
    )
    Box(
        modifier = modifier.minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center
    ) {
        if (activeTaskCount > 0) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .graphicsLayer {
                        scaleX = ringScale
                        scaleY = ringScale
                        alpha = ringAlpha
                    }
                    .border(2.dp, VibeColors.EmeraldGlow, CircleShape)
            )
        }
        Box(
            modifier = Modifier
                .size(50.dp)
                .shadow(12.dp, CircleShape, ambientColor = VibeColors.Emerald, spotColor = VibeColors.EmeraldGlow)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(listOf(VibeColors.SmokedGlass, VibeColors.OnyxDeep))
                )
                .border(
                    1.5.dp,
                    Brush.linearGradient(
                        listOf(VibeColors.PlatinumBright, VibeColors.PlatinumSlate, VibeColors.PlatinumMid)
                    ),
                    CircleShape
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(VibeColors.Emerald.copy(alpha = 0.14f))
            )
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "Open VibeVault Agent",
                tint = VibeColors.EmeraldGlow,
                modifier = Modifier.size(24.dp)
            )
        }
        if (badge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(VibeColors.Emerald)
                    .border(1.dp, VibeColors.OnyxDeep, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Black,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Compact floating VibeVault Agent window (~56% screen height) with account + region pills,
 * conversation feed, quick actions, playable track cards and a compact input bar.
 */
@Composable
fun VibeAgentFloatingWindow(
    visible: Boolean,
    memory: AgentLongTermMemory,
    accounts: List<AccountProfile>,
    region: DeviceRegion,
    feed: List<AgentFeedEntry>,
    isThinking: Boolean,
    likedIds: Set<String>,
    bottomInset: Dp,
    onClose: () -> Unit,
    onSend: (String) -> Unit,
    onQuickAction: (String) -> Unit,
    onConnectAccount: (String, String) -> Unit,
    onSwitchAccount: (String) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onQueueTrack: (Track) -> Unit,
    onSaveToVault: (Track) -> Unit,
    blackboardState: AgentBlackboardState,
    notifications: List<AgentNotification>,
    heuristics: List<LearnedHeuristic>,
    onRemoveHeuristic: (String) -> Unit,
    initialTab: AgentPanelTab = AgentPanelTab.CHAT,
    modifier: Modifier = Modifier
) {
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    var showAccountPanel by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    val listState = rememberLazyListState()

    LaunchedEffect(feed.size, isThinking, visible) {
        if (visible && feed.isNotEmpty()) {
            listState.animateScrollToItem((feed.size - 1).coerceAtLeast(0))
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(onClick = onClose)
            )
        }
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = scaleIn(
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                initialScale = 0.6f
            ) + fadeIn(),
            exit = scaleOut(targetScale = 0.7f) + fadeOut()
        ) {
            val shape = RoundedCornerShape(24.dp)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = bottomInset)
                    .imePadding()
                    .height(screenHeight * 0.72f)
                    .border(1.dp, VibeBrushes.brushedPlatinumBorder(0.45f), shape)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = { showAccountPanel = showAccountPanel && true }
                    ),
                shape = shape,
                color = VibeColors.OnyxDeep,
                shadowElevation = 18.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(VibeColors.Emerald.copy(alpha = 0.10f), VibeColors.OnyxDeep, VibeColors.OnyxMid)
                            )
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Compact header: account pill, region pill, close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = VibeColors.EmeraldGlow,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "VibeVault Agent",
                            style = MaterialTheme.typography.titleSmall.copy(brush = VibeBrushes.platinumTextBrush),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        AgentPill(
                            label = if (memory.profile.isGuest) "Guest • Connect" else memory.displayName,
                            onClick = { showAccountPanel = !showAccountPanel },
                            highlighted = !memory.profile.isGuest
                        )
                        AgentPill(label = region.pillLabel, onClick = { onQuickAction("top hits") })
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onClose),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close VibeVault Agent",
                                tint = VibeColors.PlatinumMid,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (showAccountPanel) {
                        AccountPanel(
                            memory = memory,
                            accounts = accounts,
                            onConnect = { name, handle ->
                                onConnectAccount(name, handle)
                                showAccountPanel = false
                            },
                            onSwitch = { id ->
                                onSwitchAccount(id)
                                showAccountPanel = false
                            }
                        )
                    }

                    AgentBlackboardChrome(
                        selectedTab = selectedTab,
                        onSelectTab = { selectedTab = it },
                        notifications = notifications,
                        heuristics = heuristics,
                        onRemoveHeuristic = onRemoveHeuristic
                    )

                    if (selectedTab == AgentPanelTab.BOARD) {
                        AgentBoardTab(
                            blackboardState = blackboardState,
                            likedIds = likedIds,
                            onPlayTrack = onPlayTrack,
                            onQueueTrack = onQueueTrack,
                            onSaveToVault = onSaveToVault,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    } else {
                    // Conversation feed
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(feed, key = { it.id }) { entry ->
                            AgentBubble(entry = entry)
                            if (entry.tracks.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.padding(top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val queue = entry.tracks.map { it.track }
                                    entry.tracks.forEach { card ->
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
                        if (isThinking) {
                            item(key = "thinking") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(start = 6.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = VibeColors.EmeraldGlow,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Searching YouTube & your Offline Vault...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VibeColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    }

                    // Quick-action chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "Top Local Hits" to "top hits",
                            "For You" to "recommend for me",
                            "My Vault Mix" to "my vault mix",
                            "Offline" to "offline"
                        ).forEach { (label, command) ->
                            AgentPill(label = label, onClick = { onQuickAction(command) }, highlighted = label == "Top Local Hits")
                        }
                    }

                    // Compact input bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp),
                            placeholder = {
                                Text(
                                    text = "Ask for any song, artist or mood",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            textStyle = MaterialTheme.typography.bodyMedium,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                if (input.isNotBlank()) {
                                    onSend(input)
                                    input = ""
                                }
                            }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VibeColors.EmeraldGlow,
                                unfocusedBorderColor = VibeColors.PlatinumSlate,
                                focusedTextColor = VibeColors.TextPrimary,
                                unfocusedTextColor = VibeColors.TextPrimary,
                                focusedContainerColor = VibeColors.SmokedGlass,
                                unfocusedContainerColor = VibeColors.SmokedGlass,
                                cursorColor = VibeColors.EmeraldGlow
                            )
                        )
                        val canSend = input.isNotBlank() && !isThinking
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (canSend) VibeColors.Emerald else VibeColors.SmokedGlass)
                                .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.4f), CircleShape)
                                .clickable {
                                    if (canSend) {
                                        onSend(input)
                                        input = ""
                                    } else if (input.isBlank()) {
                                        onSend("help")
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send to VibeVault Agent",
                                tint = if (canSend) Color.Black else VibeColors.PlatinumMid,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentPill(
    label: String,
    onClick: () -> Unit,
    highlighted: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (highlighted) VibeColors.Emerald.copy(alpha = 0.18f) else VibeColors.SmokedGlass,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.36f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (highlighted) VibeColors.EmeraldGlow else VibeColors.PlatinumBright,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun AgentBubble(entry: AgentFeedEntry) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (entry.fromUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (entry.fromUser) VibeColors.Emerald.copy(alpha = 0.22f) else VibeColors.SmokedGlass,
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .border(0.5.dp, VibeBrushes.brushedPlatinumBorder(0.22f), RoundedCornerShape(16.dp))
        ) {
            Text(
                text = entry.text,
                style = MaterialTheme.typography.bodyMedium,
                color = VibeColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
internal fun AgentTrackCardRow(
    card: AgentTrackCard,
    isLiked: Boolean,
    onPlay: () -> Unit,
    onQueue: () -> Unit,
    onSave: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VibeColors.OnyxMid,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.28f), RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onPlay)
            ) {
                TrackArtwork(url = card.track.artworkUrl, source = card.track.source, size = 42.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = VibeColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = card.track.artist + (card.badge?.let { " • " + it } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = VibeColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AgentActionButton(
                    label = "Play",
                    icon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp)) },
                    primary = true,
                    onClick = onPlay,
                    modifier = Modifier.weight(1f)
                )
                AgentActionButton(
                    label = "Queue",
                    icon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, tint = VibeColors.PlatinumBright, modifier = Modifier.size(16.dp)) },
                    primary = false,
                    onClick = onQueue,
                    modifier = Modifier.weight(1f)
                )
                AgentActionButton(
                    label = if (isLiked) "Saved" else "Save to Vault",
                    icon = {
                        Icon(
                            if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = if (isLiked) VibeColors.EmeraldGlow else VibeColors.PlatinumBright,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    primary = false,
                    onClick = onSave,
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }
}

@Composable
private fun AgentActionButton(
    label: String,
    icon: @Composable () -> Unit,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (primary) VibeColors.Emerald else VibeColors.SmokedGlass)
            .border(0.5.dp, VibeBrushes.brushedPlatinumBorder(0.3f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        icon()
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (primary) Color.Black else VibeColors.PlatinumBright,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AccountPanel(
    memory: AgentLongTermMemory,
    accounts: List<AccountProfile>,
    onConnect: (String, String) -> Unit,
    onSwitch: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var handle by remember { mutableStateOf("") }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = VibeColors.SmokedGlass,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.3f), RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Account memory",
                style = MaterialTheme.typography.labelLarge,
                color = VibeColors.PlatinumBright,
                maxLines = 1
            )
            val chips = (memory.favoriteArtists.take(4) + memory.favoriteMoods.take(2) + memory.rememberedFacts.take(2))
            if (chips.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    chips.forEach { chip ->
                        Text(
                            text = chip,
                            style = MaterialTheme.typography.labelSmall,
                            color = VibeColors.EmeraldGlow,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(VibeColors.Emerald.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            } else {
                Text(
                    text = "No remembered taste yet. Tell me \"I like ...\" and I'll remember it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VibeColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val others = accounts.filter { it.accountId != memory.accountId }
            if (others.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    others.forEach { account ->
                        AgentPill(
                            label = "Switch: " + account.displayName,
                            onClick = { onSwitch(account.accountId) }
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Name", maxLines = 1, style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it },
                    placeholder = { Text("Email / handle", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.2f),
                    textStyle = MaterialTheme.typography.bodySmall
                )
            }
            val canConnect = name.isNotBlank() || handle.isNotBlank()
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (canConnect) VibeColors.Emerald else VibeColors.OnyxMid,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        if (canConnect) {
                            onConnect(name, handle)
                            name = ""
                            handle = ""
                        } else {
                            name = memory.displayName.takeUnless { memory.profile.isGuest }.orEmpty()
                        }
                    }
            ) {
                Text(
                    text = "Connect account",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (canConnect) Color.Black else VibeColors.TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}
