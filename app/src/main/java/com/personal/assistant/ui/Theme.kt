package com.personal.assistant.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Typography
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
    Appearance.load(LocalContext.current.applicationContext)
    val look = Appearance.look
    val dark = when (look.mode) {
        Look.LIGHT -> false
        Look.DARK -> true
        else -> isSystemInDarkTheme()
    }
    var colors = if (dark) DarkColors else LightColors
    Look.color(look.accent)?.let { colors = colors.copy(primary = Color(it), onPrimary = readableOn(Color(it))) }
    Look.color(look.background)?.let {
        val back = Color(it)
        val text = readableOn(back)
        // Cards and fields are the background moved a little towards the text colour.
        colors = colors.copy(
            background = back, onBackground = text, surface = lerp(back, text, 0.04f), onSurface = text,
            surfaceVariant = lerp(back, text, 0.09f), onSurfaceVariant = lerp(back, text, 0.70f),
            primaryContainer = lerp(back, text, 0.09f), onPrimaryContainer = text,
            outline = lerp(back, text, 0.25f), outlineVariant = lerp(back, text, 0.15f)
        )
    }
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale * look.textPercent / 100f)
    ) {
        MaterialTheme(colorScheme = colors, typography = typography(look.font), content = content)
    }
}

private fun readableOn(color: Color) = if (color.luminance() > 0.4f) Color(0xFF1F1E1D) else Color(0xFFF4F3EE)

fun family(font: Int): FontFamily = when (font) {
    1 -> FontFamily.Serif
    2 -> FontFamily.Monospace
    else -> FontFamily.Default
}

private fun typography(font: Int): Typography {
    val t = Typography()
    if (font == 0) return t
    val f = family(font)
    return t.copy(
        headlineLarge = t.headlineLarge.copy(fontFamily = f), headlineMedium = t.headlineMedium.copy(fontFamily = f),
        headlineSmall = t.headlineSmall.copy(fontFamily = f), titleLarge = t.titleLarge.copy(fontFamily = f),
        titleMedium = t.titleMedium.copy(fontFamily = f), titleSmall = t.titleSmall.copy(fontFamily = f),
        bodyLarge = t.bodyLarge.copy(fontFamily = f), bodyMedium = t.bodyMedium.copy(fontFamily = f),
        bodySmall = t.bodySmall.copy(fontFamily = f), labelLarge = t.labelLarge.copy(fontFamily = f),
        labelMedium = t.labelMedium.copy(fontFamily = f), labelSmall = t.labelSmall.copy(fontFamily = f)
    )
}
