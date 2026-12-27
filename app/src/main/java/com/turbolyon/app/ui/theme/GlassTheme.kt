package com.turbolyon.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object GlassColors {
    val DeepBg = Color(0xFF040712)
    val DeepBgMid = Color(0xFF080E22)
    val DeepBgAlt = Color(0xFF0C1430)

    // Luminous aurora light sources behind frosted glass
    val OrbCyan = Color(0xFF22D3EE)
    val OrbBlue = Color(0xFF3B82F6)
    val OrbIndigo = Color(0xFF6366F1)
    val OrbViolet = Color(0xFFC084FC)
    val OrbEmerald = Color(0xFF10B981)

    // Glass surface layers
    val GlassFill = Color(0x16FFFFFF)
    val GlassFillStrong = Color(0x24FFFFFF)
    val GlassFillElevated = Color(0x2EFFFFFF)
    val GlassBorder = Color(0x47FFFFFF)
    val GlassBorderSubtle = Color(0x26FFFFFF)
    val GlassHighlight = Color(0x66FFFFFF)

    // Typography hierarchy
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xCCDBEAFE)
    val TextMuted = Color(0x9994A3B8)

    // Semantic accents
    val AccentCyan = Color(0xFF67E8F9)
    val AccentBlue = Color(0xFF60A5FA)
    val AccentMint = Color(0xFF34D399)
    val AccentAmber = Color(0xFFFBBF24)
    val AccentRose = Color(0xFFFB7185)
    val AccentViolet = Color(0xFFC084FC)
}

private val TurboColorScheme = darkColorScheme(
    primary = GlassColors.AccentCyan,
    secondary = GlassColors.AccentViolet,
    tertiary = GlassColors.AccentMint,
    background = GlassColors.DeepBg,
    surface = GlassColors.DeepBgAlt,
    onPrimary = Color(0xFF040B1A),
    onBackground = GlassColors.TextPrimary,
    onSurface = GlassColors.TextPrimary
)

private val TurboTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 31.sp,
        letterSpacing = (-0.8).sp,
        color = GlassColors.TextPrimary
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = (-0.3).sp,
        color = GlassColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.5.sp,
        letterSpacing = (-0.1).sp,
        color = GlassColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        color = GlassColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp,
        letterSpacing = 0.5.sp,
        color = GlassColors.TextMuted
    )
)

@Composable
fun TurboLyonTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TurboColorScheme,
        typography = TurboTypography,
        content = content
    )
}
