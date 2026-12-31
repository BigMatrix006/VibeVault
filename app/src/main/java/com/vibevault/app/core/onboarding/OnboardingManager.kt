package com.vibevault.app.core.onboarding

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.vibevault.app.core.agent.AgentLongTermMemory
import com.vibevault.app.core.agent.AgentMemoryStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the VibeVault Agent learned about the listener during the first-launch welcome flow.
 * [isAdmiraEdition] marks the "Admira's Vault" Personalized Edition (gift mode).
 */
data class OnboardingProfile(
    val completed: Boolean = false,
    val displayName: String = "",
    val favoriteGenres: List<String> = emptyList(),
    val preferredMoods: List<String> = emptyList(),
    val isAdmiraEdition: Boolean = false
)

/** Warm, ready-to-render greeting plus the starter YouTube search queries for the first vault. */
data class WelcomeGreeting(
    val title: String,
    val message: String,
    val starterQueries: List<String>,
    val isAdmiraEdition: Boolean
) {
    /** The single query Home should run first; never blank. */
    val primaryQuery: String get() = starterQueries.firstOrNull() ?: OnboardingManager.FALLBACK_QUERY
}

/** Minimal persistence abstraction so [OnboardingManager] is unit-testable on the plain JVM. */
interface OnboardingStore {
    fun read(): OnboardingProfile
    fun write(profile: OnboardingProfile)
    fun clear()
}

@Serializable
private data class StoredOnboardingProfile(
    val completed: Boolean = false,
    val displayName: String = "",
    val favoriteGenres: List<String> = emptyList(),
    val preferredMoods: List<String> = emptyList(),
    val isAdmiraEdition: Boolean = false
)

/** SharedPreferences-backed [OnboardingStore]; survives app closes, restarts and reboots. */
class SharedPreferencesOnboardingStore(context: Context) : OnboardingStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override fun read(): OnboardingProfile {
        val raw = prefs.getString(KEY_PROFILE, null) ?: return OnboardingProfile()
        val stored = runCatching { json.decodeFromString(StoredOnboardingProfile.serializer(), raw) }.getOrNull()
            ?: return OnboardingProfile()
        return OnboardingProfile(
            completed = stored.completed,
            displayName = stored.displayName,
            favoriteGenres = stored.favoriteGenres,
            preferredMoods = stored.preferredMoods,
            isAdmiraEdition = stored.isAdmiraEdition
        )
    }

    override fun write(profile: OnboardingProfile) {
        val stored = StoredOnboardingProfile(
            completed = profile.completed,
            displayName = profile.displayName,
            favoriteGenres = profile.favoriteGenres,
            preferredMoods = profile.preferredMoods,
            isAdmiraEdition = profile.isAdmiraEdition
        )
        prefs.edit { putString(KEY_PROFILE, json.encodeToString(StoredOnboardingProfile.serializer(), stored)) }
    }

    override fun clear() {
        prefs.edit { remove(KEY_PROFILE) }
    }

    companion object {
        const val PREFS_NAME = "vibevault_onboarding"
        const val KEY_PROFILE = "onboarding_profile_json"
    }
}

/** In-memory [OnboardingStore] for JVM tests and previews. */
class InMemoryOnboardingStore(initial: OnboardingProfile = OnboardingProfile()) : OnboardingStore {
    private var value: OnboardingProfile = initial
    override fun read(): OnboardingProfile = value
    override fun write(profile: OnboardingProfile) {
        value = profile
    }
    override fun clear() {
        value = OnboardingProfile()
    }
}

/**
 * First-launch onboarding logic: profile normalization, the warm welcome greeting,
 * starter search queries (including the "Admira's Vault" Personalized Edition), persistence,
 * and seeding of the account-scoped [AgentMemoryStore].
 */
class OnboardingManager(private val store: OnboardingStore) {
    constructor(context: Context) : this(SharedPreferencesOnboardingStore(context))

    fun loadProfile(): OnboardingProfile = store.read()

    /** True on a fresh install (or after [resetOnboarding]) — the overlay should be shown. */
    fun shouldShowOnboarding(): Boolean = !store.read().completed

