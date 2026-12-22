package com.vibevault.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vibevault.app.core.audio.AudioEnhanceConfig
import com.vibevault.app.core.audio.AudioEnhanceMath
import com.vibevault.app.core.audio.AudioEnhancePreset
import com.vibevault.app.ui.theme.VibeBrushes
import com.vibevault.app.ui.theme.VibeColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Rare Materials "Audio Enhance & EQ" modal sheet (Black Onyx, Brushed Platinum hairlines,
 * Smoked Glass surfaces, Mother-of-Pearl active inlay).
 *
 * Fully controlled: every interaction emits a new clamped [AudioEnhanceConfig] through [onConfigChange];
 * the host applies it to [com.vibevault.app.core.audio.AudioEnhancerEngine] and persists it via
 * [com.vibevault.app.core.audio.AudioEnhanceStore].
 *
 * @param isHardwareAttached true when the engine is live on an app-owned offline session ("Live DSP");
 *   false for YouTube IFrame streaming or unsupported devices ("Saved Preset").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioEnhanceSheet(
    config: AudioEnhanceConfig,
    isHardwareAttached: Boolean,
    onConfigChange: (AudioEnhanceConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val safe = AudioEnhanceMath.clamp(config)
    val controlsActive = safe.enabled

    // Values shown on the sliders: resolved curve for named presets, user bands for CUSTOM.
    val shown: AudioEnhanceMath.PresetCurve = if (safe.preset == AudioEnhancePreset.CUSTOM) {
        AudioEnhanceMath.PresetCurve(safe.bandLevelsDb, safe.bassBoostStrength, safe.loudnessGainDb)
    } else {
        val c = AudioEnhanceMath.curveFor(safe.preset)
        AudioEnhanceMath.PresetCurve(
            AudioEnhanceMath.clampBands(c.bandsDb),
            AudioEnhanceMath.clampBassBoost(c.bassBoostStrength),
            AudioEnhanceMath.clampLoudnessDb(c.loudnessGainDb)
        )
    }

    fun emitCustom(bands: List<Float>, bass: Float, loudness: Float) {
        onConfigChange(
            AudioEnhanceMath.clamp(
                safe.copy(
                    enabled = true,
                    preset = AudioEnhancePreset.CUSTOM,
                    bandLevelsDb = bands,
                    bassBoostStrength = bass,
                    loudnessGainDb = loudness
                )
            )
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = VibeColors.OnyxDeep,
        contentColor = VibeColors.PlatinumBright
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Equalizer,
                    contentDescription = null,
                    tint = VibeColors.PearlWarm,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Audio Enhance & EQ",
                    style = MaterialTheme.typography.titleLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDismiss()
                }) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close Audio Enhance & EQ",
                        tint = VibeColors.PlatinumMid
                    )
                }
            }

            // Status + On/Off
            val panelShape = RoundedCornerShape(18.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(panelShape)
                    .background(VibeColors.SmokedGlass.copy(alpha = 0.72f))
                    .border(0.9.dp, VibeBrushes.brushedPlatinumBorder(0.42f), panelShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AudioStatusBadge(isHardwareAttached = isHardwareAttached, enabled = safe.enabled)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when {
                            !safe.enabled -> "Enhancement is off"
                            isHardwareAttached -> "Processing your offline playback"
                            else -> "Preset saved; applies to offline playback"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VibeColors.PlatinumSlate,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (safe.enabled) "On" else "Off",
                    style = MaterialTheme.typography.labelLarge,
                    color = VibeColors.PlatinumMid,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = safe.enabled,
                    onCheckedChange = { on ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onConfigChange(safe.copy(enabled = on))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VibeColors.OnyxDeep,
                        checkedTrackColor = VibeColors.PearlWarm,
                        checkedBorderColor = VibeColors.PearlMist,
                        uncheckedThumbColor = VibeColors.PlatinumMid,
                        uncheckedTrackColor = VibeColors.OnyxMid,
                        uncheckedBorderColor = VibeColors.PlatinumSlate
                    )
                )
            }

            // Preset carousel
            Text(
                text = "Presets",
                style = MaterialTheme.typography.labelLarge,
                color = VibeColors.PlatinumMid,
                maxLines = 1
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudioEnhancePreset.entries.forEach { preset ->
                    AudioPresetPill(
                        label = preset.label,
                        selected = safe.preset == preset,
                        onSelect = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onConfigChange(
                                AudioEnhanceMath.configForPreset(preset, enabled = true, custom = shown.asCustom(safe))
                            )
                        }
                    )
                }
            }

            // EQ + tone sliders
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (controlsActive) 1f else 0.55f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "5-Band Equalizer",
                        style = MaterialTheme.typography.labelLarge,
                        color = VibeColors.PlatinumMid,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    AudioResetPill(onReset = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onConfigChange(AudioEnhanceMath.configForPreset(AudioEnhancePreset.FLAT, enabled = safe.enabled))
                    })
                }
                AudioEnhanceMath.BAND_LABELS.forEachIndexed { index, label ->
                    AudioToneSlider(
                        label = label,
                        value = shown.bandsDb.getOrElse(index) { 0f },
                        range = AudioEnhanceMath.MIN_BAND_DB..AudioEnhanceMath.MAX_BAND_DB,
                        valueText = formatDb(shown.bandsDb.getOrElse(index) { 0f }, signed = true),
                        onChange = { v ->
                            val bands = shown.bandsDb.toMutableList().also { it[index] = v }
                            emitCustom(bands, shown.bassBoostStrength, shown.loudnessGainDb)
                        }
                    )
                }
                AudioToneSlider(
                    label = "Bass Boost",
                    value = shown.bassBoostStrength,
                    range = AudioEnhanceMath.MIN_BASS_BOOST..AudioEnhanceMath.MAX_BASS_BOOST,
                    valueText = "${(shown.bassBoostStrength * 100f).roundToInt()}%",
                    onChange = { v -> emitCustom(shown.bandsDb, v, shown.loudnessGainDb) }
                )
                AudioToneSlider(
                    label = "Night Clarity / Loudness",
                    value = shown.loudnessGainDb,
                    range = AudioEnhanceMath.MIN_LOUDNESS_DB..AudioEnhanceMath.MAX_LOUDNESS_DB,
                    valueText = formatDb(shown.loudnessGainDb, signed = false),
                    onChange = { v -> emitCustom(shown.bandsDb, shown.bassBoostStrength, v) }
                )
            }
        }
    }
}

