package com.vibevault.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object VibeColors {
    val ObsidianBg = Color(0xFF0B0B0F)
    val SurfaceLow = Color(0xFF121218)
    val SurfaceCard = Color(0xFF1A1A24)
    val SurfaceElevated = Color(0xFF242433)
    val BorderSubtle = Color(0xFF2B2B3D)

    val Emerald = Color(0xFF1DB954)
    val EmeraldGlow = Color(0xFF34E072)
    val YouTubeCrimson = Color(0xFFFF3B5C)
    val AudiusViolet = Color(0xFFA855F7)

    val TextPrimary = Color(0xFFF6F6FA)
    val TextSecondary = Color(0xFFA1A1B5)
    val TextMuted = Color(0xFF6E6E82)
}

private val VibeDarkColorScheme = darkColorScheme(
    primary = VibeColors.Emerald,
    onPrimary = Color(0xFF04140A),
    secondary = VibeColors.AudiusViolet,
    onSecondary = Color.White,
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
