package com.vibevault.app.core.agent

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Serializable
data class AgentMessage(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val trackIds: List<String> = emptyList(),
    val timestampMs: Long = 0L
)

@Serializable
data class AccountProfile(
    val accountId: String,
    val displayName: String,
    val accountHandle: String = ""
) {
    val isGuest: Boolean get() = accountId == AgentMemoryStore.GUEST_ACCOUNT_ID
}

/** Everything the VibeVault Agent remembers about one account, persisted as JSON on disk. */
@Serializable
data class AgentLongTermMemory(
    val profile: AccountProfile,
    val favoriteArtists: List<String> = emptyList(),
    val favoriteMoods: List<String> = emptyList(),
    val recentQueries: List<String> = emptyList(),
    val rememberedFacts: List<String> = emptyList(),
    val lastRecommendedTrackIds: List<String> = emptyList(),
    val messages: List<AgentMessage> = emptyList(),
    val interactionCount: Int = 0
) {
    val accountId: String get() = profile.accountId
    val displayName: String get() = profile.displayName
    val accountHandle: String get() = profile.accountHandle
}

/** Minimal key/value pointer abstraction so the store is testable on the plain JVM. */
interface ActiveAccountPointer {
    fun get(): String?
    fun set(accountId: String)
}

class InMemoryAccountPointer(private var value: String? = null) : ActiveAccountPointer {
    override fun get(): String? = value
    override fun set(accountId: String) {
        value = accountId
    }
}

private class SharedPreferencesAccountPointer(context: Context) : ActiveAccountPointer {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    override fun get(): String? = prefs.getString(KEY_ACTIVE_ACCOUNT, null)
    override fun set(accountId: String) {
        prefs.edit().putString(KEY_ACTIVE_ACCOUNT, accountId).apply()
    }

    companion object {
        const val PREFS_NAME = "vibevault_agent_memory"
        const val KEY_ACTIVE_ACCOUNT = "active_account_id"
    }
}

/**
 * Account-scoped persistent long-term memory for the VibeVault Agent.
 * Each account owns context.filesDir/agent_memory/<sanitizedAccountId>.json (atomic temp + rename),
 * and the active account id is kept in SharedPreferences, so every preference survives app closes,
 * restarts and reboots with zero Room schema changes.
 */
