package com.vibevault.app.core.agent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

// ---------------------------------------------------------------------------------------------
// Contracts (shared with the UI layer: Board tab, orb status badge, notification pill)
// ---------------------------------------------------------------------------------------------

sealed interface BlackboardArtifact {
    val key: String
    val updatedAtMs: Long

    data class TrackList(
        override val key: String,
        val title: String,
        val tracks: List<AgentTrackCard>,
        override val updatedAtMs: Long
    ) : BlackboardArtifact

    data class Note(
        override val key: String,
        val title: String,
        val body: String,
        override val updatedAtMs: Long
    ) : BlackboardArtifact
}

enum class AgentTaskState { RUNNING, COMPLETED, FAILED }

data class AgentTaskStatus(
    val id: String,
    val name: String,
    val state: AgentTaskState,
    val outputKey: String? = null,
    val error: String? = null
)

data class AgentNotification(
    val id: String,
    val message: String,
    val isError: Boolean = false
)

data class AgentBlackboardState(
    val artifacts: Map<String, BlackboardArtifact> = emptyMap(),
    val tasks: List<AgentTaskStatus> = emptyList(),
    val activeTaskCount: Int = 0
)

sealed interface BlackboardResult<out T> {
    data class Success<T>(val value: T) : BlackboardResult<T>
    data class Timeout(val message: String) : BlackboardResult<Nothing>
    data class Error(val message: String, val cause: Throwable? = null) : BlackboardResult<Nothing>
}

/** Governance caps for [AgentBlackboard] (mobile-safe defaults agreed for VibeVault). */
data class AgentBlackboardConfig(
    val maxConcurrentSources: Int = 4,
    val maxRecursionDepth: Int = 2,
    val maxSpawnsPerGoal: Int = 10,
    val sourceTimeoutMs: Long = 15_000L,
    val pipelineTimeoutMs: Long = 30_000L,
    val maxTaskHistory: Int = 20,
    val maxArtifacts: Int = 50,
    val maxArtifactBytes: Int = 64 * 1024,
    val maxTrackedGoals: Int = 64
) {
    init {
        require(maxConcurrentSources >= 1) { "maxConcurrentSources must be >= 1" }
        require(maxRecursionDepth >= 0) { "maxRecursionDepth must be >= 0" }
        require(maxSpawnsPerGoal >= 1) { "maxSpawnsPerGoal must be >= 1" }
        require(sourceTimeoutMs > 0 && pipelineTimeoutMs > 0) { "timeouts must be > 0" }
        require(maxTaskHistory >= 1 && maxArtifacts >= 1 && maxArtifactBytes >= 1) { "caps must be >= 1" }
        require(maxTrackedGoals >= 1) { "maxTrackedGoals must be >= 1" }
    }
}

/** Which governance limit rejected a spawn. */
enum class SpawnRejection { INVALID_GOAL, DEPTH_EXCEEDED, GOAL_SPAWN_LIMIT }

sealed interface SpawnResult {
    val goalId: String
    val depth: Int

    data class Granted(override val goalId: String, override val depth: Int, val remainingForGoal: Int) : SpawnResult
    data class Rejected(override val goalId: String, override val depth: Int, val reason: SpawnRejection) : SpawnResult
}

/** One unit of parallel source work: [name] is shown in task status, [key] is the artifact key it writes. */
data class BlackboardSource<T>(
    val name: String,
    val key: String,
    val fetch: suspend () -> T
)

/**
 * Shared, concurrency-safe blackboard for agent source work.
 *
 * - Parallel source work is capped by a [Semaphore] ([AgentBlackboardConfig.maxConcurrentSources]).
 * - Every source runs under a [SupervisorJob] scope, so one failing source never cancels its siblings.
 * - Spawns are counted per goalId (never globally reset while the goal stays tracked) and recursion
 *   depth is bounded. Idle goal counters are LRU-capped so per-turn UUID goalIds cannot leak memory.
 * - Artifact keys are namespaced as "<agentId>:<key>", so background writers can't clobber another
 *   agent's (or the master agent's) artifacts.
 * - Artifacts are LRU-capped by key count and bounded by size; task history is pruned.
 * - When [externalScope] is provided, [scope] is parented to that scope's [Job], so cancelling the
 *   external scope also cancels blackboard work.
 */
