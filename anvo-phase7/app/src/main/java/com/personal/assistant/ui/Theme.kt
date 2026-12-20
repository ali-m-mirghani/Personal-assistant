package com.personal.assistant.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Warm paper tones and a terracotta accent, in the spirit of the Claude mobile app.
private val LightColors = lightColorScheme(
    primary = Color(0xFFC96442),
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFFFAF9F5),
    onBackground = Color(0xFF1F1E1D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1F1E1D),
    surfaceVariant = Color(0xFFF0EEE6),
    onSurfaceVariant = Color(0xFF6B6A68),
    primaryContainer = Color(0xFFF0EEE6),
    onPrimaryContainer = Color(0xFF1F1E1D),
    outline = Color(0xFFD9D5C8),
    outlineVariant = Color(0xFFE8E5DA)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFD97757),
    onPrimary = Color(0xFF1F1E1D),
    background = Color(0xFF262624),
    onBackground = Color(0xFFECEBE6),
    surface = Color(0xFF30302E),
    onSurface = Color(0xFFECEBE6),
    surfaceVariant = Color(0xFF3A3936),
    onSurfaceVariant = Color(0xFFA3A19B),
    primaryContainer = Color(0xFF3A3936),
    onPrimaryContainer = Color(0xFFECEBE6),
    outline = Color(0xFF55534E),
    outlineVariant = Color(0xFF454440)
)

@Composable
fun AnvoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content
    )
}
