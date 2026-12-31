package com.vibevault.app.core.entitlement

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.vibevault.app.core.model.Track
import com.vibevault.app.core.model.TrackSource
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The subscription tier that is actually in force for the current session. */
enum class SubscriptionTier {
    /** Online streaming only; offline features are part of the paid bundle. */
    FREE,

    /** Paid single-price co-subscription: VibeVault Pro + YouTube Premium Offline. */
    PRO_BUNDLE,

    /** Owner / administrator account: every feature unlocked at no cost. */
    ADMIN_FREE
}

/** In-app QA switch so the owner can preview every tier live without changing the real account. */
enum class QaTierOverride {
    NONE,
    SIMULATE_FREE,
    SIMULATE_SUBSCRIBED,
    SIMULATE_ADMIN
}

/** What the player Download button is allowed to do for a given track and entitlement. */
enum class DownloadEligibility {
    /** User-owned / licensed / direct-link media may be saved to the Offline Personal Vault. */
    ALLOWED_OFFLINE_DIRECT,

    /**
     * YouTube tracks are never downloaded by VibeVault (YouTube / Play Store policy).
     * Offline YouTube playback is provided by YouTube Premium through the official YouTube app /
     * partner bundle: offer Open in YouTube + the Partner Bundle.
     */
    YOUTUBE_PARTNER_PREMIUM_REQUIRED,

    /** Free plan: offline downloads need the VibeVault Pro bundle. */
    UPGRADE_REQUIRED_FOR_OFFLINE
}

data class EntitlementState(
    val effectiveTier: SubscriptionTier,
    val isAdmin: Boolean,
    val qaOverride: QaTierOverride,
    val canUseOfflineDownloads: Boolean,
    val canUseProEnhancements: Boolean,
    val badgeLabel: String
) {
    val isPro: Boolean get() = effectiveTier != SubscriptionTier.FREE
}

/**
 * Persistence boundary for entitlement flags. Kept as an interface so unit tests can run on the JVM
 * with [InMemoryEntitlementStore]; production uses [SharedPreferencesEntitlementStore].
 * Stores only booleans and an enum name — never passwords, tokens, or API keys.
 */
interface EntitlementStore {
    var adminFlag: Boolean
    var proBundleActive: Boolean
    var qaOverride: QaTierOverride
}

class InMemoryEntitlementStore(
    override var adminFlag: Boolean = false,
    override var proBundleActive: Boolean = false,
    override var qaOverride: QaTierOverride = QaTierOverride.NONE
) : EntitlementStore

class SharedPreferencesEntitlementStore(context: Context) : EntitlementStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override var adminFlag: Boolean
        get() = prefs.getBoolean(KEY_ADMIN, false)
        set(value) {
            prefs.edit { putBoolean(KEY_ADMIN, value) }
        }

    override var proBundleActive: Boolean
        get() = prefs.getBoolean(KEY_PRO_BUNDLE, false)
        set(value) {
            prefs.edit { putBoolean(KEY_PRO_BUNDLE, value) }
        }

    override var qaOverride: QaTierOverride
        get() {
            val raw = prefs.getString(KEY_QA_OVERRIDE, null) ?: return QaTierOverride.NONE
            return QaTierOverride.entries.firstOrNull { it.name == raw } ?: QaTierOverride.NONE
        }
        set(value) {
            prefs.edit { putString(KEY_QA_OVERRIDE, value.name) }
        }

    companion object {
        const val PREFS_NAME = "vibevault_entitlements"
        const val KEY_ADMIN = "admin_free_access"
        const val KEY_PRO_BUNDLE = "pro_bundle_active"
        const val KEY_QA_OVERRIDE = "qa_tier_override"
    }
}

/**
 * Resolves VibeVault Pro entitlements.
 *
 * Admin recognition is secret-free: a normalized match of the connected account's display name or
 * handle against [ADMIN_ACCOUNT_NAMES], or a persisted admin flag set once the owner was recognized.
 * Security note: this is a convenience unlock for the owner's own device/testing, not a server-side
 * authorization check; a real launch should verify admin/subscription status with Play Billing.
 */
class EntitlementManager(private val store: EntitlementStore) {

    private var accountRecognizedAsAdmin: Boolean = false

    private val _state = MutableStateFlow(compute())

    /** Observable entitlement state for Compose (collectAsStateWithLifecycle). */
    val state: StateFlow<EntitlementState> = _state.asStateFlow()

    fun currentState(): EntitlementState = _state.value

    /**
     * Feeds the currently connected account (e.g. the VibeVault Agent account profile).
     * When the name/handle belongs to an owner/admin, the persisted admin flag is set so the
     * unlock survives restarts even if the account is later disconnected.
     */
    fun recognizeAccount(displayName: String?, handle: String? = null) {
        accountRecognizedAsAdmin = isAdminIdentity(displayName) || isAdminIdentity(handle)
        if (accountRecognizedAsAdmin && !store.adminFlag) store.adminFlag = true
        refresh()
    }

    /** Explicitly grants or revokes the persisted admin flag. */
    fun setAdminFlag(enabled: Boolean) {
        store.adminFlag = enabled
        if (!enabled) {
            accountRecognizedAsAdmin = false
            // Never leave a release build trapped in a simulated QA tier once the admin flag is revoked.
            store.qaOverride = QaTierOverride.NONE
        }
        refresh()
    }

    /** Records the purchased Pro bundle state (to be driven by Play Billing once integrated). */
    fun setProBundleActive(active: Boolean) {
        store.proBundleActive = active
        refresh()
    }

    fun setQaOverride(override: QaTierOverride) {
        store.qaOverride = override
        refresh()
    }

    fun clearQaOverride() = setQaOverride(QaTierOverride.NONE)

