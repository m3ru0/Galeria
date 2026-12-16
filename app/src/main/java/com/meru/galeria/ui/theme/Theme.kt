package com.meru.galeria.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF111111),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEAEAE6),
    onPrimaryContainer = Color(0xFF111111),
    secondary = Color(0xFF3A3A3A),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF111111),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFF0F0EC),
    onSurfaceVariant = Color(0xFF4A4A4A),
    outline = Color(0xFF1E1E1E),
    outlineVariant = Color(0xFFD6D6D0)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF111111),
    primaryContainer = Color(0xFF282828),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFFC8C8C8),
    onSecondary = Color(0xFF111111),
    background = Color(0xFF0E0E0E),
    onBackground = Color(0xFFF4F4F4),
    surface = Color(0xFF161616),
    onSurface = Color(0xFFF4F4F4),
    surfaceVariant = Color(0xFF222222),
    onSurfaceVariant = Color(0xFFB8B8B8),
    outline = Color(0xFFE2E2E2),
    outlineVariant = Color(0xFF333333)
)

@Composable
fun GaleriaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