    /** Normalizes, marks complete and persists the profile; returns the saved profile. */
    fun completeOnboarding(profile: OnboardingProfile): OnboardingProfile {
        val saved = normalize(profile).copy(completed = true)
        store.write(saved)
        return saved
    }

    /** Skip = finish with whatever was entered so far (safe fallback greeting and query). */
    fun skipOnboarding(partial: OnboardingProfile = OnboardingProfile()): OnboardingProfile =
        completeOnboarding(partial)

    /** Clears the saved profile so Nikson can replay onboarding or preview Admira's Vault anytime. */
    fun resetOnboarding() {
        store.clear()
    }

    fun buildWelcomeGreeting(profile: OnboardingProfile): WelcomeGreeting {
        val p = normalize(profile)
        if (isAdmiraEdition(p)) {
            return WelcomeGreeting(
                title = "Welcome to Admira's Vault",
                message = "Admira, this vault was made with love, just for you. " +
                    "Emotional pop, acoustic chill, warm Tirana evenings and feel-good hits are waiting inside. " +
                    "Press play and let the music hold you.",
                starterQueries = ADMIRA_STARTER_QUERIES,
                isAdmiraEdition = true
            )
        }
        val name = p.displayName
        val taste = (p.favoriteGenres + p.preferredMoods)
        val tasteText = when {
            taste.isEmpty() -> "Your vault is ready. Let's discover something you'll love."
            else -> "Your vault is tuned for " + joinHuman(taste.take(4)) + ". Let's find your first sound."
        }
        return WelcomeGreeting(
            title = if (name.isEmpty()) "Welcome to VibeVault" else "Welcome to VibeVault, " + name,
            message = tasteText,
            starterQueries = starterQueriesFor(p),
            isAdmiraEdition = false
        )
    }

    /** Starter YouTube search queries for the first vault; never empty. */
    fun starterQueriesFor(profile: OnboardingProfile): List<String> {
        val p = normalize(profile)
        if (isAdmiraEdition(p)) return ADMIRA_STARTER_QUERIES
        val queries = LinkedHashSet<String>()
        p.favoriteGenres.forEach { genre ->
            val mood = p.preferredMoods.firstOrNull()
            queries += if (mood != null) genreSearchTerm(genre) + " " + moodSearchTerm(mood) + " music"
            else genreSearchTerm(genre) + " music"
        }
        p.preferredMoods.forEach { mood -> queries += moodSearchTerm(mood) + " music" }
        if (queries.isEmpty()) queries += FALLBACK_QUERY
        return queries.toList()
    }

    /**
     * Seeds the active account's long-term agent memory with the onboarding taste:
     * moods, starter queries and remembered facts (genres + Admira's Vault edition).
     * If the active account is the Guest and a name was given, the Guest's display name is personalized.
     */
    fun seedAgentMemory(profile: OnboardingProfile, memoryStore: AgentMemoryStore): AgentLongTermMemory {
        val p = normalize(profile)
        val greeting = buildWelcomeGreeting(p)
        return memoryStore.updateActive { mem ->
            val moods = mergeDistinct(p.preferredMoods, mem.favoriteMoods).take(MAX_SEEDED_MOODS)
            val queries = mergeDistinct(greeting.starterQueries, mem.recentQueries).take(MAX_SEEDED_QUERIES)
            // Replay / re-seed: drop previously seeded onboarding facts (matched by prefix) so a new
            // onboarding run replaces them instead of appending conflicting duplicates.
            val facts = mem.rememberedFacts
                .filterNot { fact -> ONBOARDING_FACT_PREFIXES.any { fact.startsWith(it, ignoreCase = true) } }
                .filterNot { it.equals(ADMIRA_EDITION_FACT, ignoreCase = true) }
                .toMutableList()
            fun addFact(fact: String) {
                if (facts.none { it.equals(fact, ignoreCase = true) }) facts += fact
            }
            if (p.displayName.isNotEmpty()) addFact(FACT_PREFIX_NAME + p.displayName)
            if (p.favoriteGenres.isNotEmpty()) addFact(FACT_PREFIX_GENRES + p.favoriteGenres.joinToString(", "))
            if (p.preferredMoods.isNotEmpty()) addFact(FACT_PREFIX_MOODS + p.preferredMoods.joinToString(", "))
            // The Admira edition fact is only kept while the saved profile is an Admira edition.
            if (greeting.isAdmiraEdition) addFact(ADMIRA_EDITION_FACT)
            val newProfile = if (mem.profile.isGuest && p.displayName.isNotEmpty()) {
                mem.profile.copy(displayName = p.displayName)
            } else mem.profile
            mem.copy(
                profile = newProfile,
                favoriteMoods = moods,
                recentQueries = queries,
                rememberedFacts = facts
            )
        }
    }

