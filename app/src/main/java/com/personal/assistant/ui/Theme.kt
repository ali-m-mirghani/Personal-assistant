package com.personal.assistant.ui

import com.personal.assistant.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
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

// Anvo identity: crimson violet, gold for what belongs to the user.
private val LightColors = lightColorScheme(
    primary = Color(0xFF9E1B6E),
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFFFBF7FA),
    onBackground = Color(0xFF1E1420),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1E1420),
    surfaceVariant = Color(0xFFF3E8F0),
    onSurfaceVariant = Color(0xFF6C5A6A),
    primaryContainer = Color(0xFFF3E8F0),
    onPrimaryContainer = Color(0xFF1E1420),
    outline = Color(0xFFDCCBD8),
    outlineVariant = Color(0xFFEADDE7),
    tertiary = Color(0xFF8A6A25)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB8237F),
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFF0B070C),
    onBackground = Color(0xFFEDE6DA),
    surface = Color(0xFF141017),
    onSurface = Color(0xFFEDE6DA),
    surfaceVariant = Color(0xFF1A151D),
    onSurfaceVariant = Color(0xFFB3AAB4),
    primaryContainer = Color(0xFF2A1426),
    onPrimaryContainer = Color(0xFFEDE6DA),
    outline = Color(0xFF3A2E3D),
    outlineVariant = Color(0xFF2A222D),
    tertiary = Color(0xFFC9A35B)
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
    else -> Plex
}

/** Cinzel is for the word ANVO only (OFL, see assets/licenses). */
val Cinzel = FontFamily(Font(R.font.cinzel, FontWeight.Normal))

/** IBM Plex Sans Arabic, the identity's typeface (OFL, see assets/licenses). */
private val Plex = FontFamily(
    Font(R.font.plex_regular, FontWeight.Normal),
    Font(R.font.plex_medium, FontWeight.Medium),
    Font(R.font.plex_semibold, FontWeight.SemiBold),
    Font(R.font.plex_semibold, FontWeight.Bold)
)

private fun typography(font: Int): Typography {
    val t = Typography()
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
