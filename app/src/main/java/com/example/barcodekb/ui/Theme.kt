package com.example.barcodekb.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Tertiary is the "success" green throughout the app.
private val Light = lightColorScheme(
    primary = Color(0xFF2447B2), onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE4FF), onPrimaryContainer = Color(0xFF0A1F62),
    secondaryContainer = Color(0xFFE2E6F3), onSecondaryContainer = Color(0xFF1D2333),
    tertiary = Color(0xFF11693F), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDF1DB), onTertiaryContainer = Color(0xFF00391E),
    background = Color(0xFFF7F8FC), onBackground = Color(0xFF181B23),
    surface = Color(0xFFF7F8FC), onSurface = Color(0xFF181B23),
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    onSurfaceVariant = Color(0xFF4C5264), outline = Color(0xFF767C8F)
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB4C4FF), onPrimary = Color(0xFF0E2A7E),
    primaryContainer = Color(0xFF2A438F), onPrimaryContainer = Color(0xFFDDE4FF),
    secondaryContainer = Color(0xFF333A4D), onSecondaryContainer = Color(0xFFE2E6F3),
    tertiary = Color(0xFF7FDBA6), onTertiary = Color(0xFF00391E),
    tertiaryContainer = Color(0xFF12512F), onTertiaryContainer = Color(0xFFCDF1DB),
    background = Color(0xFF10131A), onBackground = Color(0xFFE5E7F0),
    surface = Color(0xFF10131A), onSurface = Color(0xFFE5E7F0),
    surfaceContainer = Color(0xFF1B1F29), surfaceContainerHigh = Color(0xFF232834),
    onSurfaceVariant = Color(0xFFBFC4D4), outline = Color(0xFF8A90A2)
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(if (isSystemInDarkTheme()) Dark else Light, content = content)
}
