package com.personal.assistant.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.pow

/** What the assistant is doing; the mark shows it. */
enum class MarkState { IDLE, LISTENING, THINKING, ANSWERING }

/** One crystal on a spoke: distance from the centre, half length, half width (the mark has radius 475). */
private class Gem(val r: Float, val a: Float, val b: Float)

/** Under 96 dp the fine crystals turn to noise, so a resting small mark is flat: only the ring and one tip. */
private val SMALL_OUTER = listOf(Gem(272f, 66f, 72f), Gem(400f, 58f, 34f))

private class Shades(val deep: Color, val mid: Color, val bright: Color, val light: Color)

private val CRIMSON = Shades(Color(0xFF5C1040), Color(0xFF8E1A68), Color(0xFFB8237F), Color(0xFFE066B0))
private val VIOLET = Shades(Color(0xFF2B0A45), Color(0xFF522380), Color(0xFF7A3FB0), Color(0xFFB07AE6))
private val ONLINE = Color(0xFF5AA9E6)

/** Dark, middle and lit colour of the 3D crystals. */
private val CRIMSON_3D = listOf(Color(0xFF3D0A2E), Color(0xFFB8237F), Color(0xFFF7B6E0))
private val VIOLET_3D = listOf(Color(0xFF23083A), Color(0xFF7A3FB0), Color(0xFFD6B8FA))

/** Seconds for one full flip while thinking, and for finishing it afterwards. */
private const val TURN_SECONDS = 7f
private const val SETTLE_SECONDS = 1.5f

/**
 * The Anvo mark: twelve spokes of cut crystals around a lit core.
 * [alive] makes the core breathe while idle; small static marks leave it off to save battery.
 */
