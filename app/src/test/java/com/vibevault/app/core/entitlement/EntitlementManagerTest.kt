package com.vibevault.app.core.entitlement

import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementManagerTest {

    private fun track(source: TrackSource, externalId: String = "dQw4w9WgXcQ") = Track(
        id = Track.canonicalId(source, externalId),
        source = source,
        externalId = externalId,
        title = "Track",
        artist = "Artist"
    )

    private fun manager(store: EntitlementStore = InMemoryEntitlementStore()) = EntitlementManager(store)

    // ---------- Admin free access ----------

    @Test
    fun ownerAccountNames_areRecognizedAsAdmin_caseAndHandleInsensitive() {
        listOf("Big Matrix", "Nikson", "Nikson Kodra", "Nick G").forEach { name ->
            assertTrue(name, EntitlementManager.isAdminIdentity(name))
        }
        assertTrue(EntitlementManager.isAdminIdentity("  big   matrix "))
        assertTrue(EntitlementManager.isAdminIdentity("NIKSON KODRA"))
        assertTrue(EntitlementManager.isAdminIdentity("@nick_g"))
        assertTrue(EntitlementManager.isAdminIdentity("Nikson-Kodra"))
    }

    @Test
    fun nonOwnerAccounts_areNotAdmin() {
        listOf(null, "", "Guest", "Admira", "Niksonova", "Administrator", "Admin", "admin", "Matrix", "Big").forEach { name ->
            assertFalse(name ?: "null", EntitlementManager.isAdminIdentity(name))
        }
    }

    @Test
    fun niksonAndBigMatrix_getAdminFreeAccessToEverything() {
        listOf("Nikson", "Nikson Kodra", "Big Matrix", "Nick G").forEach { name ->
            val m = manager()
            m.recognizeAccount(name)
            val s = m.currentState()
            assertEquals(name, SubscriptionTier.ADMIN_FREE, s.effectiveTier)
            assertTrue(s.isAdmin)
            assertTrue(s.canUseOfflineDownloads)
            assertTrue(s.canUseProEnhancements)
            assertEquals(EntitlementManager.BADGE_ADMIN, s.badgeLabel)
        }
    }

    @Test
    fun adminHandle_isRecognized() {
        val m = manager()
        m.recognizeAccount(displayName = "Guest", handle = "@BigMatrix")
        assertEquals(SubscriptionTier.ADMIN_FREE, m.currentState().effectiveTier)
    }

    @Test
    fun recognizedAdmin_isPersistedAcrossManagerInstances() {
        val store = InMemoryEntitlementStore()
        manager(store).recognizeAccount("Nikson Kodra")
        assertTrue(store.adminFlag)
        // Fresh process, account not yet loaded: persisted flag still grants admin.
        val restarted = manager(store)
        assertEquals(SubscriptionTier.ADMIN_FREE, restarted.currentState().effectiveTier)
    }

    @Test
    fun guestAccount_isFreeByDefault() {
        val m = manager()
        m.recognizeAccount("Guest")
        val s = m.currentState()
        assertEquals(SubscriptionTier.FREE, s.effectiveTier)
        assertFalse(s.isAdmin)
        assertFalse(s.canUseOfflineDownloads)
        assertFalse(s.canUseProEnhancements)
        assertEquals(EntitlementManager.BADGE_FREE, s.badgeLabel)
    }

    @Test
    fun purchasedProBundle_unlocksProForRegularUser() {
        val m = manager()
        m.recognizeAccount("Admira")
        m.setProBundleActive(true)
        val s = m.currentState()
        assertEquals(SubscriptionTier.PRO_BUNDLE, s.effectiveTier)
        assertTrue(s.canUseOfflineDownloads)
        assertEquals(EntitlementManager.BADGE_PRO, s.badgeLabel)
    }

    @Test
    fun adminFlag_canBeRevoked() {
        val m = manager()
        m.recognizeAccount("Nikson")
        m.setQaOverride(QaTierOverride.SIMULATE_SUBSCRIBED)
        m.setAdminFlag(false)
        assertEquals(QaTierOverride.NONE, m.currentState().qaOverride)
        assertEquals(SubscriptionTier.FREE, m.currentState().effectiveTier)
    }

    // ---------- Download gating ----------

    @Test
    fun offlineImport_freeLocked_subscribedAndAdminUnlocked() {
        val free = EntitlementManager.resolve(isAdmin = false, proBundleActive = false, qaOverride = QaTierOverride.NONE)
        val pro = EntitlementManager.resolve(isAdmin = false, proBundleActive = true, qaOverride = QaTierOverride.NONE)
        val admin = EntitlementManager.resolve(isAdmin = true, proBundleActive = false, qaOverride = QaTierOverride.NONE)

        assertEquals(DownloadEligibility.UPGRADE_REQUIRED_FOR_OFFLINE, EntitlementManager.canImportOfflineMedia(free))
        assertEquals(DownloadEligibility.ALLOWED_OFFLINE_DIRECT, EntitlementManager.canImportOfflineMedia(pro))
        assertEquals(DownloadEligibility.ALLOWED_OFFLINE_DIRECT, EntitlementManager.canImportOfflineMedia(admin))

        listOf(TrackSource.OFFLINE_AUDIO, TrackSource.OFFLINE_VIDEO).forEach { src ->
            assertEquals(DownloadEligibility.UPGRADE_REQUIRED_FOR_OFFLINE, EntitlementManager.canDownloadTrack(src, free))
            assertEquals(DownloadEligibility.ALLOWED_OFFLINE_DIRECT, EntitlementManager.canDownloadTrack(src, pro))
            assertEquals(DownloadEligibility.ALLOWED_OFFLINE_DIRECT, EntitlementManager.canDownloadTrack(src, admin))
        }
    }

    @Test
    fun playerDownloadAction_reflectsTierAndSource() {
        val free = EntitlementManager.resolve(false, false, QaTierOverride.NONE)
        val pro = EntitlementManager.resolve(false, true, QaTierOverride.NONE)
        val admin = EntitlementManager.resolve(true, false, QaTierOverride.NONE)
        val yt = track(TrackSource.YOUTUBE)
        val mp3 = track(TrackSource.OFFLINE_AUDIO, "/files/offline_media/a.mp3")

        assertEquals(PlayerDownloadAction.SHOW_UPGRADE, EntitlementManager.playerDownloadAction(yt, free))
        assertEquals(PlayerDownloadAction.OPEN_IN_YOUTUBE_PARTNER, EntitlementManager.playerDownloadAction(yt, pro))
        assertEquals(PlayerDownloadAction.OPEN_IN_YOUTUBE_PARTNER, EntitlementManager.playerDownloadAction(yt, admin))
        assertEquals(PlayerDownloadAction.SHOW_UPGRADE, EntitlementManager.playerDownloadAction(mp3, free))
        assertEquals(PlayerDownloadAction.ALREADY_OFFLINE, EntitlementManager.playerDownloadAction(mp3, pro))
        assertEquals(PlayerDownloadAction.ALREADY_OFFLINE, EntitlementManager.playerDownloadAction(mp3, admin))
    }

    // ---------- QA override switching ----------

    @Test
    fun qaOverride_simulateFreeLocks_simulateSubscribedUnlocks_noneRestoresAdmin() {
        val m = manager()
        m.recognizeAccount("Big Matrix")
        assertEquals(SubscriptionTier.ADMIN_FREE, m.currentState().effectiveTier)

        m.setQaOverride(QaTierOverride.SIMULATE_FREE)
        var s = m.currentState()
        assertEquals(SubscriptionTier.FREE, s.effectiveTier)
        assertTrue("Admin identity is kept so the QA switcher stays visible", s.isAdmin)
        assertFalse(s.canUseOfflineDownloads)
        assertFalse(s.canUseProEnhancements)
        assertEquals(EntitlementManager.BADGE_FREE, s.badgeLabel)
        assertEquals(DownloadEligibility.UPGRADE_REQUIRED_FOR_OFFLINE, EntitlementManager.canImportOfflineMedia(s))
        assertEquals(PlayerDownloadAction.SHOW_UPGRADE, EntitlementManager.playerDownloadAction(track(TrackSource.YOUTUBE), s))

        m.setQaOverride(QaTierOverride.SIMULATE_SUBSCRIBED)
        s = m.currentState()
        assertEquals(SubscriptionTier.PRO_BUNDLE, s.effectiveTier)
        assertTrue(s.canUseOfflineDownloads)
        assertEquals(EntitlementManager.BADGE_PRO, s.badgeLabel)
        assertEquals(DownloadEligibility.ALLOWED_OFFLINE_DIRECT, EntitlementManager.canImportOfflineMedia(s))
        assertEquals(
            PlayerDownloadAction.OPEN_IN_YOUTUBE_PARTNER,
            EntitlementManager.playerDownloadAction(track(TrackSource.YOUTUBE), s)
        )

        m.setQaOverride(QaTierOverride.SIMULATE_ADMIN)
        assertEquals(SubscriptionTier.ADMIN_FREE, m.currentState().effectiveTier)

        m.setQaOverride(QaTierOverride.NONE)
        s = m.currentState()
        assertEquals(SubscriptionTier.ADMIN_FREE, s.effectiveTier)
        assertTrue(s.canUseOfflineDownloads)
        assertEquals(QaTierOverride.NONE, s.qaOverride)

        m.setQaOverride(QaTierOverride.SIMULATE_FREE)
        m.clearQaOverride()
        assertEquals(SubscriptionTier.ADMIN_FREE, m.currentState().effectiveTier)
    }

    @Test
    fun qaOverride_isPersistedInStore_andObservedViaStateFlow() {
        val store = InMemoryEntitlementStore(adminFlag = true)
        val m = manager(store)
        m.setQaOverride(QaTierOverride.SIMULATE_SUBSCRIBED)
        assertEquals(QaTierOverride.SIMULATE_SUBSCRIBED, store.qaOverride)
        assertEquals(SubscriptionTier.PRO_BUNDLE, m.state.value.effectiveTier)
        assertEquals(SubscriptionTier.PRO_BUNDLE, manager(store).state.value.effectiveTier)
    }

    @Test
    fun qaSimulateAdmin_previewsAdminOnFreeAccount_withoutGrantingAdminIdentity() {
        val s = EntitlementManager.resolve(isAdmin = false, proBundleActive = false, qaOverride = QaTierOverride.SIMULATE_ADMIN)
        assertEquals(SubscriptionTier.ADMIN_FREE, s.effectiveTier)
        assertFalse(s.isAdmin)
    }

    // ---------- YouTube policy compliance ----------

    @Test
    fun youtubeTracks_neverGetDirectDownload_onAnyTierOrOverride() {
        val yt = track(TrackSource.YOUTUBE)
        val states = listOf(false, true).flatMap { admin ->
            listOf(false, true).flatMap { pro ->
                QaTierOverride.entries.map { qa -> EntitlementManager.resolve(admin, pro, qa) }
            }
        }
        assertEquals(16, states.size)
        states.forEach { s ->
            assertEquals(
                "tier=" + s.effectiveTier + " qa=" + s.qaOverride,
                DownloadEligibility.YOUTUBE_PARTNER_PREMIUM_REQUIRED,
                EntitlementManager.canDownloadTrack(yt, s)
            )
            assertEquals(
                DownloadEligibility.YOUTUBE_PARTNER_PREMIUM_REQUIRED,
                EntitlementManager.canDownloadTrack(TrackSource.YOUTUBE, s)
            )
        }
    }

    @Test
    fun entitlementSources_containNoSecretsOrYouTubeStreamDownload() {
        val root = File("src/main").takeIf { it.exists() } ?: File("app/src/main")
        val manager = File(root, "java/com/vibevault/app/core/entitlement/EntitlementManager.kt").readText()
        val sheet = File(root, "java/com/vibevault/app/ui/subscription/VibeVaultProSheet.kt").readText()
        listOf(manager, sheet).forEach { text ->
            assertFalse(Regex("(?i)(password|api[_-]?key|secret|token)\\s*=").containsMatchIn(text))
            assertFalse(text.contains("AIza"))
            assertFalse(text.contains("googlevideo"))
        }
        assertTrue(sheet.contains("YOUTUBE_PREMIUM_URL"))
        // Compliance: never claim a unified VibeVault + YouTube Premium checkout.
        assertFalse(sheet.contains("one checkout, both benefits"))
        assertFalse(sheet.contains("Pro + YouTube Premium Bundle"))
        assertTrue(sheet.contains("Get VibeVault Pro"))
        assertTrue(sheet.contains("Open YouTube Premium"))
        assertTrue(sheet.contains("Owner / QA Preview"))
    }
}
