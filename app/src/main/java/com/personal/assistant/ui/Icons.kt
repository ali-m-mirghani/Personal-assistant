package com.personal.assistant.ui

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

// Small icons drawn with Canvas, so no icon library is needed.

@Composable
fun MenuIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) = Canvas(modifier) {
    val sw = size.width * 0.09f
    val x1 = size.width * 0.15f
    val x2 = size.width * 0.85f
    for (f in listOf(0.28f, 0.5f, 0.72f)) {
        drawLine(color, Offset(x1, size.height * f), Offset(x2, size.height * f), sw, StrokeCap.Round)
    }
}

@Composable
fun BackIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier) {
        val sw = size.width * 0.09f
        val w = size.width
        val h = size.height
        scale(if (rtl) -1f else 1f, 1f) {
            drawLine(color, Offset(w * 0.85f, h * 0.5f), Offset(w * 0.15f, h * 0.5f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.15f, h * 0.5f), Offset(w * 0.45f, h * 0.2f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.15f, h * 0.5f), Offset(w * 0.45f, h * 0.8f), sw, StrokeCap.Round)
        }
    }
}

@Composable
fun MicIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val sw = w * 0.09f
    drawRoundRect(
        color,
        topLeft = Offset(w * 0.36f, h * 0.08f),
        size = Size(w * 0.28f, h * 0.5f),
        cornerRadius = CornerRadius(w * 0.14f)
    )
    drawArc(
        color,
        startAngle = 0f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(w * 0.22f, h * 0.28f),
        size = Size(w * 0.56f, h * 0.44f),
        style = Stroke(sw, cap = StrokeCap.Round)
    )
    drawLine(color, Offset(w * 0.5f, h * 0.72f), Offset(w * 0.5f, h * 0.9f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.35f, h * 0.9f), Offset(w * 0.65f, h * 0.9f), sw, StrokeCap.Round)
}

@Composable
fun SendIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val sw = w * 0.1f
    drawLine(color, Offset(w * 0.5f, h * 0.8f), Offset(w * 0.5f, h * 0.22f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.5f, h * 0.22f), Offset(w * 0.26f, h * 0.46f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.5f, h * 0.22f), Offset(w * 0.74f, h * 0.46f), sw, StrokeCap.Round)
}

@Composable
fun SpeakerIcon(on: Boolean, color: Color, modifier: Modifier = Modifier.size(22.dp)) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val sw = w * 0.08f
    val body = Path().apply {
        moveTo(w * 0.12f, h * 0.4f)
        lineTo(w * 0.32f, h * 0.4f)
        lineTo(w * 0.52f, h * 0.22f)
        lineTo(w * 0.52f, h * 0.78f)
        lineTo(w * 0.32f, h * 0.6f)
        lineTo(w * 0.12f, h * 0.6f)
        close()
    }
    drawPath(body, color)
    if (on) {
        drawArc(
            color, startAngle = -45f, sweepAngle = 90f, useCenter = false,
            topLeft = Offset(w * 0.4f, h * 0.34f), size = Size(w * 0.32f, h * 0.32f),
            style = Stroke(sw, cap = StrokeCap.Round)
        )
        drawArc(
            color, startAngle = -45f, sweepAngle = 90f, useCenter = false,
            topLeft = Offset(w * 0.3f, h * 0.2f), size = Size(w * 0.6f, h * 0.6f),
            style = Stroke(sw, cap = StrokeCap.Round)
        )
    } else {
        drawLine(color, Offset(w * 0.68f, h * 0.38f), Offset(w * 0.9f, h * 0.62f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.9f, h * 0.38f), Offset(w * 0.68f, h * 0.62f), sw, StrokeCap.Round)
    }
}

@Composable
fun StarburstIcon(color: Color, size: Dp = 40.dp) = Canvas(Modifier.size(size)) {
    val c = Offset(this.size.width / 2f, this.size.height / 2f)
    val r1 = this.size.width * 0.12f
    val r2 = this.size.width * 0.48f
    for (i in 0 until 8) {
        val a = Math.toRadians(i * 45.0)
        val dx = cos(a).toFloat()
        val dy = sin(a).toFloat()
        drawLine(
            color,
            Offset(c.x + dx * r1, c.y + dy * r1),
            Offset(c.x + dx * r2, c.y + dy * r2),
            this.size.width * 0.09f,
            StrokeCap.Round
        )
    }
}

/** A 48dp tappable area with an accessibility label. */
@Composable
fun IconSlot(description: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) { content() }
}

