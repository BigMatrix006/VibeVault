package com.vibevault.app.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.agent.AccountProfile
import com.vibevault.app.core.agent.AgentBlackboardState
import com.vibevault.app.core.agent.AgentLongTermMemory
import com.vibevault.app.core.agent.AgentMessage
import com.vibevault.app.core.agent.AgentNotification
import com.vibevault.app.core.agent.AgentTaskState
import com.vibevault.app.core.agent.AgentTaskStatus
import com.vibevault.app.core.agent.AgentTrackCard
import com.vibevault.app.core.agent.BlackboardArtifact
import com.vibevault.app.core.agent.LearnedHeuristic
import com.vibevault.app.core.location.DeviceRegion
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import com.vibevault.app.ui.components.AgentFeedEntry
import com.vibevault.app.ui.components.AgentPanelTab
import com.vibevault.app.ui.components.VibeAgentFloatingWindow
import com.vibevault.app.ui.components.VibeAgentOrb
import com.vibevault.app.ui.theme.VibeColors
import com.vibevault.app.ui.theme.VibeVaultTheme

/** Real domain-model fixtures used by Compose preview composables and Roborazzi screenshot tests. */
object PreviewFixtures {
    val albania: DeviceRegion = DeviceRegion(countryCode = "AL", countryName = "Albania", cityName = "Tirana")

    val duaLevitating: Track = Track(
        id = Track.canonicalId("TUVcZfQe-Kw"),
        source = TrackSource.YOUTUBE,
        externalId = "TUVcZfQe-Kw",
        title = "Levitating",
        artist = "Dua Lipa",
        album = "Future Nostalgia",
        durationMs = 203_000L,
        artworkUrl = null,
        genre = "Pop"
    )

    val weekndBlinding: Track = Track(
        id = Track.canonicalId("4NRXx6U8ABQ"),
        source = TrackSource.YOUTUBE,
        externalId = "4NRXx6U8ABQ",
        title = "Blinding Lights",
        artist = "The Weeknd",
        album = "After Hours",
        durationMs = 200_000L,
        artworkUrl = null,
        genre = "Pop"
    )

    val duaCards: List<AgentTrackCard> = listOf(
        AgentTrackCard(duaLevitating, "YouTube"),
        AgentTrackCard(weekndBlinding, "YouTube")
    )

    val guestMemory: AgentLongTermMemory = AgentLongTermMemory(
        profile = AccountProfile(accountId = "guest", displayName = "Guest"),
        messages = emptyList()
    )

    val connectedMemory: AgentLongTermMemory = AgentLongTermMemory(
        profile = AccountProfile(accountId = "nikson", displayName = "Nikson", accountHandle = "nikson"),
        favoriteArtists = listOf("Dua Lipa", "The Weeknd"),
        favoriteMoods = listOf("night drive"),
        rememberedFacts = listOf("Likes synthwave"),
        messages = listOf(
            AgentMessage(id = "m1", fromUser = true, text = "play something like Dua Lipa", trackIds = listOf(duaLevitating.id), timestampMs = 1_700_000_000_000L),
            AgentMessage(id = "m2", fromUser = false, text = "Here's what I found for \"Dua Lipa\":", trackIds = listOf(duaLevitating.id, weekndBlinding.id), timestampMs = 1_700_000_000_100L)
        ),
        interactionCount = 4,
        heuristics = listOf(
            LearnedHeuristic(id = "h1", domain = "taste", rule = "prefers Dua Lipa", timestampMs = 1_700_000_000_000L),
            LearnedHeuristic(id = "h2", domain = "avoid", rule = "dislike karaoke", timestampMs = 1_700_000_000_200L)
        )
    )

    val guestFeed: List<AgentFeedEntry> = listOf(
        AgentFeedEntry(
            id = "greet_guest",
            fromUser = false,
            text = "Hi there! I'm your VibeVault Agent. Tell me your name or connect your account, and I'll learn your taste and remember it even after the app closes. Want Tirana's top hits to start?"
        )
    )

    val conversationFeed: List<AgentFeedEntry> = listOf(
        AgentFeedEntry(id = "u1", fromUser = true, text = "play something like Dua Lipa"),
        AgentFeedEntry(
            id = "a1",
            fromUser = false,
            text = "Here's what I found for \"Dua Lipa\":",
            tracks = duaCards
        )
    )

    val youtubeList: BlackboardArtifact.TrackList = BlackboardArtifact.TrackList(
        key = "master:youtube",
        title = "YouTube: Dua Lipa",
        tracks = duaCards,
        updatedAtMs = 1_700_000_100_500L
    )

    val reasoningNote: BlackboardArtifact.Note = BlackboardArtifact.Note(
        key = "master:reply-search",
        title = "Search reasoning",
        body = "Merged YouTube, Vault, Offline, and Local hits for Dua Lipa. Preference ranking boosted Future Nostalgia tracks and dropped karaoke matches. The board keeps the source lists so you can Play All or save individual tracks to Your Vault without leaving the agent window.",
        updatedAtMs = 1_700_000_100_000L
    )

    val populatedBoard: AgentBlackboardState = AgentBlackboardState(
        artifacts = mapOf(
            youtubeList.key to youtubeList,
            reasoningNote.key to reasoningNote
        ),
        tasks = listOf(
            AgentTaskStatus(id = "t-youtube", name = "YouTube", state = AgentTaskState.COMPLETED, outputKey = youtubeList.key),
            AgentTaskStatus(id = "t-vault", name = "Vault", state = AgentTaskState.COMPLETED, outputKey = "master:vault")
        ),
        activeTaskCount = 0
    )

