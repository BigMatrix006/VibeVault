package com.vibevault.app.ui.subscription

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vibevault.app.BuildConfig
import com.vibevault.app.core.entitlement.EntitlementManager
import com.vibevault.app.core.entitlement.EntitlementState
import com.vibevault.app.core.entitlement.QaTierOverride
import com.vibevault.app.core.entitlement.SubscriptionTier
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors

/** Official YouTube Premium page — the compliant destination for YouTube offline playback. */
const val YOUTUBE_PREMIUM_URL: String = "https://www.youtube.com/premium"

/** Opens the official YouTube Premium page in the browser / YouTube app. Returns false if nothing can handle it. */
fun openYouTubePremium(context: Context): Boolean = try {
    context.startActivity(
        Intent(Intent.ACTION_VIEW, YOUTUBE_PREMIUM_URL.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
} catch (_: ActivityNotFoundException) {
    false
}

private data class ProFeature(
    val icon: ImageVector,
    val title: String,
    val subtitle: String
)

private val PRO_FEATURES = listOf(
    ProFeature(Icons.Default.CloudDownload, "Unlimited Offline Personal Vault", "Import and download your own MP3 / MP4"),
    ProFeature(Icons.Default.HighQuality, "Video Enhancement v2", "AGSL sharpening, filmic HDR, adaptive light"),
    ProFeature(Icons.Default.GraphicEq, "Audio Enhancement & EQ", "Bass boost, clarity, and night mode"),
    ProFeature(Icons.Default.SmartToy, "AI Agent Pro", "Deeper personal memory and smart mixes"),
    ProFeature(Icons.Default.WorkspacePremium, "YouTube Premium (sold separately)", "Official offline playback, only inside YouTube")
)

private data class QaOption(val override: QaTierOverride, val label: String)

private val QA_OPTIONS = listOf(
    QaOption(QaTierOverride.SIMULATE_ADMIN, "Admin"),
    QaOption(QaTierOverride.SIMULATE_SUBSCRIBED, "Subscribed"),
    QaOption(QaTierOverride.SIMULATE_FREE, "Free")
)

/**
 * Rare Materials VibeVault Pro sheet: Black Onyx surface, Brushed Platinum hairlines,
 * Smoked Glass cards, Mother-of-Pearl titles and badges.
 *
 * @param state current entitlement state (from [EntitlementManager.state]).
 * @param onSelectQaOverride called when the owner taps a QA preview pill.
 * @param onClearQaOverride called when the owner taps "Reset to real account".
 * @param onOpenYouTubePremium called by the partner button; defaults to opening [YOUTUBE_PREMIUM_URL].
 * @param isDebugBuild the QA tier preview switcher is shown only on debug builds.
 * @param billingStatusMessage status line from Google Play Billing (connection, product availability, purchase state).
 * @param onSubscribePro launches the Google Play Billing purchase flow for VibeVault Pro.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VibeVaultProSheet(
    state: EntitlementState,
    onDismiss: () -> Unit,
    onSelectQaOverride: (QaTierOverride) -> Unit,
    onClearQaOverride: () -> Unit,
    onOpenYouTubePremium: (() -> Unit)? = null,
    isDebugBuild: Boolean = BuildConfig.DEBUG,
    billingStatusMessage: String? = null,
    onSubscribePro: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val openPremium: () -> Unit = onOpenYouTubePremium ?: { openYouTubePremium(context) }
    val showQaSwitcher = isDebugBuild

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = VibeColors.OnyxDeep,
        contentColor = VibeColors.PlatinumBright
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: pearl diamond + mother-of-pearl title + close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(VibeColors.SmokedGlass)
                        .border(0.8.dp, VibeBrushes.brushedPlatinumBorder(0.6f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Diamond,
                        contentDescription = null,
                        tint = VibeColors.PearlWarm,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "VibeVault Pro",
                    style = MaterialTheme.typography.titleLarge.copy(
                        brush = VibeBrushes.motherOfPearlTextBrush,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(VibeColors.SmokedGlass.copy(alpha = 0.9f))
                        .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.45f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close VibeVault Pro", tint = VibeColors.PlatinumBright)
                }
            }

            // Current status badge
            StatusBadge(state)

            // VibeVault Pro card (honest copy: VibeVault Pro is separate from YouTube Premium)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                VibeColors.SmokedGlass,
                                VibeColors.OnyxMid,
                                VibeColors.SmokedGlass.copy(alpha = 0.92f)
                            )
                        )
                    )
                    .border(1.dp, VibeBrushes.motherOfPearlInlay(0.55f), RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = VibeColors.PearlWarm,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "VibeVault Pro",
                        style = MaterialTheme.typography.titleMedium.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "Watch online free forever. VibeVault Pro unlocks your personal Offline Vault, Video Enhancement v2, and Audio EQ. YouTube Premium is a separate subscription sold by YouTube.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = VibeColors.PlatinumMid
                )
            }

            // Feature matrix
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(VibeColors.SmokedGlass.copy(alpha = 0.72f))
                    .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.38f), RoundedCornerShape(18.dp))
                    .padding(vertical = 6.dp)
            ) {
                PRO_FEATURES.forEach { feature ->
                    FeatureRow(feature = feature, unlocked = state.isPro)
                }
            }

            // Primary action — VibeVault Pro via Google Play Billing.
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSubscribePro?.invoke()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .border(1.dp, VibeBrushes.motherOfPearlInlay(0.7f), RoundedCornerShape(25.dp)),
                shape = RoundedCornerShape(25.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VibeColors.OnyxMid,
                    contentColor = VibeColors.PearlWarm
                )
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    tint = VibeColors.PearlWarm,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when (state.effectiveTier) {
                        SubscriptionTier.FREE -> "Get VibeVault Pro"
                        SubscriptionTier.PRO_BUNDLE -> "VibeVault Pro • Active"
                        SubscriptionTier.ADMIN_FREE -> "Admin Free • All Access Unlocked"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!billingStatusMessage.isNullOrBlank() && state.effectiveTier == SubscriptionTier.FREE) {
                Text(
                    text = billingStatusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = VibeColors.PlatinumMid,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Separate, neutral link to YouTube Premium (not a VibeVault checkout).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(0.8.dp, VibeBrushes.brushedPlatinumBorder(0.45f), RoundedCornerShape(22.dp))
                    .clickable(role = Role.Button) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        openPremium()
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = VibeColors.PlatinumBright,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Open YouTube Premium",
                        style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.platinumTextBrush),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = "YouTube videos play offline only through official YouTube Premium, where available. VibeVault never downloads YouTube streams.",
                style = MaterialTheme.typography.labelSmall,
                color = VibeColors.PlatinumSlate,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            if (showQaSwitcher) {
                QaPreviewSwitcher(
                    state = state,
                    onSelectQaOverride = { option ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectQaOverride(option)
                    },
                    onClearQaOverride = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClearQaOverride()
                    }
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(state: EntitlementState) {
    val icon = when (state.effectiveTier) {
        SubscriptionTier.ADMIN_FREE -> Icons.Default.Diamond
        SubscriptionTier.PRO_BUNDLE -> Icons.Default.WorkspacePremium
        SubscriptionTier.FREE -> Icons.Default.Lock
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(VibeColors.SmokedGlass.copy(alpha = 0.9f))
            .border(0.8.dp, VibeBrushes.motherOfPearlInlay(0.55f), RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = VibeColors.PearlWarm, modifier = Modifier.size(16.dp))
        Text(
            text = state.badgeLabel,
            style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
            maxLines = 1,
            modifier = Modifier.weight(1f, fill = false),
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (state.qaOverride != QaTierOverride.NONE) {
            Text(
                text = "QA",
                style = MaterialTheme.typography.labelSmall,
                color = VibeColors.OnyxDeep,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(VibeBrushes.motherOfPearlInlay(0.95f))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
private fun FeatureRow(feature: ProFeature, unlocked: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(VibeColors.OnyxDeep)
                .border(0.7.dp, VibeBrushes.brushedPlatinumBorder(0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(feature.icon, contentDescription = null, tint = VibeColors.PlatinumBright, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = feature.title,
                style = MaterialTheme.typography.titleMedium.copy(brush = VibeBrushes.platinumTextBrush),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = feature.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = VibeColors.PlatinumSlate,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (unlocked) VibeColors.OnyxMid else VibeColors.OnyxDeep)
                .border(
                    0.7.dp,
                    if (unlocked) VibeBrushes.motherOfPearlInlay(0.7f) else VibeBrushes.brushedPlatinumBorder(0.3f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (unlocked) Icons.Default.Check else Icons.Default.Lock,
                contentDescription = if (unlocked) "Included" else "Pro feature",
                tint = if (unlocked) VibeColors.PearlWarm else VibeColors.PlatinumSlate,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun QaPreviewSwitcher(
    state: EntitlementState,
    onSelectQaOverride: (QaTierOverride) -> Unit,
    onClearQaOverride: () -> Unit
) {
    val selected = remember(state) {
        when (state.qaOverride) {
            QaTierOverride.NONE -> when (state.effectiveTier) {
                SubscriptionTier.ADMIN_FREE -> QaTierOverride.SIMULATE_ADMIN
                SubscriptionTier.PRO_BUNDLE -> QaTierOverride.SIMULATE_SUBSCRIBED
                SubscriptionTier.FREE -> QaTierOverride.SIMULATE_FREE
            }
            else -> state.qaOverride
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(VibeColors.SmokedGlass.copy(alpha = 0.72f))
            .border(0.75.dp, VibeBrushes.brushedPlatinumBorder(0.42f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Owner / QA Preview",
            style = MaterialTheme.typography.titleMedium.copy(brush = VibeBrushes.motherOfPearlTextBrush),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "Preview how the player Download button behaves on every tier. Your real account stays unchanged.",
            style = MaterialTheme.typography.bodyMedium,
            color = VibeColors.PlatinumSlate
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QA_OPTIONS.forEach { option ->
                val isSelected = option.override == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (isSelected) VibeColors.OnyxMid else VibeColors.OnyxDeep)
                        .border(
                            if (isSelected) 1.dp else 0.7.dp,
                            if (isSelected) VibeBrushes.motherOfPearlInlay(0.85f) else VibeBrushes.brushedPlatinumBorder(0.35f),
                            RoundedCornerShape(20.dp)
                        )
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelectQaOverride(option.override) }
                        )
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option.label,
                        style = if (isSelected) {
                            MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush)
                        } else {
                            MaterialTheme.typography.labelLarge.copy(color = VibeColors.PlatinumMid)
                        },
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (state.qaOverride != QaTierOverride.NONE) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .border(0.7.dp, VibeBrushes.brushedPlatinumBorder(0.4f), RoundedCornerShape(20.dp))
                    .clickable(role = Role.Button, onClick = onClearQaOverride),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Reset to real account",
                    style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.platinumTextBrush),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
