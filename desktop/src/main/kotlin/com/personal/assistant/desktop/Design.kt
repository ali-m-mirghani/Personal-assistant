package com.personal.assistant.desktop

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.personal.assistant.ui.AnvoMark
import com.personal.assistant.ui.Glyph
import com.personal.assistant.ui.LineIcon

// The phone's default design: the same colours, typeface and shapes, laid out for a wide window.

private val Light = lightColorScheme(
    primary = Color(0xFFB0105C), onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFFFBF6F9), onBackground = Color(0xFF1C0F1F),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1C0F1F),
    surfaceVariant = Color(0xFFFFFFFF), onSurfaceVariant = Color(0xFF5E4C61),
    primaryContainer = Color(0xFFFFDCEB), onPrimaryContainer = Color(0xFF3A0A22),
    secondaryContainer = Color(0xFFF4E9F1), onSecondaryContainer = Color(0xFF1C0F1F),
    outline = Color(0xFFD9C4D2), outlineVariant = Color(0xFFE8D9E3),
    tertiary = Color(0xFF8A6418),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFD81B70), onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFF07030A), onBackground = Color(0xFFF6EFF4),
    surface = Color(0xFF100A13), onSurface = Color(0xFFF6EFF4),
    surfaceVariant = Color(0xFF160E1A), onSurfaceVariant = Color(0xFFB9AABB),
    primaryContainer = Color(0xFF4A0F33), onPrimaryContainer = Color(0xFFF6EFF4),
    secondaryContainer = Color(0xFF241827), onSecondaryContainer = Color(0xFFF6EFF4),
    outline = Color(0xFF3A2A3B), outlineVariant = Color(0xFF30222F),
    tertiary = Color(0xFFE8B765),
)

private val Plex = FontFamily(
    Font("font/plex_regular.ttf", FontWeight.Normal),
    Font("font/plex_medium.ttf", FontWeight.Medium),
    Font("font/plex_semibold.ttf", FontWeight.SemiBold),
    Font("font/plex_semibold.ttf", FontWeight.Bold),
)

/** For the word ANVO only. */
val Cinzel = FontFamily(Font("font/cinzel.ttf", FontWeight.Normal))

val MicBrush = Brush.linearGradient(listOf(Color(0xFFE0186C), Color(0xFF8E0F63)))
val BubbleBrush = Brush.linearGradient(listOf(Color(0xFF8E0F4F), Color(0xFF5B0E45)))
val OnDevice = Color(0xFF22B07A)

@Composable
fun AnvoTheme(dark: Boolean, content: @Composable () -> Unit) {
    val t = Typography()
    val typography = t.copy(
        headlineSmall = t.headlineSmall.copy(fontFamily = Plex), titleLarge = t.titleLarge.copy(fontFamily = Plex),
        titleMedium = t.titleMedium.copy(fontFamily = Plex), titleSmall = t.titleSmall.copy(fontFamily = Plex),
        bodyLarge = t.bodyLarge.copy(fontFamily = Plex), bodyMedium = t.bodyMedium.copy(fontFamily = Plex),
        bodySmall = t.bodySmall.copy(fontFamily = Plex), labelLarge = t.labelLarge.copy(fontFamily = Plex),
        labelMedium = t.labelMedium.copy(fontFamily = Plex), labelSmall = t.labelSmall.copy(fontFamily = Plex),
    )
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = typography, content = content)
}

/** The mark at rest, slowly breathing and turning inside a halo. */
@Composable
fun BreathingFlower(size: Dp) {
    val motion = rememberInfiniteTransition(label = "breathe")
    val breath by motion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(6000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath"
    )
    val halo = MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(size).drawBehind {
            val radius = this.size.minDimension * 0.66f
            drawCircle(Brush.radialGradient(listOf(halo.copy(alpha = 0.34f), Color.Transparent), center, radius), radius, center)
        }
    ) {
        // Only the layer moves, so the crystals are not redrawn every frame.
        AnvoMark(
            size, Modifier.graphicsLayer {
                scaleX = 0.95f + 0.07f * breath
                scaleY = 0.95f + 0.07f * breath
                rotationZ = 10f * breath
            }
        )
    }
}

/** The main action: a full-width gradient pill. */
@Composable
fun PillButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(MicBrush).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Color.White, fontWeight = FontWeight.SemiBold) }
}

/** A list card: raised surface with a hairline edge. */
@Composable
fun Modifier.card(radius: Int = 20): Modifier {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(radius.dp)
    return clip(shape).background(colors.surface).border(1.dp, colors.outlineVariant, shape)
}

/** A place in the side list, marked with its colour. */
@Composable
fun DotItem(dot: Color, label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(if (selected) colors.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(14.dp))
        Text(label)
    }
}

/** One of the ways to start, on the empty screen. */
@Composable
fun StartCard(glyph: Glyph, ink: Color, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.card(24).clickable(onClick = onClick).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LineIcon(glyph, ink)
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2)
    }
}

/** A round gradient button holding an icon or a stop square. */
@Composable
fun RoundAction(enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(MicBrush, alpha = if (enabled) 1f else 0.4f).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}
