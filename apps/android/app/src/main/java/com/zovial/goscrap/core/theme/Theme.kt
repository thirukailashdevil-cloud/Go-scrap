package com.zovial.goscrap.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val DarkColorScheme = darkColorScheme(
    primary = GoScrapColors.EcoGreenBright,
    onPrimary = GoScrapColors.Carbon,
    primaryContainer = GoScrapColors.EcoGreenDark,
    onPrimaryContainer = GoScrapColors.White,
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
    onError = GoScrapColors.PureWhite,
)

private val LightColorScheme = lightColorScheme(
    primary = GoScrapColors.EcoGreen,
    onPrimary = GoScrapColors.PureWhite,
    primaryContainer = GoScrapColors.EcoGreenMutedBg,
    onPrimaryContainer = GoScrapColors.EcoGreenDark,
    secondary = GoScrapColors.LightSurface,
    onSecondary = GoScrapColors.LightText,
    background = GoScrapColors.LightBg,
    onBackground = GoScrapColors.LightText,
    surface = GoScrapColors.LightSurface,
    onSurface = GoScrapColors.LightText,
    surfaceVariant = GoScrapColors.PanelSelected,
    onSurfaceVariant = GoScrapColors.LightMuted,
    outline = GoScrapColors.LightLine,
    outlineVariant = GoScrapColors.LightLine,
    error = GoScrapColors.ErrorCoral,
    onError = GoScrapColors.PureWhite,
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
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = GoScrapTypography,
        content = content,
    )
}