    companion object {
        const val ADMIRA_NAME = "Admira"
        const val ADMIRA_EDITION_FACT = "Admira's Vault Personalized Edition is active"
        const val FACT_PREFIX_NAME = "Listener's name: "
        const val FACT_PREFIX_GENRES = "Favorite genres: "
        const val FACT_PREFIX_MOODS = "Preferred moods: "

        /** Prefixes of facts written by [seedAgentMemory]; replaced on every re-seed. */
        val ONBOARDING_FACT_PREFIXES: List<String> = listOf(FACT_PREFIX_NAME, FACT_PREFIX_GENRES, FACT_PREFIX_MOODS)
        const val FALLBACK_QUERY = "trending music hits"

        val GENRE_OPTIONS: List<String> = listOf(
            "Pop", "Hip-Hop", "R&B", "Chill / Lo-Fi", "Afrobeats",
            "Balkan / Local Hits", "Electronic", "Acoustic", "Cinema"
        )
        val MOOD_OPTIONS: List<String> = listOf(
            "Late Night", "Workout", "Focus", "Feel Good", "Road Trip", "Relax"
        )

        val ADMIRA_STARTER_QUERIES: List<String> = listOf(
            "emotional pop songs",
            "acoustic chill songs",
            "Balkan Tirana evening vibes music",
            "feel good hits"
        )

        /** Admira's Vault unlocks when the name is Admira (case-insensitive) or gift mode was chosen. */
        fun isAdmiraEdition(profile: OnboardingProfile): Boolean =
            profile.isAdmiraEdition || profile.displayName.trim().equals(ADMIRA_NAME, ignoreCase = true)

        fun normalize(profile: OnboardingProfile): OnboardingProfile {
            val name = profile.displayName.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH)
            val genres = cleanList(profile.favoriteGenres)
            val moods = cleanList(profile.preferredMoods)
            val admira = profile.isAdmiraEdition || name.equals(ADMIRA_NAME, ignoreCase = true)
            return profile.copy(
                displayName = if (admira && name.isEmpty()) ADMIRA_NAME else name,
                favoriteGenres = genres,
                preferredMoods = moods,
                isAdmiraEdition = admira
            )
        }

        /** Profile pre-filled by the one-tap "Admira's Vault" Gift Mode pill. */
        fun admiraGiftProfile(): OnboardingProfile = OnboardingProfile(
            displayName = ADMIRA_NAME,
            favoriteGenres = listOf("Pop", "Acoustic", "Balkan / Local Hits"),
            preferredMoods = listOf("Feel Good", "Relax"),
            isAdmiraEdition = true
        )

        private const val MAX_NAME_LENGTH = 40
        private const val MAX_SEEDED_MOODS = 15
        private const val MAX_SEEDED_QUERIES = 20

        private fun cleanList(values: List<String>): List<String> =
            values.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

        private fun mergeDistinct(first: List<String>, second: List<String>): List<String> =
            (first + second).map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

        private fun genreSearchTerm(genre: String): String = when (genre.trim().lowercase()) {
            "chill / lo-fi" -> "lofi chill"
            "balkan / local hits" -> "Balkan hits"
            "cinema" -> "cinematic soundtrack"
            "r&b" -> "R&B"
            else -> genre.trim()
        }

        private fun moodSearchTerm(mood: String): String = when (mood.trim().lowercase()) {
            "late night" -> "late night"
            "workout" -> "workout"
            "focus" -> "focus"
            "feel good" -> "feel good"
            "road trip" -> "road trip"
            "relax" -> "relaxing"
            else -> mood.trim().lowercase()
        }

        private fun joinHuman(items: List<String>): String = when (items.size) {
            0 -> ""
            1 -> items[0]
            else -> items.dropLast(1).joinToString(", ") + " and " + items.last()
        }
    }
}
