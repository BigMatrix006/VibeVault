package com.vibevault.app.ui.components

import com.vibevault.app.core.agent.AgentBlackboard
import com.vibevault.app.core.agent.AgentNotification
import com.vibevault.app.core.agent.AgentTaskState
import com.vibevault.app.core.agent.AgentTaskStatus
import com.vibevault.app.core.agent.BlackboardArtifact
import com.vibevault.app.core.agent.LearnedHeuristic
import com.vibevault.app.core.agent.VibeAgentOrchestrator

/**
 * Pure display helpers for the agent blackboard Board tab, orb badge, status pill,
 * artifact ordering, note truncation, and track-count labels. No Compose state lives here.
 */
object AgentBlackboardUi {
    const val NOTE_COLLAPSE_CHARS = 160
    const val STATUS_PILL_MS = 4_000L
    const val ORB_BADGE_CAP = 9

    private val SOURCE_NAMES = listOf(
        VibeAgentOrchestrator.SOURCE_LOCAL,
        VibeAgentOrchestrator.SOURCE_YOUTUBE,
        VibeAgentOrchestrator.SOURCE_OFFLINE,
        VibeAgentOrchestrator.SOURCE_VAULT
    )

    /** Badge text for the floating orb, or null when no tasks are running. Caps at "9+". */
    fun orbBadgeText(activeTaskCount: Int): String? {
        if (activeTaskCount <= 0) return null
        return if (activeTaskCount > ORB_BADGE_CAP) "9+" else activeTaskCount.toString()
    }

    /**
     * Status-pill copy for a blackboard notification. Collapses immediately repeated source
     * names ("YouTube YouTube completed" -> "YouTube completed") so the pill never echoes them.
     */
    fun statusPillText(notification: AgentNotification): String = collapseRepeatedSourceNames(notification.message)

    fun statusPillText(message: String): String = collapseRepeatedSourceNames(message)

    fun collapseRepeatedSourceNames(raw: String): String {
        var text = raw.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return text
        for (name in SOURCE_NAMES) {
            val escaped = Regex.escape(name)
            val repeated = Regex("(?i)\\b$escaped(\\s*[:·\\-]\\s*|\\s+)$escaped\\b")
            while (repeated.containsMatchIn(text)) {
                text = repeated.replace(text) { match ->
                    val separator = match.groupValues[1]
                    if (separator.any { it == ':' || it == '·' || it == '-' }) {
                        name + separator.trimEnd() + " "
                    } else {
                        name + " "
                    }
                }.replace(Regex("\\s+"), " ").trim()
            }
        }
        return text
    }

    /** Newest artifacts first; ties break on namespaced key for a stable Board order. */
    fun sortedArtifacts(artifacts: Map<String, BlackboardArtifact>): List<BlackboardArtifact> =
        artifacts.values.sortedWith(
            compareByDescending<BlackboardArtifact> { it.updatedAtMs }.thenBy { it.key }
        )

    fun sortedArtifacts(artifacts: Collection<BlackboardArtifact>): List<BlackboardArtifact> =
        artifacts.sortedWith(
            compareByDescending<BlackboardArtifact> { it.updatedAtMs }.thenBy { it.key }
        )

    /** Running tasks first, then failed, then completed; original order is preserved inside a state. */
    fun sortedTasks(tasks: List<AgentTaskStatus>): List<AgentTaskStatus> {
        val rank = mapOf(
            AgentTaskState.RUNNING to 0,
            AgentTaskState.FAILED to 1,
            AgentTaskState.COMPLETED to 2
        )
        return tasks.sortedBy { rank[it.state] ?: 3 }
    }

    fun taskStatusLabel(task: AgentTaskStatus): String {
        val state = when (task.state) {
            AgentTaskState.RUNNING -> "running"
            AgentTaskState.COMPLETED -> "completed"
            AgentTaskState.FAILED -> "failed"
        }
        val detail = task.error?.takeIf { it.isNotBlank() }?.let { collapseRepeatedSourceNames(it) }
        return if (detail != null && !detail.startsWith(task.name, ignoreCase = true)) {
            task.name + " · " + state + " · " + detail
        } else if (detail != null) {
            collapseRepeatedSourceNames(detail) + " · " + state
        } else {
            task.name + " · " + state
        }
    }

    fun noteNeedsTruncation(body: String, limit: Int = NOTE_COLLAPSE_CHARS): Boolean =
        body.length > limit

    fun truncateNote(body: String, expanded: Boolean, limit: Int = NOTE_COLLAPSE_CHARS): String {
        if (expanded || body.length <= limit) return body
        val sliced = body.take(limit).trimEnd()
        return if (sliced.isEmpty()) body.take(limit) else sliced + "…"
    }

    fun trackCount(artifact: BlackboardArtifact): Int = when (artifact) {
        is BlackboardArtifact.TrackList -> artifact.tracks.size
        is BlackboardArtifact.Note -> 0
    }

    fun trackCountLabel(count: Int): String = when {
        count <= 0 -> "0 tracks"
        count == 1 -> "1 track"
        else -> count.toString() + " tracks"
    }

    fun trackCountLabel(artifact: BlackboardArtifact): String = trackCountLabel(trackCount(artifact))

    fun artifactTitle(artifact: BlackboardArtifact): String = when (artifact) {
        is BlackboardArtifact.TrackList -> artifact.title.ifBlank { artifact.key }
        is BlackboardArtifact.Note -> artifact.title.ifBlank { artifact.key }
    }

    fun heuristicChipLabel(heuristic: LearnedHeuristic): String {
        val domain = heuristic.domain.trim()
        val rule = heuristic.rule.trim()
        return if (domain.isEmpty() || domain.equals(heuristic.rule, ignoreCase = true)) rule
        else domain + " · " + rule
    }

    fun ownerLabel(namespacedKey: String): String? = AgentBlackboard.MASTER_AGENT_ID.let { master ->
        val owner = namespacedKey.substringBefore(AgentBlackboard.NAMESPACE_SEPARATOR, missingDelimiterValue = "")
        owner.takeIf { it.isNotEmpty() && it != master }
    }
}
