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
    val DeepBg = Color(0xFF060A16)
    val DeepBgAlt = Color(0xFF0C1226)
    val OrbCyan = Color(0xFF38BDF8)
    val OrbIndigo = Color(0xFF6366F1)
    val OrbViolet = Color(0xFFA855F7)
    val GlassFill = Color(0x1EFFFFFF)
    val GlassFillStrong = Color(0x2BFFFFFF)
    val GlassBorder = Color(0x3DFFFFFF)
    val GlassBorderSubtle = Color(0x22FFFFFF)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xB8CBD5E1)
    val TextMuted = Color(0x8094A3B8)
    val AccentCyan = Color(0xFF7CE7FF)
    val AccentMint = Color(0xFF5EEAD4)
    val AccentAmber = Color(0xFFFBBF24)
    val AccentRose = Color(0xFFFB7185)
    val AccentViolet = Color(0xFFA78BFA)
}

private val TurboColorScheme = darkColorScheme(
    primary = GlassColors.AccentCyan,
    secondary = GlassColors.AccentViolet,
    tertiary = GlassColors.AccentMint,
    background = GlassColors.DeepBg,
    surface = GlassColors.DeepBgAlt,
    onPrimary = Color(0xFF061020),
    onBackground = GlassColors.TextPrimary,
    onSurface = GlassColors.TextPrimary
)

private val TurboTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        letterSpacing = (-0.6).sp,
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
        fontSize = 15.sp,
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
        letterSpacing = 0.4.sp,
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