    val runningBoard: AgentBlackboardState = AgentBlackboardState(
        artifacts = mapOf(youtubeList.key to youtubeList),
        tasks = listOf(
            AgentTaskStatus(id = "t-youtube", name = "YouTube", state = AgentTaskState.RUNNING),
            AgentTaskStatus(id = "t-offline", name = "Offline", state = AgentTaskState.RUNNING),
            AgentTaskStatus(id = "t-vault", name = "Vault", state = AgentTaskState.COMPLETED, outputKey = "master:vault")
        ),
        activeTaskCount = 2
    )

    val emptyBoard: AgentBlackboardState = AgentBlackboardState()

    val sampleNotifications: List<AgentNotification> = listOf(
        AgentNotification(id = "n1", message = "YouTube completed"),
        AgentNotification(id = "n2", message = "Vault completed")
    )
}

@Composable
private fun PreviewAgentWindow(
    memory: AgentLongTermMemory,
    feed: List<AgentFeedEntry>,
    blackboardState: AgentBlackboardState,
    notifications: List<AgentNotification>,
    initialTab: AgentPanelTab,
    isThinking: Boolean = false
) {
    val heuristics = remember { mutableStateListOf<LearnedHeuristic>().also { it.addAll(memory.heuristics) } }
    var lastAction by remember { mutableStateOf("idle") }
    VibeVaultTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VibeColors.OnyxDeep)
        ) {
            VibeAgentFloatingWindow(
                visible = true,
                memory = memory,
                accounts = listOf(memory.profile),
                region = PreviewFixtures.albania,
                feed = feed,
                isThinking = isThinking,
                likedIds = emptySet(),
                bottomInset = 12.dp,
                onClose = { lastAction = "close" },
                onSend = { lastAction = it },
                onQuickAction = { lastAction = it },
                onConnectAccount = { name, handle -> lastAction = name + handle },
                onSwitchAccount = { lastAction = it },
                onPlayTrack = { track, _ -> lastAction = track.id },
                onQueueTrack = { lastAction = it.id },
                onSaveToVault = { lastAction = it.id },
                blackboardState = blackboardState,
                notifications = notifications,
                heuristics = heuristics,
                onRemoveHeuristic = { id -> heuristics.removeAll { it.id == id } },
                initialTab = initialTab
            )
        }
    }
}

@Preview(name = "Agent orb", showBackground = true, backgroundColor = 0xFF050608, widthDp = 120, heightDp = 120)
@Composable
fun PreviewAgentOrb() {
    VibeVaultTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VibeColors.OnyxDeep)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            var opened by remember { mutableStateOf(false) }
            VibeAgentOrb(onClick = { opened = true }, activeTaskCount = 3)
            if (opened) {
                Text(text = "Agent opened", color = VibeColors.EmeraldGlow)
            }
        }
    }
}

@Preview(name = "Guest chat", showBackground = true, backgroundColor = 0xFF050608, widthDp = 411, heightDp = 891)
@Composable
fun PreviewGuestChat() {
    PreviewAgentWindow(
        memory = PreviewFixtures.guestMemory,
        feed = PreviewFixtures.guestFeed,
        blackboardState = PreviewFixtures.emptyBoard,
        notifications = emptyList(),
        initialTab = AgentPanelTab.CHAT
    )
}

@Preview(name = "Conversation", showBackground = true, backgroundColor = 0xFF050608, widthDp = 411, heightDp = 891)
@Composable
fun PreviewConversation() {
    PreviewAgentWindow(
        memory = PreviewFixtures.connectedMemory,
        feed = PreviewFixtures.conversationFeed,
        blackboardState = PreviewFixtures.populatedBoard,
        notifications = PreviewFixtures.sampleNotifications,
        initialTab = AgentPanelTab.CHAT
    )
}

@Preview(name = "Running tasks", showBackground = true, backgroundColor = 0xFF050608, widthDp = 411, heightDp = 891)
@Composable
fun PreviewRunningTasks() {
    PreviewAgentWindow(
        memory = PreviewFixtures.connectedMemory,
        feed = PreviewFixtures.conversationFeed,
        blackboardState = PreviewFixtures.runningBoard,
        notifications = listOf(AgentNotification(id = "run", message = "YouTube running")),
        initialTab = AgentPanelTab.BOARD,
        isThinking = true
    )
}

@Preview(name = "Board", showBackground = true, backgroundColor = 0xFF050608, widthDp = 411, heightDp = 891)
@Composable
fun PreviewBoard() {
    PreviewAgentWindow(
        memory = PreviewFixtures.connectedMemory,
        feed = PreviewFixtures.conversationFeed,
        blackboardState = PreviewFixtures.populatedBoard,
        notifications = PreviewFixtures.sampleNotifications,
        initialTab = AgentPanelTab.BOARD
    )
}

@Preview(name = "Empty Board", showBackground = true, backgroundColor = 0xFF050608, widthDp = 411, heightDp = 891)
@Composable
fun PreviewEmptyBoard() {
    PreviewAgentWindow(
        memory = PreviewFixtures.guestMemory,
        feed = PreviewFixtures.guestFeed,
        blackboardState = PreviewFixtures.emptyBoard,
        notifications = emptyList(),
        initialTab = AgentPanelTab.BOARD
    )
}