    val isAdminRecognized: Boolean
        get() = accountRecognizedAsAdmin || store.adminFlag

    private fun refresh() {
        _state.value = compute()
    }

    private fun compute(): EntitlementState = resolve(
        isAdmin = isAdminRecognized,
        proBundleActive = store.proBundleActive,
        qaOverride = store.qaOverride
    )

    companion object {
        val ADMIN_ACCOUNT_NAMES: Set<String> = setOf(
            "Big Matrix",
            "Nikson",
            "Nikson Kodra",
            "Nick G"
        )

        const val BADGE_ADMIN = "ADMIN • ALL ACCESS FREE"
        const val BADGE_PRO = "PRO BUNDLE ACTIVE"
        const val BADGE_FREE = "FREE ONLINE PLAN"

        private val NORMALIZED_ADMIN_NAMES: Set<String> = ADMIN_ACCOUNT_NAMES.map { normalizeIdentity(it) }.toSet()

        /** Lower-cases, strips a leading '@', removes accents, and collapses whitespace/underscores. */
        fun normalizeIdentity(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            val noAccents = Normalizer.normalize(raw, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
            return noAccents
                .trim()
                .removePrefix("@")
                .lowercase(Locale.ROOT)
                .replace(Regex("[\\s_\\-.]+"), " ")
                .trim()
        }

        fun isAdminIdentity(raw: String?): Boolean {
            val normalized = normalizeIdentity(raw)
            if (normalized.isEmpty()) return false
            if (normalized in NORMALIZED_ADMIN_NAMES) return true
            // Handles are often written without spaces (e.g. "@BigMatrix", "nickg").
            val compact = normalized.replace(" ", "")
            return NORMALIZED_ADMIN_NAMES.any { it.replace(" ", "") == compact }
        }

        /** Pure resolution function (no I/O) so the rules are trivially unit-testable. */
        fun resolve(isAdmin: Boolean, proBundleActive: Boolean, qaOverride: QaTierOverride): EntitlementState {
            val tier = when (qaOverride) {
                QaTierOverride.SIMULATE_FREE -> SubscriptionTier.FREE
                QaTierOverride.SIMULATE_SUBSCRIBED -> SubscriptionTier.PRO_BUNDLE
                QaTierOverride.SIMULATE_ADMIN -> SubscriptionTier.ADMIN_FREE
                QaTierOverride.NONE -> when {
                    isAdmin -> SubscriptionTier.ADMIN_FREE
                    proBundleActive -> SubscriptionTier.PRO_BUNDLE
                    else -> SubscriptionTier.FREE
                }
            }
            val pro = tier != SubscriptionTier.FREE
            return EntitlementState(
                effectiveTier = tier,
                isAdmin = isAdmin,
                qaOverride = qaOverride,
                canUseOfflineDownloads = pro,
                canUseProEnhancements = pro,
                badgeLabel = when (tier) {
                    SubscriptionTier.ADMIN_FREE -> BADGE_ADMIN
                    SubscriptionTier.PRO_BUNDLE -> BADGE_PRO
                    SubscriptionTier.FREE -> BADGE_FREE
                }
            )
        }

        /**
         * Decides what the Download action may do. YouTube tracks NEVER get a direct-stream download,
         * on any tier (including Pro and Admin); they route to Open in YouTube / the Partner Bundle.
         */
        fun canDownloadTrack(trackSource: TrackSource, state: EntitlementState): DownloadEligibility = when {
            trackSource == TrackSource.YOUTUBE -> DownloadEligibility.YOUTUBE_PARTNER_PREMIUM_REQUIRED
            state.canUseOfflineDownloads -> DownloadEligibility.ALLOWED_OFFLINE_DIRECT
            else -> DownloadEligibility.UPGRADE_REQUIRED_FOR_OFFLINE
        }

        fun canDownloadTrack(track: Track, state: EntitlementState): DownloadEligibility =
            canDownloadTrack(track.source, state)

        /**
         * Eligibility for importing / downloading a user-owned or licensed direct MP3/MP4 link
         * (the existing Offline Downloads flow, which already rejects YouTube hosts).
         */
        fun canImportOfflineMedia(state: EntitlementState): DownloadEligibility =
            if (state.canUseOfflineDownloads) DownloadEligibility.ALLOWED_OFFLINE_DIRECT
            else DownloadEligibility.UPGRADE_REQUIRED_FOR_OFFLINE

        /**
         * Whether the player should show a Download control for this track.
         * Free users see the Upgrade entry instead; YouTube tracks show the partner/Open in YouTube action
         * for Pro / Admin rather than a download.
         */
        fun playerDownloadAction(track: Track, state: EntitlementState): PlayerDownloadAction =
            when (canDownloadTrack(track, state)) {
                DownloadEligibility.ALLOWED_OFFLINE_DIRECT -> PlayerDownloadAction.ALREADY_OFFLINE
                DownloadEligibility.YOUTUBE_PARTNER_PREMIUM_REQUIRED ->
                    if (state.isPro) PlayerDownloadAction.OPEN_IN_YOUTUBE_PARTNER else PlayerDownloadAction.SHOW_UPGRADE
                DownloadEligibility.UPGRADE_REQUIRED_FOR_OFFLINE -> PlayerDownloadAction.SHOW_UPGRADE
            }
    }
}

/** Player-level Download button presentation derived from [EntitlementManager.playerDownloadAction]. */
enum class PlayerDownloadAction {
    /** Offline file already in the vault. */
    ALREADY_OFFLINE,

    /** Pro / Admin YouTube track: open the VibeVault Pro sheet (Open in YouTube + Partner Bundle). */
    OPEN_IN_YOUTUBE_PARTNER,

    /** Free plan: open the VibeVault Pro sheet to upgrade. */
    SHOW_UPGRADE
}