class AgentMemoryStore(
    private val rootDir: File,
    private val pointer: ActiveAccountPointer
) {
    constructor(context: Context) : this(
        File(context.applicationContext.filesDir, MEMORY_DIR),
        SharedPreferencesAccountPointer(context)
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    private val lock = Any()

    fun activeAccountId(): String = synchronized(lock) {
        pointer.get()?.takeIf { it.isNotBlank() } ?: GUEST_ACCOUNT_ID
    }

    fun loadActive(): AgentLongTermMemory = load(activeAccountId())

    fun load(accountId: String): AgentLongTermMemory = synchronized(lock) {
        val file = fileFor(accountId)
        val parsed = if (file.exists()) {
            runCatching { json.decodeFromString(AgentLongTermMemory.serializer(), file.readText()) }.getOrNull()
        } else null
        parsed ?: defaultMemory(accountId)
    }

    fun save(memory: AgentLongTermMemory): AgentLongTermMemory = synchronized(lock) {
        val trimmed = memory.copy(messages = memory.messages.takeLast(MAX_PERSISTED_MESSAGES))
        rootDir.mkdirs()
        val target = fileFor(trimmed.accountId)
        val tmp = File(rootDir, target.name + ".tmp")
        tmp.writeText(json.encodeToString(AgentLongTermMemory.serializer(), trimmed))
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        trimmed
    }

    /** Applies [transform] to the active account's memory and persists the result atomically. */
    fun updateActive(transform: (AgentLongTermMemory) -> AgentLongTermMemory): AgentLongTermMemory =
        synchronized(lock) { save(transform(loadActive())) }

    fun listAccounts(): List<AccountProfile> = synchronized(lock) {
        val files = rootDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty()
        val profiles = files.mapNotNull { f ->
            runCatching { json.decodeFromString(AgentLongTermMemory.serializer(), f.readText()).profile }.getOrNull()
        }.sortedBy { it.displayName.lowercase() }
        if (profiles.none { it.accountId == GUEST_ACCOUNT_ID }) listOf(guestProfile()) + profiles else profiles
    }

    /**
     * Connects (or switches to) an account. The account id is derived from the handle when present,
     * otherwise from the name, so reconnecting the same handle restores the same long-term memory.
     * If this guest later connects, the guest's learned taste is carried into a brand-new account.
     */
    fun connectAccount(displayName: String, handle: String): AgentLongTermMemory = synchronized(lock) {
        val cleanName = displayName.trim().ifEmpty { handle.trim().substringBefore('@') }.ifEmpty { "Guest" }
        val cleanHandle = handle.trim()
        val id = accountIdFor(cleanName, cleanHandle)
        val previous = loadActive()
        val existed = fileFor(id).exists()
        var memory = load(id)
        memory = memory.copy(profile = memory.profile.copy(displayName = cleanName, accountHandle = cleanHandle.ifEmpty { memory.accountHandle }))
        if (!existed && previous.profile.isGuest && id != GUEST_ACCOUNT_ID) {
            memory = memory.copy(
                favoriteArtists = (memory.favoriteArtists + previous.favoriteArtists).distinctBy { it.lowercase() },
                favoriteMoods = (memory.favoriteMoods + previous.favoriteMoods).distinctBy { it.lowercase() },
                rememberedFacts = (memory.rememberedFacts + previous.rememberedFacts).distinct()
            )
        }
        pointer.set(id)
        save(memory)
    }

    fun switchAccount(accountId: String): AgentLongTermMemory = synchronized(lock) {
        pointer.set(accountId)
        load(accountId)
    }

    fun appendMessage(message: AgentMessage): AgentLongTermMemory =
        updateActive { it.copy(messages = (it.messages + message).takeLast(MAX_PERSISTED_MESSAGES)) }

    fun recordArtists(artists: List<String>, weight: Int = 1): AgentLongTermMemory = updateActive { mem ->
        var list = mem.favoriteArtists
        artists.map { cleanArtist(it) }.filter { it.isNotEmpty() && !it.equals("YouTube", true) && !it.equals("Unknown Artist", true) }
            .forEach { artist ->
                repeat(weight.coerceIn(1, 3)) {
                    list = (listOf(artist) + list.filterNot { it.equals(artist, ignoreCase = true) })
                }
            }
        mem.copy(favoriteArtists = list.take(MAX_ARTISTS))
    }

    fun recordMoods(moods: List<String>): AgentLongTermMemory = updateActive { mem ->
        var list = mem.favoriteMoods
        moods.map { it.trim() }.filter { it.isNotEmpty() }.forEach { mood ->
            list = listOf(mood) + list.filterNot { it.equals(mood, ignoreCase = true) }
        }
        mem.copy(favoriteMoods = list.take(MAX_MOODS))
    }

    private fun fileFor(accountId: String): File = File(rootDir, sanitizeAccountId(accountId) + ".json")

    private fun defaultMemory(accountId: String): AgentLongTermMemory =
        if (accountId == GUEST_ACCOUNT_ID) AgentLongTermMemory(profile = guestProfile())
        else AgentLongTermMemory(profile = AccountProfile(accountId, accountId, ""))

    companion object {
        const val MEMORY_DIR = "agent_memory"
        const val GUEST_ACCOUNT_ID = "guest"
        const val MAX_PERSISTED_MESSAGES = 40
        private const val MAX_ARTISTS = 25
        private const val MAX_MOODS = 15

        fun guestProfile() = AccountProfile(GUEST_ACCOUNT_ID, "Guest", "")

        fun sanitizeAccountId(accountId: String): String {
            val cleaned = accountId.trim().lowercase().map { c ->
                if (c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '_') c else '_'
            }.joinToString("").trim('_')
            return cleaned.ifEmpty { GUEST_ACCOUNT_ID }.take(80)
        }

        fun accountIdFor(displayName: String, handle: String): String {
            val basis = handle.trim().ifEmpty { displayName.trim() }
            if (basis.isEmpty() || basis.equals("guest", ignoreCase = true)) return GUEST_ACCOUNT_ID
            return sanitizeAccountId(basis)
        }

        /** "Dua Lipa - Topic" / "DuaLipaVEVO" -> "Dua Lipa". */
        fun cleanArtist(raw: String): String = raw.trim()
            .removeSuffix(" - Topic")
            .replace(Regex("(?i)vevo$"), "")
            .replace(Regex("(?i)\\s*-\\s*topic$"), "")
            .trim()
    }
}
