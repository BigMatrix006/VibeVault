package com.vibevault.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vibevault.app.core.agent.AgentMemoryStore
import com.vibevault.app.core.onboarding.OnboardingManager
import com.vibevault.app.core.onboarding.OnboardingProfile
import com.vibevault.app.core.onboarding.WelcomeGreeting
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors

private const val STEP_COUNT = 3

/**
 * Full-screen Rare Materials first-launch welcome flow (Black Onyx, subtle Emerald glow,
 * Brushed Platinum hairlines, Smoked Glass cards, Mother-of-Pearl typography).
 *
 * Step 1 Welcome & Name (with the one-tap "Admira's Vault" Gift Mode pill),
 * Step 2 Pick Your Vibes (genres), Step 3 Pick Your Moods, then "Enter Your Vault".
 * Skip is available on every step. On finish or skip the profile is saved, the
 * [AgentMemoryStore] is seeded, and [onFinished] receives the saved profile and the
 * starter search query for the first vault.
 *
 * Wiring: render above the app content while `manager.shouldShowOnboarding()` is true.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingOverlay(
    manager: OnboardingManager,
    memoryStore: AgentMemoryStore,
    onFinished: (profile: OnboardingProfile, starterQuery: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var admiraGift by rememberSaveable { mutableStateOf(false) }
    var genres by rememberSaveable { mutableStateOf(listOf<String>()) }
    var moods by rememberSaveable { mutableStateOf(listOf<String>()) }
    var finished by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    fun draftProfile(): OnboardingProfile = OnboardingProfile(
        displayName = name,
        favoriteGenres = genres,
        preferredMoods = moods,
        isAdmiraEdition = admiraGift
    )

    fun finish(skipped: Boolean) {
        if (finished) return
        finished = true
        focusManager.clearFocus()
        val saved = if (skipped) manager.skipOnboarding(draftProfile()) else manager.completeOnboarding(draftProfile())
        manager.seedAgentMemory(saved, memoryStore)
        val greeting: WelcomeGreeting = manager.buildWelcomeGreeting(saved)
        onFinished(saved, greeting.primaryQuery)
    }

    // Step 0: let the system handle back (leave the app) instead of permanently completing onboarding.
    BackHandler(enabled = step > 0) {
        step -= 1
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VibeColors.OnyxDeep)
            // Radial Emerald glow anchored at top-center, computed from the real layout size.
            .drawWithCache {
                val backdrop = Brush.radialGradient(
                    colors = listOf(
                        VibeColors.Emerald.copy(alpha = 0.16f),
                        VibeColors.OnyxMid,
                        VibeColors.OnyxDeep
                    ),
                    center = Offset(size.width / 2f, 0f),
                    radius = 1400f
                )
                onDrawBehind { drawRect(backdrop) }
            }
            // Swallow touches so nothing underneath the overlay is tapped.
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { focusManager.clearFocus() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            OnboardingTopBar(
                step = step,
                onBack = { if (step > 0) step -= 1 },
                onSkip = { finish(skipped = true) }
            )
            Spacer(Modifier.height(12.dp))
            Crossfade(targetState = step, label = "onboardingStep", modifier = Modifier.weight(1f)) { current ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (current) {
                        0 -> WelcomeStep(
                            name = name,
                            admiraActive = admiraGift || OnboardingManager.isAdmiraEdition(OnboardingProfile(displayName = name)),
                            onNameChange = { value ->
                                name = value.take(40)
                                if (!value.trim().equals(OnboardingManager.ADMIRA_NAME, ignoreCase = true)) admiraGift = false
                            },
                            onAdmiraGift = {
                                val active = admiraGift ||
                                    name.trim().equals(OnboardingManager.ADMIRA_NAME, ignoreCase = true)
                                if (active) {
                                    // Second tap toggles Admira's Vault Gift Mode back off.
                                    admiraGift = false
                                    if (name.trim().equals(OnboardingManager.ADMIRA_NAME, ignoreCase = true)) name = ""
                                } else {
                                    val gift = OnboardingManager.admiraGiftProfile()
                                    name = gift.displayName
                                    admiraGift = true
                                    if (genres.isEmpty()) genres = gift.favoriteGenres
                                    if (moods.isEmpty()) moods = gift.preferredMoods
                                }
                                focusManager.clearFocus()
                            },
                            onDone = {
                                focusManager.clearFocus()
                                step = 1
                            }
                        )
                        1 -> ChipStep(
                            title = "Pick Your Vibes",
                            subtitle = "Choose the genres that feel like you. Pick as many as you like.",
                            options = OnboardingManager.GENRE_OPTIONS,
                            selected = genres,
                            onToggle = { option -> genres = toggle(genres, option) }
                        )
                        else -> ChipStep(
                            title = "Pick Your Moods",
                            subtitle = "When do you reach for music? We'll shape your first vault around it.",
                            options = OnboardingManager.MOOD_OPTIONS,
                            selected = moods,
                            onToggle = { option -> moods = toggle(moods, option) }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            OnboardingPrimaryButton(
                label = when (step) {
                    0 -> "Continue"
                    1 -> "Continue"
                    else -> "Enter Your Vault"
                },
                onClick = {
                    focusManager.clearFocus()
                    if (step < STEP_COUNT - 1) step += 1 else finish(skipped = false)
                }
            )
        }
    }
}

private fun toggle(list: List<String>, option: String): List<String> =
    if (list.any { it.equals(option, ignoreCase = true) }) list.filterNot { it.equals(option, ignoreCase = true) }
    else list + option

@Composable
private fun OnboardingTopBar(step: Int, onBack: () -> Unit, onSkip: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (step > 0) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(VibeColors.SmokedGlass)
                    .border(BorderStroke(1.dp, VibeBrushes.brushedPlatinumBorder()), CircleShape)
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = "Back" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = VibeColors.PearlWarm,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            Spacer(Modifier.size(40.dp))
        }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(STEP_COUNT) { index ->
                val active = index <= step
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .height(6.dp)
                        .width(if (index == step) 28.dp else 14.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (active) VibeColors.EmeraldGlow else VibeColors.PlatinumSlate.copy(alpha = 0.45f))
                )
            }
        }
        TextButton(onClick = onSkip) {
            Text(
                text = "Skip",
                color = VibeColors.PlatinumMid,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun WelcomeStep(
    name: String,
    admiraActive: Boolean,
    onNameChange: (String) -> Unit,
    onAdmiraGift: () -> Unit,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(VibeColors.SmokedGlass)
                .border(BorderStroke(1.5.dp, VibeBrushes.motherOfPearlInlay(0.7f)), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                tint = VibeColors.EmeraldGlow,
                modifier = Modifier.size(34.dp)
            )
        }
        Text(
            text = if (admiraActive) "Welcome to Admira's Vault" else "Welcome to VibeVault",
            style = TextStyle(
                brush = VibeBrushes.motherOfPearlTextBrush,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            textAlign = TextAlign.Center
        )
        Text(
            text = if (admiraActive) {
                "Admira's Vault is ready. A vault made with love: emotional pop, acoustic chill, Tirana evenings and feel-good hits."
            } else {
                "I'm your VibeVault Agent. Tell me your name and I'll craft a vault that sounds like you."
            },
            style = MaterialTheme.typography.bodyLarge,
            color = VibeColors.PlatinumMid,
            textAlign = TextAlign.Center
        )
        SmokedGlassCard {
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Your name" },
                singleLine = true,
                label = { Text("Your name") },
                placeholder = { Text("What should we call you?", color = VibeColors.PlatinumSlate) },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = VibeColors.PearlWarm,
                    unfocusedTextColor = VibeColors.PearlWarm,
                    focusedBorderColor = VibeColors.EmeraldGlow,
                    unfocusedBorderColor = VibeColors.PlatinumSlate.copy(alpha = 0.6f),
                    focusedLabelColor = VibeColors.EmeraldGlow,
                    unfocusedLabelColor = VibeColors.PlatinumMid,
                    cursorColor = VibeColors.EmeraldGlow
                )
            )
            Spacer(Modifier.height(14.dp))
            AdmiraGiftPill(active = admiraActive, onClick = onAdmiraGift)
        }
    }
}

@Composable
private fun AdmiraGiftPill(active: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(if (active) VibeColors.Emerald.copy(alpha = 0.22f) else VibeColors.OnyxMid)
            .border(
                BorderStroke(1.dp, if (active) VibeBrushes.motherOfPearlInlay(0.8f) else VibeBrushes.brushedPlatinumBorder()),
                RoundedCornerShape(50)
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = "Admira's Vault Gift Mode" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (active) Icons.Filled.Check else Icons.Filled.CardGiftcard,
            contentDescription = null,
            tint = if (active) VibeColors.EmeraldGlow else VibeColors.PearlWarm,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (active) "Admira's Vault Gift Mode • On" else "Admira's Vault Gift Mode",
            style = TextStyle(brush = VibeBrushes.motherOfPearlTextBrush, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipStep(
    title: String,
    subtitle: String,
    options: List<String>,
    selected: List<String>,
    onToggle: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = TextStyle(
                brush = VibeBrushes.motherOfPearlTextBrush,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = VibeColors.PlatinumMid
        )
        SmokedGlassCard {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                options.forEach { option ->
                    RareMaterialsChip(
                        label = option,
                        selected = selected.any { it.equals(option, ignoreCase = true) },
                        onClick = { onToggle(option) }
                    )
                }
            }
        }
        Text(
            text = if (selected.isEmpty()) "Nothing selected yet. You can skip anytime."
            else selected.size.toString() + " selected",
            style = MaterialTheme.typography.labelSmall,
            color = VibeColors.PlatinumSlate
        )
    }
}

@Composable
private fun RareMaterialsChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) VibeColors.Emerald else VibeColors.OnyxMid)
            .border(
                BorderStroke(1.dp, if (selected) VibeBrushes.motherOfPearlInlay(0.9f) else VibeBrushes.brushedPlatinumBorder(0.3f)),
                RoundedCornerShape(50)
            )
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else VibeColors.PlatinumMid,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SmokedGlassCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        VibeColors.SmokedGlass.copy(alpha = 0.92f),
                        VibeColors.OnyxMid.copy(alpha = 0.92f)
                    )
                )
            )
            .border(BorderStroke(1.dp, VibeBrushes.brushedPlatinumBorder(0.32f)), RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        content()
    }
}

@Composable
private fun OnboardingPrimaryButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .border(BorderStroke(1.dp, VibeBrushes.motherOfPearlInlay(0.55f)), RoundedCornerShape(27.dp)),
        shape = RoundedCornerShape(27.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = VibeColors.Emerald,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
