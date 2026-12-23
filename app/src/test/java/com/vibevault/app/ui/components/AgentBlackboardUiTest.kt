package com.vibevault.app.ui.components

import com.vibevault.app.core.agent.AgentNotification
import com.vibevault.app.core.agent.AgentTaskState
import com.vibevault.app.core.agent.AgentTaskStatus
import com.vibevault.app.core.agent.AgentTrackCard
import com.vibevault.app.core.agent.BlackboardArtifact
import com.vibevault.app.core.agent.LearnedHeuristic
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentBlackboardUiTest {

    private fun track(id: String, title: String) = Track(
        id = Track.canonicalId(id),
        source = TrackSource.YOUTUBE,
        externalId = id,
        title = title,
        artist = "Dua Lipa"
    )

    @Test
    fun orbBadgeText_hidesZeroAndCapsAtNinePlus() {
        assertNull(AgentBlackboardUi.orbBadgeText(0))
        assertNull(AgentBlackboardUi.orbBadgeText(-3))
        assertEquals("1", AgentBlackboardUi.orbBadgeText(1))
        assertEquals("9", AgentBlackboardUi.orbBadgeText(9))
        assertEquals("9+", AgentBlackboardUi.orbBadgeText(10))
        assertEquals("9+", AgentBlackboardUi.orbBadgeText(42))
    }

    @Test
    fun statusPillText_doesNotRepeatSourceNames() {
        assertEquals(
            "YouTube completed",
            AgentBlackboardUi.statusPillText(AgentNotification("n1", "YouTube YouTube completed"))
        )
        assertEquals(
            "YouTube: completed",
            AgentBlackboardUi.statusPillText("YouTube: YouTube completed")
        )
        assertEquals(
            "Local hits timed out",
            AgentBlackboardUi.statusPillText("Local hits Local hits timed out")
        )
        assertEquals("Vault failed", AgentBlackboardUi.statusPillText("  Vault   failed  "))
    }

    @Test
    fun sortedArtifacts_ordersNewestFirstThenKey() {
        val older = BlackboardArtifact.Note("master:a", "A", "older", updatedAtMs = 10L)
        val newer = BlackboardArtifact.TrackList("master:b", "B", emptyList(), updatedAtMs = 30L)
        val sameTime = BlackboardArtifact.Note("master:c", "C", "tie", updatedAtMs = 30L)
        val sorted = AgentBlackboardUi.sortedArtifacts(mapOf(older.key to older, newer.key to newer, sameTime.key to sameTime))
        assertEquals(listOf("master:b", "master:c", "master:a"), sorted.map { it.key })
    }

    @Test
    fun truncateNote_collapsesLongBodiesUntilExpanded() {
        val body = "x".repeat(AgentBlackboardUi.NOTE_COLLAPSE_CHARS + 12)
        assertTrue(AgentBlackboardUi.noteNeedsTruncation(body))
        val collapsed = AgentBlackboardUi.truncateNote(body, expanded = false)
        assertTrue(collapsed.endsWith("…"))
        assertTrue(collapsed.length < body.length)
        assertEquals(body, AgentBlackboardUi.truncateNote(body, expanded = true))
        assertFalse(AgentBlackboardUi.noteNeedsTruncation("short note"))
        assertEquals("short note", AgentBlackboardUi.truncateNote("short note", expanded = false))
    }

    @Test
    fun trackCountLabels_pluralizeAndIgnoreNotes() {
        val tracks = listOf(
            AgentTrackCard(track("TUVcZfQe-Kw", "Levitating")),
            AgentTrackCard(track("4NRXx6U8ABQ", "Blinding Lights"))
        )
        val list = BlackboardArtifact.TrackList("master:youtube", "YouTube", tracks, 1L)
        val note = BlackboardArtifact.Note("master:note", "Note", "body", 1L)
        assertEquals(2, AgentBlackboardUi.trackCount(list))
        assertEquals("2 tracks", AgentBlackboardUi.trackCountLabel(list))
        assertEquals(0, AgentBlackboardUi.trackCount(note))
        assertEquals("0 tracks", AgentBlackboardUi.trackCountLabel(0))
        assertEquals("1 track", AgentBlackboardUi.trackCountLabel(1))
    }

    @Test
    fun sortedTasks_putsRunningAheadOfCompleted() {
        val tasks = listOf(
            AgentTaskStatus("1", "Vault", AgentTaskState.COMPLETED),
            AgentTaskStatus("2", "YouTube", AgentTaskState.RUNNING),
            AgentTaskStatus("3", "Offline", AgentTaskState.FAILED, error = "Offline failed")
        )
        assertEquals(listOf("YouTube", "Offline", "Vault"), AgentBlackboardUi.sortedTasks(tasks).map { it.name })
        assertEquals("YouTube · running", AgentBlackboardUi.taskStatusLabel(tasks[1]))
    }

    @Test
    fun heuristicChipLabel_includesDomainWhenDistinct() {
        val heuristic = LearnedHeuristic("h1", "taste", "prefers Dua Lipa", 1L)
        assertEquals("taste · prefers Dua Lipa", AgentBlackboardUi.heuristicChipLabel(heuristic))
    }
}
