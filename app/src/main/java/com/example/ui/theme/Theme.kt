package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val EngineeringLightColors = lightColorScheme(
    primary = Color(0xFF0D47A1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF001B3E),
    secondary = Color(0xFF00695C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB2DFDB),
    tertiary = Color(0xFFEF6C00),
    background = Color(0xFFF3F6FA),
    surface = Color.White,
    surfaceVariant = Color(0xFFEBF0F7),
    onSurface = Color(0xFF1A1F29)
)

private val EngineeringDarkColors = darkColorScheme(
    primary = Color(0xFF64B5F6),
    onPrimary = Color(0xFF002855),
    primaryContainer = Color(0xFF003B73),
    secondary = Color(0xFF4DB6AC),
    tertiary = Color(0xFFFFB74D),
    background = Color(0xFF0F141C),
    surface = Color(0xFF18202C),
    surfaceVariant = Color(0xFF232E3F)
)

@Composable
fun GeoLayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = if (darkTheme) EngineeringDarkColors else EngineeringLightColors,
            typography = GeoTypography,
            content = content
        )
    }
}
