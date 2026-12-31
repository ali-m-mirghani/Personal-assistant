package com.personal.assistant.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.assistant.R

// The default design: a top bar of round buttons, a breathing flower with three ways to start,
// and a thinking stage. The classic look keeps its own code.

val MicBrush = Brush.linearGradient(listOf(Color(0xFFE0186C), Color(0xFF8E0F63)))
val BubbleBrush = Brush.linearGradient(listOf(Color(0xFF8E0F4F), Color(0xFF5B0E45)))

/** A soft halo under the microphone, drawn outside its circle. */
fun Modifier.glow(color: Color = Color(0xFFE0186C)): Modifier = drawBehind {
    val radius = size.minDimension * 0.85f
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.45f), Color.Transparent), center, radius), radius, center)
}

@Composable
private fun RoundButton(description: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
fun NewTopBar(
    project: String?,
    online: Boolean,
    speak: Boolean,
    private: Boolean,
    hideAmounts: Boolean,
    onMenu: () -> Unit,
    onSpeak: () -> Unit,
    onPrivate: () -> Unit,
    onNewChat: () -> Unit,
    onAmounts: () -> Unit,
    onLog: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var more by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        RoundButton(stringResource(R.string.cd_menu), onMenu) { MenuIcon(colors.onBackground) }
        // Where the answers are worked out; a project shows its name instead.
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(colors.secondaryContainer)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (online) Color(0xFF3E8FE8) else Color(0xFF22B07A)))
                Spacer(Modifier.width(8.dp))
                Text(
                    project ?: stringResource(if (online) R.string.pill_online else R.string.pill_device),
                    style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        RoundButton(stringResource(if (speak) R.string.cd_speak_on else R.string.cd_speak_off), onSpeak) {
            SpeakerIcon(speak, colors.onBackground)
        }
        RoundButton(stringResource(if (private) R.string.cd_private_off else R.string.cd_private_on), onPrivate) {
            PrivateIcon(if (private) colors.primary else colors.onBackground)
        }
        Box {
            RoundButton(stringResource(R.string.cd_more), { more = true }) {
                val ink = if (hideAmounts) colors.primary else colors.onBackground
                Canvas(Modifier.size(20.dp)) {
                    for (i in 0..2) drawCircle(ink, size.width * 0.09f, Offset(center.x, size.height * (0.2f + 0.3f * i)))
                }
            }
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                MenuRow(R.string.cd_new_chat) { more = false; onNewChat() }
                MenuRow(if (hideAmounts) R.string.cd_amounts_show else R.string.cd_amounts_hide) { more = false; onAmounts() }
                MenuRow(R.string.debug_log) { more = false; onLog() }
            }
        }
    }
}

@Composable
private fun MenuRow(label: Int, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = onClick)
}

/** The mark at rest, slowly breathing and turning inside a halo. */
@Composable
fun BreathingFlower(size: Dp, modifier: Modifier = Modifier) {
    val motion = rememberInfiniteTransition(label = "breathe")
    val breath = motion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(6000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath"
    )
    val halo = MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(size).drawBehind {
            val radius = this.size.minDimension * 0.66f
            drawCircle(Brush.radialGradient(listOf(halo.copy(alpha = 0.34f), Color.Transparent), center, radius), radius, center)
        }.then(modifier)
    ) {
        // Only the layer moves, so the crystals are not redrawn every frame.
        AnvoMark(
            size, Modifier.graphicsLayer {
                val t = breath.value
                scaleX = 0.95f + 0.07f * t
                scaleY = 0.95f + 0.07f * t
                rotationZ = 10f * t
            }
        )
    }
}

/** The main action of a screen: a full-width gradient pill. */
@Composable
fun PillButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(MicBrush).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontWeight = FontWeight.SemiBold) }
}

/** The empty chat: the flower (tap to talk), the greeting, and three ways to start. */
@Composable
fun NewHome(
    name: String,
    first: String,
    message: String,
    onVoice: () -> Unit,
    onMorning: () -> Unit,
    onFirst: (String) -> Unit,
    onMessage: () -> Unit,
    onGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() > 0.5f
    val hour = remember { java.time.LocalTime.now().hour }
    val greeting = stringResource(if (hour in 4..11) R.string.hello_morning else R.string.hello_evening)
    BoxWithConstraints(modifier) {
        // Shrinks on short screens and while the keyboard is up; the rest scrolls.
        val flower = (maxHeight * 0.42f).coerceIn(96.dp, 240.dp)
        val talk = stringResource(R.string.cd_mic)
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BreathingFlower(flower, Modifier.clip(CircleShape).clickable(onClick = onVoice).semantics { contentDescription = talk })
            Text(
                if (name.isEmpty()) greeting else greeting + stringResource(R.string.hello_comma) + name,
                fontSize = 26.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)
            )
            Text(stringResource(R.string.home_starts), color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            val card = RoundedCornerShape(24.dp)
            Column(
                Modifier.fillMaxWidth().clip(card)
                    .background(
                        Brush.linearGradient(
                            if (light) listOf(Color(0xFFFFDCEB), Color(0xFFF4E6FA)) else listOf(Color(0xFF4A0F33), Color(0xFF1C0C22))
                        )
                    )
                    .border(BorderStroke(1.dp, if (light) Color(0xFFEDB8D3) else Color(0xFF5A1F45)), card)
                    .clickable(onClick = onMorning).padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Text(
                    stringResource(R.string.home_day_label), style = MaterialTheme.typography.labelMedium,
                    color = if (light) Color(0xFFA80F56) else Color(0xFFFF9BC0)
                )
                Text(stringResource(R.string.command_morning), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StartCard(Glyph.CHECK, colors.tertiary, first, Modifier.weight(1f).fillMaxHeight()) { onFirst(first) }
                StartCard(Glyph.NOTE, if (light) Color(0xFF1F6FC4) else Color(0xFF7DB7FF), message, Modifier.weight(1f).fillMaxHeight(), onMessage)
            }
            TextButton(onClick = onGuide) { Text(stringResource(R.string.commands_title)) }
        }
    }
}

