package com.zovial.goscrap.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val DarkColorScheme = darkColorScheme(
    primary = GoScrapColors.EcoGreen,
    onPrimary = GoScrapColors.Carbon,
    primaryContainer = GoScrapColors.EcoGreenMutedBg,
    onPrimaryContainer = GoScrapColors.EcoGreenBright,
    secondary = GoScrapColors.PanelElevated,
    onSecondary = GoScrapColors.White,
    background = GoScrapColors.Carbon,
    onBackground = GoScrapColors.White,
    surface = GoScrapColors.Panel,
    onSurface = GoScrapColors.White,
    surfaceVariant = GoScrapColors.PanelElevated,
    onSurfaceVariant = GoScrapColors.SoftMuted,
    outline = GoScrapColors.Line,
    outlineVariant = GoScrapColors.LineSubtle,
    error = GoScrapColors.ErrorCoral,
    onError = GoScrapColors.Carbon,
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF00A843),
    onPrimary = GoScrapColors.LightSurface,
    primaryContainer = Color(0xFFD7F9E3),
    onPrimaryContainer = Color(0xFF083A1B),
    secondary = GoScrapColors.LightSurface,
    onSecondary = GoScrapColors.LightText,
    background = GoScrapColors.LightBg,
    onBackground = GoScrapColors.LightText,
    surface = GoScrapColors.LightSurface,
    onSurface = GoScrapColors.LightText,
    surfaceVariant = Color(0xFFECEFEC),
    onSurfaceVariant = GoScrapColors.LightMuted,
    outline = GoScrapColors.LightLine,
    outlineVariant = GoScrapColors.LightLine,
    error = Color(0xFFD32F2F),
    onError = GoScrapColors.LightSurface,
)

private val GoScrapTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-1.0).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.5).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.8.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp,
    ),
)

@Composable
fun GoScrapTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = GoScrapTypography,
        content = content,
    )
}
