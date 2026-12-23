package com.vibevault.app.core.agent

import com.vibevault.app.core.location.DeviceRegion
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class AgentBlackboardTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val albania = DeviceRegion("AL", "Albania", "Tirana")

    private fun yt(id: String, title: String, artist: String, plays: Int = 0, liked: Boolean = false) = Track(
        id = "yt:" + id, source = TrackSource.YOUTUBE, externalId = id, title = title, artist = artist,
        playCount = plays, isLiked = liked
    )

    private fun offlineTrack(name: String, title: String, artist: String) = Track(
        id = "offline:mp3:" + name, source = TrackSource.OFFLINE_AUDIO, externalId = "/data/" + name,
        title = title, artist = artist, hasVideo = false
    )

    private fun note(body: String) = BlackboardArtifact.Note("ignored", "t", body, 1L)

    private fun store(pointer: InMemoryAccountPointer = InMemoryAccountPointer()) =
        AgentMemoryStore(File(tmp.root, "agent_memory"), pointer)

    // -----------------------------------------------------------------------------------------
    // Namespacing, isolation, LRU, size cap
    // -----------------------------------------------------------------------------------------

    @Test
    fun writesAreNamespacedAndIsolatedBetweenAgents() = runTest {
        val bb = AgentBlackboard()
        assertEquals("bg1:mix", bb.namespacedKey("bg1", "mix"))
        assertEquals("master:mix", bb.namespacedKey(" master ", "mix"))
        assertNull(bb.namespacedKey("a:b", "mix"))
        assertNull(bb.namespacedKey("bg1", "a:b"))
        assertNull(bb.namespacedKey("", "mix"))
        assertNull(bb.namespacedKey("bg1", "  "))

        assertTrue(bb.putArtifact("master", "mix", note("master mix")) is BlackboardResult.Success)
        assertTrue(bb.putArtifact("bg1", "mix", note("bg mix")) is BlackboardResult.Success)
        assertTrue(bb.putArtifact("bg1", "master:mix", note("spoof")) is BlackboardResult.Error)

        assertEquals("master mix", (bb.getArtifact("master", "mix") as BlackboardArtifact.Note).body)
        assertEquals("bg mix", (bb.getArtifact("bg1", "mix") as BlackboardArtifact.Note).body)
        assertEquals("bg1:mix", bb.getArtifact("bg1", "mix")!!.key)
        assertEquals(setOf("bg1:mix"), bb.artifactsOf("bg1").keys)
        assertEquals("bg1", bb.ownerOf("bg1:mix"))

        assertFalse(bb.removeArtifact("bg2", "mix"))
        assertTrue(bb.removeArtifact("bg1", "mix"))
        assertNotNull(bb.getArtifact("master", "mix"))
        assertEquals(1, bb.state.value.artifacts.size)
    }

    @Test
    fun artifactsAreLruCappedAt50Keys() = runTest {
        val bb = AgentBlackboard()
        for (i in 1..50) bb.putArtifact("master", "k" + i, note("v" + i))
        assertEquals(50, bb.state.value.artifacts.size)
        // Touch k1 so it becomes most recently used; k2 is now the eldest.
        assertNotNull(bb.getArtifact("master", "k1"))
        bb.putArtifact("master", "k51", note("v51"))
        assertEquals(50, bb.state.value.artifacts.size)
        assertNull(bb.getArtifact("master", "k2"))
        assertNotNull(bb.getArtifact("master", "k1"))
        assertNotNull(bb.getArtifact("master", "k51"))
        // Overwriting an existing key does not grow the map or evict.
        bb.putArtifact("master", "k3", note("updated"))
        assertEquals(50, bb.state.value.artifacts.size)
    }

    @Test
    fun oversizedArtifactsAreTruncatedOrRejected() = runTest {
        val bb = AgentBlackboard()
        val big = bb.putArtifact("master", "big", note("x".repeat(200_000)))
        assertTrue(big is BlackboardResult.Success)
        val stored = bb.getArtifact("master", "big")!!
        assertTrue(AgentBlackboard.artifactBytes(stored) <= bb.config.maxArtifactBytes)
        assertTrue((stored as BlackboardArtifact.Note).body.isNotEmpty())

        val tracks = (1..3000).map { AgentTrackCard(yt("id" + it, "Title number " + it, "Artist " + it), "YouTube") }
        val list = bb.putArtifact("master", "list", BlackboardArtifact.TrackList("list", "Big", tracks, 1L))
        assertTrue(list is BlackboardResult.Success)
        val storedList = bb.getArtifact("master", "list") as BlackboardArtifact.TrackList
        assertTrue(storedList.tracks.size < tracks.size)
        assertTrue(AgentBlackboard.artifactBytes(storedList) <= bb.config.maxArtifactBytes)

        val hugeTitle = bb.putArtifact("master", "title", BlackboardArtifact.Note("k", "y".repeat(70_000), "b", 1L))
        assertTrue(hugeTitle is BlackboardResult.Error)
        assertNull(bb.getArtifact("master", "title"))
    }

    // -----------------------------------------------------------------------------------------
    // Governance
    // -----------------------------------------------------------------------------------------

    @Test
    fun perGoalSpawnCapAndDepthAreEnforcedWithoutCrossGoalInterference() = runTest {
        val bb = AgentBlackboard()
        repeat(10) { assertTrue(bb.requestSpawn("goalA", 0) is SpawnResult.Granted) }
        val rejected = bb.requestSpawn("goalA", 0)
        assertTrue(rejected is SpawnResult.Rejected && rejected.reason == SpawnRejection.GOAL_SPAWN_LIMIT)
        // A different goal (e.g. a new prompt) has its own budget.
        assertTrue(bb.requestSpawn("goalB", 2) is SpawnResult.Granted)
        assertEquals(10, bb.spawnsUsed("goalA"))
        assertEquals(1, bb.spawnsUsed("goalB"))

        val deep = bb.requestSpawn("goalC", 3)
        assertTrue(deep is SpawnResult.Rejected && deep.reason == SpawnRejection.DEPTH_EXCEEDED)
        assertEquals(0, bb.spawnsUsed("goalC"))
        assertTrue(bb.requestSpawn("goalC", 2) is SpawnResult.Granted)
        assertTrue(bb.requestSpawn("", 0) is SpawnResult.Rejected)

        // Re-requesting goalA later still sees the exhausted budget (never globally reset).
        assertTrue(bb.requestSpawn("goalB", 0) is SpawnResult.Granted)
        assertTrue(bb.requestSpawn("goalA", 0) is SpawnResult.Rejected)
    }

    @Test
    fun exhaustedGoalRejectsSourceWithoutRunningIt() = runTest {
        val bb = AgentBlackboard()
        repeat(10) { bb.requestSpawn("g", 0) }
        var ran = false
        val r = bb.runSource("g", "master", BlackboardSource("s", "s") { ran = true; 1 })
        assertTrue(r is BlackboardResult.Error)
        assertFalse(ran)
    }

    // -----------------------------------------------------------------------------------------
    // Concurrency + fault isolation
    // -----------------------------------------------------------------------------------------

    @Test
    fun semaphoreCapsConcurrentSourcesAtFour() = runTest {
        val bb = AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler))
        val current = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val sources = (1..8).map { i ->
            BlackboardSource("s" + i, "k" + i) {
                val now = current.incrementAndGet()
                peak.updateAndGet { maxOf(it, now) }
                delay(1_000)
                current.decrementAndGet()
                i
            }
        }
        val results = bb.runPipeline("goal", "master", sources)
        assertEquals(8, results.size)
        assertTrue(results.all { it is BlackboardResult.Success })
        assertEquals(4, peak.get())
        assertEquals(4, bb.peakConcurrentSources)
    }

    @Test
    fun failingSourceDoesNotCancelSiblings() = runTest {
        val bb = AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler))
        val sources = listOf(
            BlackboardSource("ok1", "ok1") { delay(100); "a" },
            BlackboardSource<String>("boom", "boom") { delay(50); throw IllegalStateException("network down") },
            BlackboardSource("ok2", "ok2") { delay(200); "b" }
        )
        val results = bb.runPipeline("goal", "master", sources)
        assertEquals(BlackboardResult.Success("a"), results[0])
        assertTrue(results[1] is BlackboardResult.Error)
        assertTrue((results[1] as BlackboardResult.Error).cause is IllegalStateException)
        assertEquals(BlackboardResult.Success("b"), results[2])
        val tasks = bb.state.value.tasks
        assertEquals(3, tasks.size)
        assertEquals(1, tasks.count { it.state == AgentTaskState.FAILED })
        assertEquals(0, bb.state.value.activeTaskCount)
        assertFalse(bb.state.value.artifacts.containsKey("master:boom"))
    }

    // -----------------------------------------------------------------------------------------
    // Timeouts, cancellation, task history
    // -----------------------------------------------------------------------------------------

    @Test
    fun slowSourceMapsToTimeout() = runTest {
        val bb = AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler))
        val r = bb.runSource("g", "master", BlackboardSource("slow", "slow") { delay(15_001); 1 })
        assertTrue(r is BlackboardResult.Timeout)
        val fast = bb.runSource("g", "master", BlackboardSource("fast", "fast") { delay(14_000); 2 })
        assertEquals(BlackboardResult.Success(2), fast)
    }

    @Test
    fun pipelineTimeoutMapsEverySourceToTimeout() = runTest {
        val bb = AgentBlackboard(
            config = AgentBlackboardConfig(sourceTimeoutMs = 60_000L, pipelineTimeoutMs = 30_000L),
            dispatcher = StandardTestDispatcher(testScheduler)
        )
        val sources = (1..3).map { i -> BlackboardSource("s" + i, "k" + i) { delay(45_000); i } }
        val results = bb.runPipeline("goal", "master", sources)
        assertEquals(3, results.size)
        assertTrue(results.all { it is BlackboardResult.Timeout })
    }

    @Test
    fun callerCancellationIsRethrown() = runTest {
        val bb = AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler))
        val started = CompletableDeferred<Unit>()
        var cancelledSeen = false
        var returned: BlackboardResult<Int>? = null
        val job = launch {
            try {
                returned = bb.runSource("g", "master", BlackboardSource("long", "long") {
                    started.complete(Unit)
                    try {
                        delay(10_000)
                    } catch (e: CancellationException) {
                        cancelledSeen = true
                        throw e
                    }
                    1
                })
            } catch (e: CancellationException) {
                cancelledSeen = true
                throw e
            }
        }
        started.await()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertTrue(cancelledSeen)
        assertNull(returned)
        assertEquals(0, bb.state.value.activeTaskCount)
    }

    @Test
    fun cancelledTaskIsMarkedFailedInsteadOfLeftRunning() = runTest {
        val bb = AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler))
        val started = CompletableDeferred<Unit>()
        val job = launch {
            bb.runSource("g", "master", BlackboardSource("long", "long") {
                started.complete(Unit)
                delay(10_000)
                1
            })
        }
        started.await()
        job.cancelAndJoin()
        val tasks = bb.state.value.tasks
        assertEquals(1, tasks.size)
        assertEquals(AgentTaskState.FAILED, tasks.single().state)
        assertEquals("cancelled", tasks.single().error)
        assertTrue(tasks.none { it.state == AgentTaskState.RUNNING })
        assertEquals(0, bb.state.value.activeTaskCount)
    }

    @Test
    fun spawnsByGoalIsLruCappedAgainstUniqueGoalIds() = runTest {
        val bb = AgentBlackboard(config = AgentBlackboardConfig(maxTrackedGoals = 8))
        repeat(10) { assertTrue(bb.requestSpawn("keep", 0) is SpawnResult.Granted) }
        assertEquals(10, bb.spawnsUsed("keep"))
        for (i in 1..40) {
            assertTrue(bb.requestSpawn("goal-$i", 0) is SpawnResult.Granted)
        }
        assertTrue(bb.trackedGoalCount() <= 8)
        assertEquals(0, bb.spawnsUsed("keep"))
        assertEquals(1, bb.spawnsUsed("goal-40"))
        // A still-tracked goal keeps its cap; eviction is what forgets idle UUID goals.
        repeat(9) { assertTrue(bb.requestSpawn("goal-40", 0) is SpawnResult.Granted) }
        assertTrue(bb.requestSpawn("goal-40", 0) is SpawnResult.Rejected)
        assertTrue(bb.trackedGoalCount() <= 8)
    }

    @Test
    fun cancellingExternalScopeCancelsBlackboardScope() = runTest {
        val parentJob = Job()
        val external = CoroutineScope(parentJob + StandardTestDispatcher(testScheduler))
        val bb = AgentBlackboard(
            dispatcher = StandardTestDispatcher(testScheduler),
            externalScope = external
        )
        assertTrue(bb.scope.isActive)
        val started = CompletableDeferred<Unit>()
        val child = bb.scope.launch {
            started.complete(Unit)
            delay(10_000)
        }
        started.await()
        parentJob.cancel()
        runCurrent()
        assertFalse(bb.scope.isActive)
        assertTrue(child.isCancelled)
        bb.close()
    }

    @Test
    fun taskHistoryIsPrunedToLatest20() = runTest {
        val bb = AgentBlackboard()
        for (i in 1..25) {
            bb.runSource("goal" + i, "master", BlackboardSource("task" + i, "k" + i) { i })
        }
        val tasks = bb.state.value.tasks
        assertEquals(20, tasks.size)
        assertEquals("task6", tasks.first().name)
        assertEquals("task25", tasks.last().name)
        assertTrue(tasks.all { it.state == AgentTaskState.COMPLETED })
        assertEquals("master:k25", tasks.last().outputKey)
    }

    @Test
    fun notificationsAreEmittedForCompletionAndFailure() = runTest {
        val bb = AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler))
        val received = mutableListOf<AgentNotification>()
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { bb.notifications.toList(received) }
        runCurrent()
        bb.runSource("g", "master", BlackboardSource("good", "good") { 1 })
        bb.runSource("g", "master", BlackboardSource<Int>("bad", "bad") { throw IllegalStateException("x") })
        bb.runSource("g", "master", BlackboardSource("slow", "slow") { delay(20_000); 1 })
        advanceUntilIdle()
        collector.cancel()
        assertEquals(3, received.size)
        assertFalse(received[0].isError)
        assertTrue(received[0].message.contains("good"))
        assertTrue(received[1].isError)
        assertTrue(received[2].isError)
    }

    // -----------------------------------------------------------------------------------------
    // Heuristics in AgentMemoryStore
    // -----------------------------------------------------------------------------------------

    @Test
    fun heuristicsAreAddedRemovedAndPersistedAtomically() {
        val pointer = InMemoryAccountPointer()
        val s = store(pointer)
        val h = s.addHeuristic("artist", "  Prefers\u0000 Dua\nLipa  ", 123L)
        assertNotNull(h)
        assertEquals("Prefers Dua Lipa", h!!.rule)
        assertEquals("artist", h.domain)
        assertEquals(123L, h.timestampMs)
        assertNull(s.addHeuristic("x", "\u0001\u0002"))
        assertEquals("general", s.addHeuristic("", "likes lofi")!!.domain)

        // Reload from disk through a fresh store instance.
        val reloaded = AgentMemoryStore(File(tmp.root, "agent_memory"), pointer).loadActive()
        assertEquals(2, reloaded.heuristics.size)
        assertTrue(File(tmp.root, "agent_memory").listFiles()!!.none { it.name.endsWith(".tmp") })

        assertTrue(s.removeHeuristic(h.id))
        assertFalse(s.removeHeuristic(h.id))
        assertEquals(1, s.loadActive().heuristics.size)
    }

    @Test
    fun heuristicsRespectCountAndLengthCaps() {
        val s = store()
        val long = s.addHeuristic("mood", "a".repeat(500))!!
        assertEquals(200, long.rule.length)
        for (i in 1..120) s.addHeuristic("d", "rule " + i)
        val list = s.loadActive().heuristics
        assertEquals(100, list.size)
        assertEquals("rule 120", list.last().rule)
        assertFalse(list.any { it.id == long.id })
    }

    @Test
    fun legacyMemoryJsonWithoutHeuristicsDeserializes() {
        val legacy = "{\"profile\":{\"accountId\":\"guest\",\"displayName\":\"Guest\"},\"favoriteArtists\":[\"Dua Lipa\"]}"
        val parsed = Json.decodeFromString(AgentLongTermMemory.serializer(), legacy)
        assertTrue(parsed.heuristics.isEmpty())
        assertEquals(listOf("Dua Lipa"), parsed.favoriteArtists)

        val dir = File(tmp.root, "agent_memory").apply { mkdirs() }
        File(dir, "guest.json").writeText(legacy)
        assertEquals("Guest", store().loadActive().displayName)
    }

    @Test
    fun heuristicsAreScopedPerAccount() {
        val s = store()
        s.addHeuristic("artist", "guest rule")
        s.connectAccount("Ana", "ana")
        // A brand-new account inherits the guest's learned taste, like favoriteArtists.
        assertEquals(listOf("guest rule"), s.loadActive().heuristics.map { it.rule })
        s.addHeuristic("artist", "ana rule")
        s.switchAccount("guest")
        assertEquals(listOf("guest rule"), s.loadActive().heuristics.map { it.rule })
        s.connectAccount("Ben", "ben")
        assertEquals(listOf("guest rule"), s.loadActive().heuristics.map { it.rule })
        s.switchAccount("ana")
        assertEquals(listOf("guest rule", "ana rule"), s.loadActive().heuristics.map { it.rule })
    }

    // -----------------------------------------------------------------------------------------
    // Cognitive routing
    // -----------------------------------------------------------------------------------------

    private class FakeSources(
        val youtube: List<Track> = emptyList(),
        val offline: List<Track> = emptyList(),
        val vault: List<Track> = emptyList(),
        val local: List<Track> = emptyList(),
        val failYouTube: Boolean = false,
        val slowYouTubeMs: Long = 0L,
        val onCall: ((String) -> Unit)? = null
    ) : AgentMusicSources {
        val calls = mutableListOf<String>()
        private fun called(name: String) {
            synchronized(calls) { calls += name }
            onCall?.invoke(name)
        }
        override suspend fun searchYouTube(query: String): List<Track> {
            called("youtube")
            if (slowYouTubeMs > 0) delay(slowYouTubeMs)
            if (failYouTube) throw IllegalStateException("quota")
            return youtube
        }
        override suspend fun offlineTracks(): List<Track> { called("offline"); return offline }
        override suspend fun vaultTracks(): List<Track> { called("vault"); return vault }
        override suspend fun localTopHits(region: DeviceRegion): List<Track> { called("local"); return local }
    }

    private fun orchestrator(s: AgentMemoryStore, src: AgentMusicSources, bb: AgentBlackboard = AgentBlackboard()) =
        VibeAgentOrchestrator(VibeAgentEngine(s, src, { albania }), s, src, { albania }, bb)

    @Test
    fun routingTiersMatchIntentSpec() {
        val o = orchestrator(store(), FakeSources())
        listOf(AgentIntent.GREETING, AgentIntent.HELP, AgentIntent.SET_NAME, AgentIntent.OFFLINE).forEach {
            assertEquals(AgentRoutingTier.FAST, o.tierFor(it))
        }
        listOf(AgentIntent.RECOMMEND, AgentIntent.VAULT_MIX, AgentIntent.SEARCH, AgentIntent.LOCAL_HITS).forEach {
            assertEquals(AgentRoutingTier.REASONING, o.tierFor(it))
        }
    }

    @Test
    fun fastIntentsNeverTouchMusicSources() = runTest {
        val s = store()
        val src = FakeSources(offline = listOf(offlineTrack("a.mp3", "Local Song", "Me")))
        val o = orchestrator(s, src)
        assertEquals(AgentIntent.GREETING, o.respond("hello").intent)
        assertEquals(AgentIntent.HELP, o.respond("help").intent)
        assertEquals(AgentIntent.SET_NAME, o.respond("my name is Ana").intent)
        val off = o.respond("show my offline downloads")
        assertEquals(AgentIntent.OFFLINE, off.intent)
        assertEquals(1, off.tracks.size)
        assertEquals(AgentRoutingTier.FAST, o.lastTrace!!.tier)
        assertFalse(src.calls.contains("youtube"))
        assertFalse(src.calls.contains("vault"))
        assertFalse(src.calls.contains("local"))
        assertTrue(o.blackboard.state.value.artifacts.isEmpty())
    }

    @Test
    fun reasoningSearchFetchesAllSourcesInParallelAndWritesArtifacts() = runTest {
        val s = store()
        val src = FakeSources(
            youtube = listOf(yt("aaaaaaaaaaa", "Levitating", "Dua Lipa")),
            offline = listOf(offlineTrack("lev.mp3", "Levitating acoustic", "Dua Lipa")),
            vault = listOf(yt("bbbbbbbbbbb", "Levitating live", "Dua Lipa")),
            local = listOf(yt("ccccccccccc", "Levitating remix", "Someone"))
        )
        val bb = AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler))
        val o = orchestrator(s, src, bb)
        val reply = o.respond("play Levitating")
        assertEquals(AgentIntent.SEARCH, reply.intent)
        assertEquals(AgentRoutingTier.REASONING, o.lastTrace!!.tier)
        assertEquals(setOf("youtube", "offline", "vault", "local"), src.calls.toSet())
        assertEquals(4, reply.tracks.size)
        assertEquals("offline:mp3:lev.mp3", reply.tracks.first().track.id)
        val keys = bb.state.value.artifacts.keys
        assertTrue(keys.containsAll(listOf("master:youtube", "master:offline", "master:vault", "master:local", "master:reply-search")))
        assertTrue(bb.state.value.artifacts["master:youtube"] is BlackboardArtifact.TrackList)
        assertEquals(4, o.lastTrace!!.sourceResults.size)
    }

    @Test
    fun reasoningSurvivesFailingAndTimingOutSources() = runTest {
        val s = store()
        val failing = FakeSources(failYouTube = true, vault = listOf(yt("bbbbbbbbbbb", "Vault Song", "Artist", plays = 3)))
        val o = orchestrator(s, failing, AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler)))
        val mix = o.respond("vault mix")
        assertEquals(AgentIntent.VAULT_MIX, mix.intent)
        assertEquals(listOf("Vault Song"), mix.tracks.map { it.track.title })
        assertTrue(o.lastTrace!!.sourceResults["YouTube"] is BlackboardResult.Error)

        val slow = FakeSources(slowYouTubeMs = 60_000, local = listOf(yt("ccccccccccc", "Hit", "Star")))
        val o2 = orchestrator(store(), slow, AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler)))
        val hits = o2.respond("top hits")
        assertEquals(AgentIntent.LOCAL_HITS, hits.intent)
        assertEquals(listOf("Hit"), hits.tracks.map { it.track.title })
        assertTrue(o2.lastTrace!!.sourceResults["YouTube"] is BlackboardResult.Timeout)
    }

    @Test
    fun learnedHeuristicsRerankRecommendationsAsStructuredData() = runTest {
        val s = store()
        val src = FakeSources(
            youtube = listOf(
                yt("aaaaaaaaaaa", "Song A", "Artist A"),
                yt("bbbbbbbbbbb", "Song B", "Artist B"),
                yt("ccccccccccc", "Song C", "Loud Band")
            )
        )
        s.addHeuristic("artist", "prefers Artist B")
        s.addHeuristic("dislike", "avoid Loud Band")
        val o = orchestrator(s, src, AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler)))
        val reply = o.respond("recommend something")
        assertEquals(AgentIntent.RECOMMEND, reply.intent)
        assertEquals("Artist B", reply.tracks.first().track.artist)
        assertFalse(reply.tracks.any { it.track.artist == "Loud Band" })
    }

    @Test
    fun orchestratorCancellationPropagates() = runTest {
        val s = store()
        val src = FakeSources(slowYouTubeMs = 10_000)
        val o = orchestrator(s, src, AgentBlackboard(dispatcher = StandardTestDispatcher(testScheduler)))
        var cancelled = false
        val job = launch {
            try {
                o.respond("search something")
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            }
        }
        runCurrent()
        job.cancelAndJoin()
        assertTrue(cancelled)
    }

    @Test
    fun realDispatchersPipelineCompletes() = runTest {
        val bb = AgentBlackboard(dispatcher = Dispatchers.Default)
        val results = bb.runPipeline("g", "bg", (1..6).map { i -> BlackboardSource("s" + i, "k" + i) { i } })
        assertTrue(results.all { it is BlackboardResult.Success })
        assertEquals(listOf(1, 2, 3, 4, 5, 6), results.map { (it as BlackboardResult.Success).value })
        assertTrue(bb.state.value.tasks.all { it.state == AgentTaskState.COMPLETED })
        bb.close()
    }
}
