package com.mudlog.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = MudGreen,
    onPrimary = Color.White,
    primaryContainer = MudGreenContainer,
    onPrimaryContainer = Color(0xFF00251F),
    secondary = MudBrown,
    onSecondary = Color.White,
    background = MudSurfaceLight,
    onBackground = Color(0xFF1A1C1B),
    surface = Color.White,
    onSurface = Color(0xFF1A1C1B),
    surfaceVariant = Color(0xFFE4ECEA),
    onSurfaceVariant = Color(0xFF3F4947),
    outline = Color(0xFF8FA3A0),
    error = Color(0xFFB3261E),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = MudGreenLight,
    onPrimary = Color(0xFF00332C),
    primaryContainer = Color(0xFF005046),
    onPrimaryContainer = MudGreenContainer,
    secondary = MudBrownLight,
    onSecondary = Color(0xFF3E2723),
    background = MudSurfaceDark,
    onBackground = MudOnSurfaceDark,
    surface = Color(0xFF171C1A),
    onSurface = MudOnSurfaceDark,
    surfaceVariant = Color(0xFF3F4947),
    onSurfaceVariant = Color(0xFFBFC9C6),
    outline = Color(0xFF89938F),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410)
)

/** 应用主题：不启用动态取色，保证表格/报告类界面观感稳定 */
@Composable
fun MudLogTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = MudTypography,
        content = content
    )
}