private fun AudioEnhanceMath.PresetCurve.asCustom(base: AudioEnhanceConfig): AudioEnhanceConfig =
    base.copy(bandLevelsDb = bandsDb, bassBoostStrength = bassBoostStrength, loudnessGainDb = loudnessGainDb)

private fun formatDb(value: Float, signed: Boolean): String {
    val v = if (kotlin.math.abs(value) < 0.05f) 0f else value
    return if (signed) String.format(Locale.US, "%+.1f dB", v) else String.format(Locale.US, "%.1f dB", v)
}

@Composable
private fun AudioStatusBadge(isHardwareAttached: Boolean, enabled: Boolean) {
    val shape = RoundedCornerShape(12.dp)
    val live = isHardwareAttached && enabled
    Row(
        modifier = Modifier
            .clip(shape)
            .background(
                if (live) VibeBrushes.motherOfPearlInlay(0.22f)
                else androidx.compose.ui.graphics.SolidColor(VibeColors.OnyxMid)
            )
            .border(
                0.8.dp,
                if (live) VibeBrushes.motherOfPearlInlay(0.8f) else VibeBrushes.brushedPlatinumBorder(0.45f),
                shape
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (live) VibeColors.PearlWarm else VibeColors.PlatinumSlate)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = if (isHardwareAttached) "Live DSP" else "Saved Preset",
            style = if (live) {
                MaterialTheme.typography.labelMedium.copy(brush = VibeBrushes.motherOfPearlTextBrush)
            } else {
                MaterialTheme.typography.labelMedium.copy(color = VibeColors.PlatinumMid)
            },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AudioPresetPill(label: String, selected: Boolean, onSelect: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = VibeColors.OnyxMid,
        modifier = Modifier
            .height(40.dp)
            .clip(shape)
            .border(
                width = if (selected) 1.2.dp else 0.8.dp,
                brush = if (selected) VibeBrushes.motherOfPearlInlay(0.9f) else VibeBrushes.brushedPlatinumBorder(0.38f),
                shape = shape
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
    ) {
        Box(
            modifier = Modifier
                .height(40.dp)
                .background(
                    if (selected) VibeBrushes.motherOfPearlInlay(0.20f)
                    else androidx.compose.ui.graphics.SolidColor(VibeColors.SmokedGlass.copy(alpha = 0.6f))
                )
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = if (selected) {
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

@Composable
private fun AudioResetPill(onReset: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onReset,
        shape = shape,
        color = VibeColors.OnyxMid,
        modifier = Modifier
            .height(40.dp)
            .border(0.8.dp, VibeBrushes.brushedPlatinumBorder(0.5f), shape)
    ) {
        Row(
            modifier = Modifier
                .height(40.dp)
                .background(VibeColors.SmokedGlass.copy(alpha = 0.65f))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.RestartAlt,
                contentDescription = null,
                tint = VibeColors.PearlWarm,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Reset",
                style = MaterialTheme.typography.labelLarge,
                color = VibeColors.PlatinumBright,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AudioToneSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = VibeColors.PlatinumMid,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge.copy(brush = VibeBrushes.motherOfPearlTextBrush),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = VibeColors.PearlWarm,
                activeTrackColor = VibeColors.PlatinumMid,
                inactiveTrackColor = VibeColors.OnyxMid
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