/** A 40dp round button, used for the microphone and send actions. */
@Composable
fun CircleButton(
    background: Color,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    brush: Brush? = null,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .then(if (brush != null) Modifier.glow() else Modifier)
            .clip(CircleShape)
            .then(if (brush != null) Modifier.background(brush) else Modifier.background(background))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
fun CopyIcon(color: Color, modifier: Modifier = Modifier.size(16.dp)) = Canvas(modifier) {
    val w = size.width
    val stroke = Stroke(w * 0.09f)
    drawRoundRect(color, Offset(w * 0.34f, w * 0.34f), Size(w * 0.56f, w * 0.56f), CornerRadius(w * 0.12f), style = stroke)
    drawLine(color, Offset(w * 0.14f, w * 0.14f), Offset(w * 0.66f, w * 0.14f), w * 0.09f, StrokeCap.Round)
    drawLine(color, Offset(w * 0.14f, w * 0.14f), Offset(w * 0.14f, w * 0.66f), w * 0.09f, StrokeCap.Round)
}

@Composable
fun PlusIcon(color: Color, modifier: Modifier = Modifier.size(20.dp)) = Canvas(modifier) {
    val w = size.width
    drawLine(color, Offset(w * 0.5f, w * 0.15f), Offset(w * 0.5f, w * 0.85f), w * 0.1f, StrokeCap.Round)
    drawLine(color, Offset(w * 0.15f, w * 0.5f), Offset(w * 0.85f, w * 0.5f), w * 0.1f, StrokeCap.Round)
}

/** Online mode. */
@Composable
fun GlobeIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    val line = Stroke(w * 0.08f)
    drawCircle(color, radius = w * 0.4f, style = line)
    drawOval(color, topLeft = Offset(w * 0.31f, h * 0.1f), size = Size(w * 0.38f, h * 0.8f), style = line)
    drawLine(color, Offset(w * 0.1f, h * 0.5f), Offset(w * 0.9f, h * 0.5f), w * 0.08f)
}

/** Web search mode. */
@Composable
fun SearchIcon(color: Color, modifier: Modifier = Modifier.size(22.dp)) = Canvas(modifier) {
    val w = size.width
    val h = size.height
    drawCircle(color, radius = w * 0.27f, center = Offset(w * 0.43f, h * 0.43f), style = Stroke(w * 0.1f))
    drawLine(color, Offset(w * 0.63f, h * 0.63f), Offset(w * 0.86f, h * 0.86f), w * 0.1f, StrokeCap.Round)
}

@Composable
fun StopIcon(color: Color, modifier: Modifier = Modifier.size(18.dp)) = Canvas(modifier) {
    drawRect(color, topLeft = Offset(size.width * 0.2f, size.height * 0.2f), size = size * 0.6f)
}

/** A padlock, for the private chat. */
/** An eye, crossed out while amounts are hidden. */
@Composable
fun EyeIcon(hidden: Boolean, color: Color, modifier: Modifier = Modifier.size(20.dp)) = Canvas(modifier) {
    val w = size.width
    drawOval(color, Offset(w * 0.08f, w * 0.27f), Size(w * 0.84f, w * 0.46f), style = Stroke(w * 0.09f))
    drawCircle(color, w * 0.11f, Offset(w * 0.5f, w * 0.5f))
    if (hidden) drawLine(color, Offset(w * 0.15f, w * 0.85f), Offset(w * 0.85f, w * 0.15f), w * 0.09f, StrokeCap.Round)
}

/** A round button that records only while it is held; a screen reader's click starts and stops it. */
@Composable
fun HoldButton(
    background: Color, description: String, onStart: () -> Unit, onEnd: () -> Unit, brush: Brush? = null,
    content: @Composable () -> Unit
) {
    val start by rememberUpdatedState(onStart)
    val end by rememberUpdatedState(onEnd)
    var toggled by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(40.dp)
            .then(if (brush != null) Modifier.glow() else Modifier)
            .clip(CircleShape)
            .then(if (brush != null) Modifier.background(brush) else Modifier.background(background))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    start()
                    try {
                        tryAwaitRelease()
                    } finally {
                        end()
                    }
                })
            }
            .semantics {
                contentDescription = description
                onClick { toggled = !toggled; if (toggled) start() else end(); true }
            },
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
fun PrivateIcon(color: Color, modifier: Modifier = Modifier.size(20.dp)) = Canvas(modifier) {
    val w = size.width
    drawArc(color, 180f, 180f, false, Offset(w * 0.3f, w * 0.12f), Size(w * 0.4f, w * 0.5f), style = Stroke(w * 0.09f))
    drawRect(color, topLeft = Offset(w * 0.2f, w * 0.45f), size = Size(w * 0.6f, w * 0.43f))
}