@Composable
private fun StartCard(glyph: Glyph, ink: Color, label: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val card = RoundedCornerShape(24.dp)
    Column(
        modifier.clip(card).background(colors.surfaceContainer).border(1.dp, colors.outlineVariant, card)
            .clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LineIcon(glyph, ink)
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Thinking: the flower flips its arms as before, now in opal glass, inside an orbit.
 * While instructions are being read the orbit fills as a progress ring.
 */
@Composable
fun NewThinking(progress: Pair<Int, Int>?, seconds: Int?) {
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() > 0.5f
    val motion = rememberInfiniteTransition(label = "orbit")
    val angle = motion.animateFloat(0f, 360f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "angle")
    val track = if (light) Color(0xFFEFDFEA) else Color(0xFF2A1E2D)
    val rose = Color(0xFFFF5C97)
    val violet = Color(0xFF9B6BFF)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(232.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(232.dp)) {
                // A dim bed of light so the glass reads on a pale background too.
                val bed = size.minDimension / 2f
                drawCircle(
                    Brush.radialGradient(
                        listOf(lerp(violet, rose, 0.5f).copy(alpha = if (light) 0.20f else 0.30f), Color.Transparent), center, bed
                    ), bed, center
                )
                val stroke = 2.5.dp.toPx()
                val inset = stroke * 2
                val topLeft = Offset(inset, inset)
                val box = Size(size.width - inset * 2, size.height - inset * 2)
                drawCircle(track, box.width / 2f, center, style = Stroke(stroke))
                if (progress != null && progress.second > 0) {
                    val done = (progress.first.toFloat() / progress.second).coerceIn(0f, 1f)
                    drawArc(rose, -90f, 360f * done, false, topLeft, box, style = Stroke(stroke * 1.6f, cap = StrokeCap.Round))
                }
                // A comet going round: a fading tail and a bright head.
                rotate(angle.value) {
                    drawArc(
                        Brush.sweepGradient(0f to Color.Transparent, 0.25f to violet, center = center),
                        0f, 90f, false, topLeft, box, style = Stroke(stroke)
                    )
                    drawCircle(if (light) violet else Color.White, stroke * 1.4f, Offset(center.x, center.y + box.height / 2f))
                }
            }
            AnvoMark(216.dp, state = MarkState.THINKING, prism = true)
        }
        Text(
            stringResource(if (progress == null) R.string.thinking_label else R.string.thinking_reading_title),
            fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp)
        )
        if (progress != null) Text(
            stringResource(R.string.thinking_count, progress.first, progress.second, seconds ?: 0),
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant
        )
    }
}

/** The user's first letter in a round badge. */
@Composable
fun Initial(name: String) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(MicBrush),
        contentAlignment = Alignment.Center
    ) {
        if (name.isBlank()) LineIcon(Glyph.PERSON, Color.White)
        else Text(name.trim().take(1).uppercase(), color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}

/** A list card of the new design: raised surface with a hairline edge. */
@Composable
fun Modifier.card(radius: Int = 20): Modifier {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(radius.dp)
    return clip(shape).background(colors.surfaceContainer).border(1.dp, colors.outlineVariant, shape)
}

/** The colours that tell list sections and projects apart. */
val Accents = listOf(Color(0xFFFF5C97), Color(0xFF9B6BFF), Color(0xFF3E8FE8), Color(0xFFE8A23C), Color(0xFF22B07A), Color(0xFFC85BE8))

/** The header of an inner page: a round back button and a heavy title. */
@Composable
fun NewHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val back = stringResource(R.string.back)
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(back, onBack) { BackIcon(MaterialTheme.colorScheme.onBackground) }
        Text(
            title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
            maxLines = 2, modifier = Modifier.weight(1f).padding(start = 12.dp)
        )
    }
}

/** A rounded progress line; a plain box, so it looks the same on every version of the library. */
@Composable
fun ProgressLine(fraction: Float) {
    val track = if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color(0xFFEFDFEA) else Color(0xFF2A1E2D)
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.fillMaxWidth().height(8.dp).clip(shape).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(shape).background(Color(0xFFFF5C97)))
    }
}

/** Green for what is downloaded and checked. */
@Composable
fun readyColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color(0xFF10794C) else Color(0xFF8FE3BC)