class AgentBlackboard(
    val config: AgentBlackboardConfig = AgentBlackboardConfig(),
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    externalScope: CoroutineScope? = null,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val supervisorJob = SupervisorJob(externalScope?.coroutineContext?.get(Job))

    /** Scope owned by this blackboard; children are isolated from each other by [SupervisorJob]. */
    val scope: CoroutineScope = CoroutineScope(
        (externalScope?.coroutineContext ?: dispatcher) + supervisorJob + dispatcher
    )

    private val semaphore = Semaphore(config.maxConcurrentSources)
    private val mutex = Mutex()

    private val _state = MutableStateFlow(AgentBlackboardState())
    val state: StateFlow<AgentBlackboardState> = _state.asStateFlow()

    private val _notifications = MutableSharedFlow<AgentNotification>(
        extraBufferCapacity = NOTIFICATION_BUFFER,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val notifications: SharedFlow<AgentNotification> = _notifications.asSharedFlow()

    /** Access-ordered map: the eldest entry is the least recently used artifact. Guarded by [mutex]. */
    private val artifacts = LinkedHashMap<String, BlackboardArtifact>(16, 0.75f, true)
    private val tasks = ArrayList<AgentTaskStatus>()
    /** Access-ordered spawn counters: eldest idle goal is evicted when [AgentBlackboardConfig.maxTrackedGoals] is exceeded. */
    private val spawnsByGoal = LinkedHashMap<String, Int>(16, 0.75f, true)
    /** In-progress [runSource] pins so an active goal is never LRU-evicted. Guarded by [mutex]. */
    private val activeRunsByGoal = HashMap<String, Int>()
    private val activeTasks = AtomicInteger(0)
    private val inFlight = AtomicInteger(0)
    private val peakInFlight = AtomicInteger(0)

    /** Highest number of sources that ran concurrently since creation (diagnostics / tests). */
    val peakConcurrentSources: Int get() = peakInFlight.get()

    // -----------------------------------------------------------------------------------------
    // Keys
    // -----------------------------------------------------------------------------------------

    /**
     * Builds the namespaced key "<agentId>:<key>". Both parts are trimmed, stripped of control
     * characters and must be non-empty; neither may contain ':' so the namespace boundary is
     * unambiguous. Returns null for invalid input.
     */
    fun namespacedKey(agentId: String, key: String): String? {
        val agent = sanitizeKeyPart(agentId) ?: return null
        val k = sanitizeKeyPart(key) ?: return null
        return agent + NAMESPACE_SEPARATOR + k
    }

    fun ownerOf(namespacedKey: String): String? =
        namespacedKey.substringBefore(NAMESPACE_SEPARATOR, missingDelimiterValue = "").takeIf { it.isNotEmpty() }

    // -----------------------------------------------------------------------------------------
    // Artifacts
    // -----------------------------------------------------------------------------------------

    /**
     * Writes [artifact] under "<agentId>:<key>". Oversized artifacts are truncated (TrackList drops
     * trailing tracks, Note truncates its body); if they still exceed the byte cap they are rejected.
     * Returns the stored artifact (possibly truncated) or an error.
     */
    suspend fun putArtifact(agentId: String, key: String, artifact: BlackboardArtifact): BlackboardResult<BlackboardArtifact> {
        val nsKey = namespacedKey(agentId, key)
            ?: return BlackboardResult.Error("Invalid agentId or key for blackboard write")
        val bounded = boundArtifact(artifact.withKey(nsKey))
            ?: return BlackboardResult.Error("Artifact " + nsKey + " exceeds " + config.maxArtifactBytes + " bytes")
        mutex.withLock {
            artifacts[nsKey] = bounded
            evictLruLocked()
            publishLocked()
        }
        return BlackboardResult.Success(bounded)
    }

    /** Reads an artifact owned by [agentId]; reading refreshes its LRU position. */
    suspend fun getArtifact(agentId: String, key: String): BlackboardArtifact? {
        val nsKey = namespacedKey(agentId, key) ?: return null
        return mutex.withLock { artifacts[nsKey] }
    }

    /** Reads any namespaced key directly (e.g. the UI Board tab rendering all artifacts). */
    suspend fun getArtifactByNamespacedKey(namespacedKey: String): BlackboardArtifact? =
        mutex.withLock { artifacts[namespacedKey] }

    /** Removes an artifact; only the owning [agentId] namespace can remove it. */
    suspend fun removeArtifact(agentId: String, key: String): Boolean {
        val nsKey = namespacedKey(agentId, key) ?: return false
        return mutex.withLock {
            val removed = artifacts.remove(nsKey) != null
            if (removed) publishLocked()
            removed
        }
    }

    /** Snapshot of all artifacts owned by [agentId]. */
    suspend fun artifactsOf(agentId: String): Map<String, BlackboardArtifact> {
        val agent = sanitizeKeyPart(agentId) ?: return emptyMap()
        return mutex.withLock { artifacts.filterKeys { ownerOf(it) == agent } }
    }

    // -----------------------------------------------------------------------------------------
    // Governance: per-goal spawns + recursion depth
    // -----------------------------------------------------------------------------------------

    /**
     * Requests permission to spawn one unit of work for [goalId] at [depth]. Counters are kept per
     * goal and are never globally reset, so a new prompt can't bypass the cap while earlier
     * background work for the same goal is still running. Idle goals are LRU-evicted once more than
     * [AgentBlackboardConfig.maxTrackedGoals] are tracked.
     */
    suspend fun requestSpawn(goalId: String, depth: Int = 0): SpawnResult =
        requestSpawn(goalId, depth, pin = false)

    private suspend fun requestSpawn(goalId: String, depth: Int, pin: Boolean): SpawnResult {
        val goal = goalId.trim()
        if (goal.isEmpty()) return SpawnResult.Rejected(goalId, depth, SpawnRejection.INVALID_GOAL)
        if (depth < 0 || depth > config.maxRecursionDepth) {
            return SpawnResult.Rejected(goal, depth, SpawnRejection.DEPTH_EXCEEDED)
        }
        return mutex.withLock {
            val used = spawnsByGoal[goal] ?: 0
            if (used >= config.maxSpawnsPerGoal) {
                SpawnResult.Rejected(goal, depth, SpawnRejection.GOAL_SPAWN_LIMIT)
            } else {
                spawnsByGoal[goal] = used + 1
                if (pin) activeRunsByGoal[goal] = (activeRunsByGoal[goal] ?: 0) + 1
                evictIdleGoalsLocked()
                SpawnResult.Granted(goal, depth, config.maxSpawnsPerGoal - used - 1)
            }
        }
    }

    suspend fun spawnsUsed(goalId: String): Int = mutex.withLock { spawnsByGoal[goalId.trim()] ?: 0 }

    /** Number of goalIds whose spawn counters are currently retained. */
    suspend fun trackedGoalCount(): Int = mutex.withLock { spawnsByGoal.size }

    /**
     * Forgets a goal's spawn counter. Refused (returns false) while any source work is still in
     * flight, so the cap can't be reset underneath running background jobs.
     */
    suspend fun forgetGoal(goalId: String): Boolean = mutex.withLock {
        if (inFlight.get() > 0) return@withLock false
        val goal = goalId.trim()
        activeRunsByGoal.remove(goal)
        spawnsByGoal.remove(goal) != null
    }

    // -----------------------------------------------------------------------------------------
    // Execution
    // -----------------------------------------------------------------------------------------

    /**
     * Runs one source fetch under the concurrency semaphore and the per-source timeout.
     * Timeouts map to [BlackboardResult.Timeout]; failures map to [BlackboardResult.Error];
     * cancellation of the caller is always rethrown.
     */
    suspend fun <T> runSource(
        goalId: String,
        agentId: String,
        source: BlackboardSource<T>,
        depth: Int = 0,
        toArtifact: ((T) -> BlackboardArtifact?)? = null
    ): BlackboardResult<T> {
        val spawn = requestSpawn(goalId, depth, pin = true)
        if (spawn is SpawnResult.Rejected) {
            val msg = source.name + " rejected: " + spawn.reason.name
            notify(msg, isError = true)
            return BlackboardResult.Error(msg)
        }
        val pinnedGoal = spawn.goalId
        val taskId = UUID.randomUUID().toString()
        val outputKey = namespacedKey(agentId, source.key)
        try {
            startTask(taskId, source.name)
            var result: BlackboardResult<T>
            try {
                result = semaphore.withPermit {
                    val now = inFlight.incrementAndGet()
                    peakInFlight.updateAndGet { maxOf(it, now) }
                    try {
                        withTimeout(config.sourceTimeoutMs) { BlackboardResult.Success(source.fetch()) }
                    } catch (e: TimeoutCancellationException) {
                        BlackboardResult.Timeout(source.name + " timed out after " + config.sourceTimeoutMs + " ms")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        BlackboardResult.Error(source.name + " failed: " + (e.message ?: e.javaClass.simpleName), e)
                    } finally {
                        inFlight.decrementAndGet()
                    }
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    finishTask(taskId, AgentTaskState.FAILED, outputKey, "cancelled")
                }
                throw e
            }
            if (result is BlackboardResult.Success && toArtifact != null) {
                val artifact = toArtifact(result.value)
                if (artifact != null) {
                    val stored = putArtifact(agentId, source.key, artifact)
                    if (stored is BlackboardResult.Error) result = BlackboardResult.Error(stored.message)
                }
            }
            when (val r = result) {
                is BlackboardResult.Success -> {
                    finishTask(taskId, AgentTaskState.COMPLETED, outputKey, null)
                    notify(source.name + " completed")
                }
                is BlackboardResult.Timeout -> {
                    finishTask(taskId, AgentTaskState.FAILED, outputKey, r.message)
                    notify(r.message, isError = true)
                }
                is BlackboardResult.Error -> {
                    finishTask(taskId, AgentTaskState.FAILED, outputKey, r.message)
                    notify(r.message, isError = true)
                }
            }
            return result
        } finally {
            withContext(NonCancellable) { unpinGoal(pinnedGoal) }
        }
    }

    /**
     * Runs [sources] in parallel under a supervisor scope (a failing source never cancels its
     * siblings) and the pipeline timeout. Each source gets its own per-source timeout, semaphore
     * permit and spawn slot. Results are returned in the same order as [sources]. If the pipeline
     * times out, every source is reported as [BlackboardResult.Timeout].
     */
    suspend fun <T> runPipeline(
        goalId: String,
        agentId: String,
        sources: List<BlackboardSource<T>>,
        depth: Int = 0,
        toArtifact: ((BlackboardSource<T>, T) -> BlackboardArtifact?)? = null
    ): List<BlackboardResult<T>> {
        if (sources.isEmpty()) return emptyList()
        return try {
            withTimeout(config.pipelineTimeoutMs) {
                supervisorScope {
                    sources.map { src ->
                        async {
                            runSource(goalId, agentId, src, depth, toArtifact?.let { f -> { v: T -> f(src, v) } })
                        }
                    }.map { deferred ->
                        try {
                            deferred.await()
                        } catch (e: TimeoutCancellationException) {
                            BlackboardResult.Timeout("Source timed out")
                        } catch (e: CancellationException) {
                            // A cancelled child (not the caller) is reported, never propagated as a sibling failure.
                            if (!isActiveCaller()) throw e
                            BlackboardResult.Error("Source cancelled: " + (e.message ?: "cancelled"), e)
                        } catch (e: Exception) {
                            BlackboardResult.Error("Source failed: " + (e.message ?: e.javaClass.simpleName), e)
                        }
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            val msg = "Pipeline for goal " + goalId + " timed out after " + config.pipelineTimeoutMs + " ms"
            notify(msg, isError = true)
            sources.map { BlackboardResult.Timeout(msg) }
        }
    }

    private suspend fun isActiveCaller(): Boolean = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive ?: true

    /** Cancels all work owned by this blackboard. */
    fun close() {
        supervisorJob.cancel()
    }

    // -----------------------------------------------------------------------------------------
    // Internals
    // -----------------------------------------------------------------------------------------

    private suspend fun startTask(taskId: String, name: String) {
        val active = activeTasks.incrementAndGet()
        mutex.withLock {
            tasks += AgentTaskStatus(taskId, name, AgentTaskState.RUNNING)
            pruneTasksLocked()
            publishLocked(active)
        }
    }

    private suspend fun finishTask(taskId: String, state: AgentTaskState, outputKey: String?, error: String?) {
        val active = activeTasks.updateAndGet { (it - 1).coerceAtLeast(0) }
        mutex.withLock {
            val idx = tasks.indexOfFirst { it.id == taskId }
            if (idx >= 0) tasks[idx] = tasks[idx].copy(state = state, outputKey = outputKey, error = error)
            publishLocked(active)
        }
    }

    private fun notify(message: String, isError: Boolean = false) {
        _notifications.tryEmit(AgentNotification(UUID.randomUUID().toString(), message, isError))
    }

    private fun pruneTasksLocked() {
        while (tasks.size > config.maxTaskHistory) {
            val idx = tasks.indexOfFirst { it.state != AgentTaskState.RUNNING }
            tasks.removeAt(if (idx >= 0) idx else 0)
        }
    }

    private fun evictLruLocked() {
        while (artifacts.size > config.maxArtifacts) {
            val eldest = artifacts.entries.iterator().next().key
            artifacts.remove(eldest)
        }
    }

    /** Drops least-recently-used idle goal counters so unique per-turn goalIds cannot grow without bound. */
    private fun evictIdleGoalsLocked() {
        if (spawnsByGoal.size <= config.maxTrackedGoals) return
        val iterator = spawnsByGoal.entries.iterator()
        while (spawnsByGoal.size > config.maxTrackedGoals && iterator.hasNext()) {
            val goal = iterator.next().key
            if ((activeRunsByGoal[goal] ?: 0) == 0) {
                iterator.remove()
                activeRunsByGoal.remove(goal)
            }
        }
    }

    private suspend fun unpinGoal(goal: String) {
        mutex.withLock {
            val remaining = (activeRunsByGoal[goal] ?: 1) - 1
            if (remaining <= 0) activeRunsByGoal.remove(goal) else activeRunsByGoal[goal] = remaining
            evictIdleGoalsLocked()
        }
    }

    private fun publishLocked(active: Int = activeTasks.get()) {
        _state.value = AgentBlackboardState(
            artifacts = LinkedHashMap(artifacts),
            tasks = tasks.toList(),
            activeTaskCount = active
        )
    }

    private fun BlackboardArtifact.withKey(nsKey: String): BlackboardArtifact = when (this) {
        is BlackboardArtifact.TrackList -> copy(key = nsKey)
        is BlackboardArtifact.Note -> copy(key = nsKey)
    }

    /** Truncates oversized artifacts to fit [AgentBlackboardConfig.maxArtifactBytes]; null if impossible. */
    private fun boundArtifact(artifact: BlackboardArtifact): BlackboardArtifact? {
        val cap = config.maxArtifactBytes
        if (artifactBytes(artifact) <= cap) return artifact
        return when (artifact) {
            is BlackboardArtifact.Note -> {
                val overhead = artifactBytes(artifact.copy(body = ""))
                if (overhead > cap) return null
                var body = artifact.body
                var note = artifact
                while (body.isNotEmpty() && artifactBytes(note) > cap) {
                    val over = artifactBytes(note) - cap
                    body = body.dropLast(maxOf(1, over / 2).coerceAtMost(body.length))
                    note = artifact.copy(body = body)
                }
                note.takeIf { artifactBytes(it) <= cap }
            }
            is BlackboardArtifact.TrackList -> {
                var tracks = artifact.tracks
                var list = artifact
                while (tracks.isNotEmpty() && artifactBytes(list) > cap) {
                    tracks = tracks.dropLast(maxOf(1, tracks.size / 8))
                    list = artifact.copy(tracks = tracks)
                }
                list.takeIf { artifactBytes(it) <= cap }
            }
        }
    }

    companion object {
        const val NOTIFICATION_BUFFER = 32
        const val NAMESPACE_SEPARATOR = ':'
        const val MASTER_AGENT_ID = "master"

        private fun sanitizeKeyPart(raw: String): String? {
            val cleaned = raw.filterNot { it.isISOControl() }.trim()
            if (cleaned.isEmpty() || cleaned.contains(NAMESPACE_SEPARATOR)) return null
            return cleaned.take(120)
        }

        /** Approximate UTF-8 payload size of an artifact (key, title, body / track metadata). */
        fun artifactBytes(artifact: BlackboardArtifact): Int {
            fun bytes(s: String?) = s?.toByteArray(Charsets.UTF_8)?.size ?: 0
            var total = bytes(artifact.key)
            when (artifact) {
                is BlackboardArtifact.Note -> total += bytes(artifact.title) + bytes(artifact.body)
                is BlackboardArtifact.TrackList -> {
                    total += bytes(artifact.title)
                    artifact.tracks.forEach { card ->
                        val t = card.track
                        total += bytes(t.id) + bytes(t.title) + bytes(t.artist) + bytes(t.album) +
                            bytes(t.genre) + bytes(t.artworkUrl) + bytes(t.externalId) + bytes(card.badge) + 16
                    }
                }
            }
            return total
        }
    }
}