@Composable
fun AnvoMark(
    size: Dp,
    modifier: Modifier = Modifier,
    state: MarkState = MarkState.IDLE,
    online: Boolean = false,
    alive: Boolean = false,
    /** Glass crystals with colours travelling round the flower, instead of one colour. */
    prism: Boolean = false
) {
    val target = if (state == MarkState.THINKING) VIOLET else CRIMSON
    val deep by animateColorAsState(target.deep, tween(600), label = "deep")
    val mid by animateColorAsState(target.mid, tween(600), label = "mid")
    val bright by animateColorAsState(target.bright, tween(600), label = "bright")
    val light by animateColorAsState(target.light, tween(600), label = "light")

    val still = remember { mutableStateOf(0f) }
    val pulse: State<Float>
    if (alive || state != MarkState.IDLE) {
        val motion = rememberInfiniteTransition(label = "mark")
        val beat = when (state) {
            MarkState.LISTENING -> 650
            MarkState.ANSWERING -> 900
            else -> 2400
        }
        pulse = motion.animateFloat(
            0f, 1f, infiniteRepeatable(tween(beat, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse"
        )
    } else {
        pulse = still
    }

    // The arms flip while thinking; afterwards the current flip is finished quickly and the mark rests.
    var turn by remember { mutableFloatStateOf(0f) }
    var hue by remember { mutableFloatStateOf(0f) }
    val thinking = state == MarkState.THINKING
    LaunchedEffect(thinking) {
        if ((coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) == 0f) {
            turn = 0f
            return@LaunchedEffect
        }
        var last = withFrameNanos { it }
        while (thinking || turn > 0f) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            val next = turn + dt / if (thinking) TURN_SECONDS else SETTLE_SECONDS
            turn = if (thinking) next % 1f else if (next >= 1f) 0f else next
            if (prism) hue = (hue + dt / HUE_SECONDS) % 1f
        }
    }
    val violet by animateFloatAsState(if (thinking) 1f else 0f, tween(600), label = "violet")
    val geometry = remember { MarkGeometry() }
    val facePath = remember { Path() }

    val detailed = size >= 96.dp
    Canvas(modifier.size(size)) {
        val shades = Shades(deep, mid, bright, light)
        val unit = this.size.minDimension / 2f / 480f
        val p = pulse.value
        val glow = unit * (150f + 90f * p)
        drawCircle(Brush.radialGradient(listOf(bright.copy(alpha = 0.55f), Color.Transparent), center, glow), glow, center)

        val wave = if (state == MarkState.LISTENING) 1f - 0.05f * p else 1f
        // Large marks are always 3D; small ones stay flat and simple until they have to flip.
        if (detailed || turn > 0f) {
            // Ease each full turn so the arms settle before the next one.
            geometry.build((turn * turn * (3f - 2f * turn)).toDouble())
            val colors = CRIMSON_3D.indices.map { lerp(CRIMSON_3D[it], VIOLET_3D[it], violet) }
            val crystalUnit = this.size.minDimension / 1060f
            val opal = if (prism) hue else null
            scale(wave) { crystals(geometry, facePath, crystalUnit, colors, opal) }
        } else {
            scale(wave) { spokes(SMALL_OUTER, unit, shades) }
            core(unit * 120f, light, p)
        }
        if (online) drawCircle(ONLINE, unit * 46f, Offset(center.x + unit * 390f, center.y + unit * 390f))
    }
}

private val OPAL = listOf(Color(0xFFFF4D8D), Color(0xFF9B6BFF), Color(0xFF5FA8FF), Color(0xFFC85BE8), Color(0xFFFFA65C))
private const val HUE_SECONDS = 6f

/** The opal colour at [at] turns round the wheel. */
private fun opal(at: Float): Color {
    val x = (at - kotlin.math.floor(at)) * OPAL.size
    val i = x.toInt() % OPAL.size
    return lerp(OPAL[i], OPAL[(i + 1) % OPAL.size], x - x.toInt())
}

private fun DrawScope.crystals(shape: MarkGeometry, path: Path, unit: Float, colors: List<Color>, hue: Float? = null) {
    val (dark, middle, lit) = colors
    val rim = Stroke((unit * 1.6f).coerceAtLeast(0.5f), join = StrokeJoin.Round)
    val edge = lit.copy(alpha = 0.5f)
    val p = shape.points
    translate(center.x, center.y) {
        for (face in shape.order) {
            val at = face * 6
            path.rewind()
            path.moveTo(p[at] * unit, p[at + 1] * unit)
            path.lineTo(p[at + 2] * unit, p[at + 3] * unit)
            path.lineTo(p[at + 4] * unit, p[at + 5] * unit)
            path.close()
            val d = shape.light[face]
            var deepest = dark
            var body = middle
            var shine = lit
            var line = edge
            if (hue != null) {
                // Every arm has its own place on the wheel.
                body = opal(hue + (face / (MarkGeometry.FACES / 12)) / 12f)
                deepest = lerp(body, Color(0xFF12041F), 0.72f)
                shine = lerp(body, Color.White, 0.82f)
                line = shine.copy(alpha = 0.75f)
            }
            val color = if (d < 0.6f) lerp(deepest, body, d / 0.6f)
            else lerp(body, shine, ((d - 0.6f) / 0.4f).coerceAtMost(1f).pow(1.5f))
            // Opal is glassier: the faces behind show through.
            val solid = if (hue != null) 0.80f else 0.92f
            drawPath(path, color.copy(alpha = if (shape.back[face]) (if (hue != null) 0.38f else 0.55f) else solid))
            drawPath(path, line, style = rim)
        }
    }
}

private fun DrawScope.spokes(gems: List<Gem>, unit: Float, s: Shades) {
    val rim = Stroke((unit * 3f).coerceAtLeast(0.5f))
    for (i in 0 until 12) {
        rotate(i * 30f) {
            for (g in gems) {
                val c = Offset(center.x, center.y - g.r * unit)
                val top = Offset(c.x, c.y - g.a * unit)
                val right = Offset(c.x + g.b * unit, c.y)
                val bottom = Offset(c.x, c.y + g.a * unit)
                val left = Offset(c.x - g.b * unit, c.y)
                // Four facets, lit from the upper left of each spoke.
                facet(top, right, c, s.bright)
                facet(right, bottom, c, s.deep)
                facet(bottom, left, c, s.mid)
                facet(left, top, c, s.light)
                val edge = Path().apply {
                    moveTo(top.x, top.y); lineTo(right.x, right.y); lineTo(bottom.x, bottom.y); lineTo(left.x, left.y); close()
                }
                drawPath(edge, s.light.copy(alpha = 0.8f), style = rim)
            }
        }
    }
}

private fun DrawScope.facet(a: Offset, b: Offset, c: Offset, color: Color) {
    val path = Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close() }
    drawPath(path, color)
}

private fun DrawScope.core(radius: Float, color: Color, pulse: Float) {
    for (i in 0 until 12) {
        rotate(i * 30f + 15f) {
            val ray = Path().apply {
                moveTo(center.x - radius * 0.14f, center.y)
                lineTo(center.x, center.y - radius)
                lineTo(center.x + radius * 0.14f, center.y)
                close()
            }
            drawPath(ray, color)
        }
    }
    drawCircle(Color.White, radius * (0.28f + 0.08f * pulse), center)
}
