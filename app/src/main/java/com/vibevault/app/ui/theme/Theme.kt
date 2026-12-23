package com.vibevault.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object VibeColors {
    // Rare Materials Luxury Palette (Black Onyx, Smoked Glass, Brushed Platinum, Mother-of-Pearl)
    val OnyxDeep = Color(0xFF050608)
    val OnyxMid = Color(0xFF0D0F14)
    val SmokedGlass = Color(0xFF181C24)
    val PlatinumBright = Color(0xFFF8FAFC)
    val PlatinumMid = Color(0xFFCBD5E1)
    val PlatinumSlate = Color(0xFF8A9BB0)
    val PearlWarm = Color(0xFFFFFDF9)
    val PearlMist = Color(0xFFDCEEF2)
    val PearlLavender = Color(0xFFF3EEF8)
    val PearlSand = Color(0xFFEFE6DC)

    val ObsidianBg = Color(0xFF0B0B0F)
    val SurfaceLow = Color(0xFF121218)
    val SurfaceCard = Color(0xFF1A1A24)
    val SurfaceElevated = Color(0xFF242433)
    val BorderSubtle = Color(0xFF2B2B3D)

    val Emerald = Color(0xFF1DB954)
    val EmeraldGlow = Color(0xFF34E072)
    val YouTubeCrimson = Color(0xFFFF3B5C)
    val VaultViolet = Color(0xFFA855F7)

    val TextPrimary = Color(0xFFF6F6FA)
    val TextSecondary = Color(0xFFA1A1B5)
    val TextMuted = Color(0xFF8E8EA2)
}

private val VibeDarkColorScheme = darkColorScheme(
    primary = VibeColors.Emerald,
    onPrimary = Color(0xFF04140A),
    secondary = VibeColors.VaultViolet,
    onSecondary = VibeColors.ObsidianBg,
    tertiary = VibeColors.YouTubeCrimson,
    background = VibeColors.ObsidianBg,
    onBackground = VibeColors.TextPrimary,
    surface = VibeColors.SurfaceLow,
    onSurface = VibeColors.TextPrimary,
    surfaceVariant = VibeColors.SurfaceCard,
    onSurfaceVariant = VibeColors.TextSecondary,
    outline = VibeColors.BorderSubtle
)

private val VibeTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.3.sp
    )
)

@Composable
fun VibeVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VibeDarkColorScheme,
        typography = VibeTypography,
        content = content
    )
}

object VibeBrushes {
    // High-contrast brushed-platinum text sheen for hero titles, section headers, and player titles
    val platinumTextBrush: Brush = Brush.linearGradient(
        listOf(
            VibeColors.PlatinumBright,
            VibeColors.PearlWarm,
            VibeColors.PlatinumMid
        )
    )

    // Subtle iridescent mother-of-pearl text sheen for featured vault headers & luxury accents
    val motherOfPearlTextBrush: Brush = Brush.linearGradient(
        listOf(
            VibeColors.PearlWarm,
            VibeColors.PearlLavender,
            VibeColors.PearlMist,
            VibeColors.PearlSand
        )
    )

    // Glowing emerald-to-platinum sheen for active playing titles & selected vault stats
    val emeraldPlatinumTextBrush: Brush = Brush.linearGradient(
        listOf(
            VibeColors.EmeraldGlow,
            VibeColors.PearlMist,
            VibeColors.PlatinumBright
        )
    )

    fun motherOfPearlInlay(alpha: Float = 0.34f): Brush = Brush.linearGradient(
        listOf(
            VibeColors.PearlWarm.copy(alpha = alpha),
            VibeColors.PearlLavender.copy(alpha = alpha * 0.9f),
            VibeColors.PearlMist.copy(alpha = alpha),
            VibeColors.PearlSand.copy(alpha = alpha * 0.85f)
        )
    )

    fun brushedPlatinumBorder(alpha: Float = 0.38f): Brush = Brush.linearGradient(
        listOf(
            VibeColors.PlatinumBright.copy(alpha = alpha),
            VibeColors.PlatinumMid.copy(alpha = alpha * 0.55f),
            VibeColors.PlatinumSlate.copy(alpha = alpha * 0.75f)
        )
    )
}
