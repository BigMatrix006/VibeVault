package com.vibevault.app.core.onboarding

import com.vibevault.app.core.agent.AgentMemoryStore
import com.vibevault.app.core.agent.InMemoryAccountPointer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OnboardingManagerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun memoryStore() = AgentMemoryStore(tmp.newFolder("agent_memory"), InMemoryAccountPointer())

    @Test
    fun firstLaunchShowsOnboardingAndCompletionPersists() {
        val store = InMemoryOnboardingStore()
        val manager = OnboardingManager(store)
        assertTrue(manager.shouldShowOnboarding())
        assertFalse(manager.loadProfile().completed)

        val saved = manager.completeOnboarding(
            OnboardingProfile(displayName = "  Nikson ", favoriteGenres = listOf("Pop", "pop"), preferredMoods = listOf("Focus"))
        )
        assertTrue(saved.completed)
        assertEquals("Nikson", saved.displayName)
        assertEquals(listOf("Pop"), saved.favoriteGenres)
        assertFalse(manager.shouldShowOnboarding())

        // A fresh manager over the same store (app restart) still sees completion.
        val restarted = OnboardingManager(store)
        assertFalse(restarted.shouldShowOnboarding())
        assertEquals(saved, restarted.loadProfile())
    }

    @Test
    fun resetOnboardingAllowsReplay() {
        val manager = OnboardingManager(InMemoryOnboardingStore())
        manager.completeOnboarding(OnboardingManager.admiraGiftProfile())
        assertFalse(manager.shouldShowOnboarding())
        manager.resetOnboarding()
        assertTrue(manager.shouldShowOnboarding())
        assertEquals(OnboardingProfile(), manager.loadProfile())
    }

    @Test
    fun admiraNameIsDetectedCaseInsensitivelyWithWarmGreetingAndCuratedQueries() {
        val manager = OnboardingManager(InMemoryOnboardingStore())
        for (typed in listOf("Admira", "admira", "ADMIRA", "  Admira  ")) {
            val profile = OnboardingProfile(displayName = typed)
            assertTrue(typed, OnboardingManager.isAdmiraEdition(profile))
            val greeting = manager.buildWelcomeGreeting(profile)
            assertTrue(greeting.isAdmiraEdition)
            assertEquals("Welcome to Admira's Vault", greeting.title)
            assertTrue(greeting.message.contains("Admira"))
            assertTrue(greeting.message.contains("love"))
            assertEquals(OnboardingManager.ADMIRA_STARTER_QUERIES, greeting.starterQueries)
        }
        val queries = OnboardingManager.ADMIRA_STARTER_QUERIES.joinToString(" | ").lowercase()
        assertTrue(queries.contains("emotional pop"))
        assertTrue(queries.contains("acoustic chill"))
        assertTrue(queries.contains("tirana"))
        assertTrue(queries.contains("feel good"))
    }

    @Test
    fun admiraGiftModeUnlocksEditionEvenWithoutName() {
        val manager = OnboardingManager(InMemoryOnboardingStore())
        val saved = manager.completeOnboarding(OnboardingProfile(isAdmiraEdition = true))
        assertTrue(saved.isAdmiraEdition)
        assertEquals("Admira", saved.displayName)
        assertTrue(manager.buildWelcomeGreeting(saved).isAdmiraEdition)
    }

    @Test
    fun generalUserGetsNameAndTasteGreetingWithStarterQueries() {
        val manager = OnboardingManager(InMemoryOnboardingStore())
        val profile = OnboardingProfile(
            displayName = "Nikson",
            favoriteGenres = listOf("Hip-Hop", "Chill / Lo-Fi"),
            preferredMoods = listOf("Late Night")
        )
        assertFalse(OnboardingManager.isAdmiraEdition(profile))
        val greeting = manager.buildWelcomeGreeting(profile)
        assertFalse(greeting.isAdmiraEdition)
        assertEquals("Welcome to VibeVault, Nikson", greeting.title)
        assertTrue(greeting.message.contains("Hip-Hop"))
        assertTrue(greeting.message.contains("Late Night"))
        assertTrue(greeting.starterQueries.isNotEmpty())
        assertTrue(greeting.starterQueries.any { it.contains("Hip-Hop") && it.contains("late night") })
        assertTrue(greeting.starterQueries.any { it.contains("lofi") })
        assertTrue(greeting.primaryQuery.isNotBlank())
    }

    @Test
    fun skippedOnboardingFallsBackSafely() {
        val manager = OnboardingManager(InMemoryOnboardingStore())
        val saved = manager.skipOnboarding()
        assertTrue(saved.completed)
        assertFalse(manager.shouldShowOnboarding())
        val greeting = manager.buildWelcomeGreeting(saved)
        assertEquals("Welcome to VibeVault", greeting.title)
        assertFalse(greeting.isAdmiraEdition)
        assertEquals(listOf(OnboardingManager.FALLBACK_QUERY), greeting.starterQueries)
        assertEquals(OnboardingManager.FALLBACK_QUERY, greeting.primaryQuery)
    }

    @Test
    fun seedAgentMemoryStoresTasteNameAndAdmiraFact() {
        val manager = OnboardingManager(InMemoryOnboardingStore())
        val store = memoryStore()
        val saved = manager.completeOnboarding(
            OnboardingProfile(displayName = "Admira", preferredMoods = listOf("Relax"), favoriteGenres = listOf("Pop"))
        )
        val memory = manager.seedAgentMemory(saved, store)
        assertEquals("Admira", memory.displayName)
        assertTrue(memory.favoriteMoods.contains("Relax"))
        assertEquals(OnboardingManager.ADMIRA_STARTER_QUERIES.first(), memory.recentQueries.first())
        assertTrue(memory.rememberedFacts.contains(OnboardingManager.ADMIRA_EDITION_FACT))
        assertTrue(memory.rememberedFacts.any { it.startsWith("Favorite genres: Pop") })
        // Persisted to disk-backed store.
        assertEquals(memory, store.loadActive())

        // Seeding twice does not duplicate facts.
        val again = manager.seedAgentMemory(saved, store)
        assertEquals(memory.rememberedFacts.size, again.rememberedFacts.size)
    }

    @Test
    fun replayReseedReplacesOnboardingFactsAndClearsAdmiraFactWhenSwitchedOff() {
        val manager = OnboardingManager(InMemoryOnboardingStore())
        val store = memoryStore()
        val admira = manager.completeOnboarding(
            OnboardingProfile(displayName = "Admira", preferredMoods = listOf("Relax"), favoriteGenres = listOf("Pop"))
        )
        val first = manager.seedAgentMemory(admira, store)
        assertTrue(first.rememberedFacts.contains(OnboardingManager.ADMIRA_EDITION_FACT))

        // Unrelated agent facts must survive a re-seed.
        store.updateActive { it.copy(rememberedFacts = it.rememberedFacts + "Likes acoustic covers") }

        manager.resetOnboarding()
        val replayed = manager.completeOnboarding(
            OnboardingProfile(displayName = "Nikson", preferredMoods = listOf("Focus"), favoriteGenres = listOf("Electronic"))
        )
        val second = manager.seedAgentMemory(replayed, store)
        val facts = second.rememberedFacts
        assertFalse(facts.contains(OnboardingManager.ADMIRA_EDITION_FACT))
        assertEquals(1, facts.count { it.startsWith(OnboardingManager.FACT_PREFIX_NAME) })
        assertEquals(1, facts.count { it.startsWith(OnboardingManager.FACT_PREFIX_GENRES) })
        assertEquals(1, facts.count { it.startsWith(OnboardingManager.FACT_PREFIX_MOODS) })
        assertTrue(facts.contains("Listener's name: Nikson"))
        assertFalse(facts.any { it.contains("Admira") })
        assertFalse(facts.any { it == "Favorite genres: Pop" || it == "Preferred moods: Relax" })
        assertTrue(facts.contains("Likes acoustic covers"))

        // Re-seeding the same replay again stays idempotent.
        val third = manager.seedAgentMemory(replayed, store)
        assertEquals(facts, third.rememberedFacts)
    }

    @Test
    fun seedAgentMemoryForSkippedProfileKeepsGuestAndAddsFallbackQuery() {
        val manager = OnboardingManager(InMemoryOnboardingStore())
        val store = memoryStore()
        val memory = manager.seedAgentMemory(manager.skipOnboarding(), store)
        assertEquals("Guest", memory.displayName)
        assertTrue(memory.recentQueries.contains(OnboardingManager.FALLBACK_QUERY))
    }

    @Test
    fun optionListsMatchRareMaterialsChips() {
        assertEquals(9, OnboardingManager.GENRE_OPTIONS.size)
        assertTrue(OnboardingManager.GENRE_OPTIONS.contains("Balkan / Local Hits"))
        assertEquals(6, OnboardingManager.MOOD_OPTIONS.size)
        assertTrue(OnboardingManager.MOOD_OPTIONS.contains("Late Night"))
    }
}
