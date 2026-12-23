package com.personal.assistant.ui

import android.animation.ValueAnimator
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.personal.assistant.R

/** The rendered mark. Screen blending drops its black backdrop on dark backgrounds. */
@Composable
fun AnvoLogo(modifier: Modifier = Modifier) {
    val image = ImageBitmap.imageResource(R.drawable.anvo_logo)
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    Canvas(modifier.aspectRatio(1f)) {
        if (light) drawCircle(Color(0xFF0B070C))
        logo(image, BlendMode.Screen)
    }
}

private fun DrawScope.logo(image: ImageBitmap, mode: BlendMode, alpha: Float = 1f) {
    drawImage(
        image, dstOffset = IntOffset.Zero,
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        alpha = alpha, blendMode = mode, filterQuality = FilterQuality.Medium
    )
}

/** Shows the opening animation once, above [content]. */
@Composable
fun LaunchGate(enabled: Boolean, content: @Composable () -> Unit) {
    var done by rememberSaveable { mutableStateOf(!enabled || !ValueAnimator.areAnimatorsEnabled()) }
    Box(Modifier.fillMaxSize()) {
        content()
        if (!done) Opening { done = true }
    }
}

/** Light ignites at the centre, then the crystals open outward. Tap to skip. */
@Composable
private fun Opening(onDone: () -> Unit) {
    val image = ImageBitmap.imageResource(R.drawable.anvo_logo)
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        time.animateTo(2f, tween(3600, easing = LinearEasing))
        onDone()
    }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable { onDone() }, Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val t = time.value
            val x = ((t - 0.25f) / 1.7f).coerceIn(0f, 1f)
            val k = 1f - (1f - x) * (1f - x) * (1f - x)
            val unit = size.width / 944f
            val radius = (30f + k * 700f) * unit
            val appear = (t / 0.3f).coerceIn(0f, 1f)
            drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), Paint())
            rotate(-(1f - k) * 12f) { scale(0.9f + 0.1f * k) { logo(image, BlendMode.SrcOver, appear) } }
            drawRect(
                Brush.radialGradient(0.55f to Color.Black, 1f to Color.Transparent, center = center, radius = radius),
                blendMode = BlendMode.DstIn
            )
            drawContext.canvas.restore()
            val flash = appear * (1f - ((t - 0.3f) / 1.1f).coerceIn(0f, 1f))
            val glow = (90f + 260f * k) * unit
            drawCircle(
                Brush.radialGradient(
                    0f to Color(0xFFFFE1F0).copy(alpha = flash),
                    0.2f to Color(0xFFB8237F).copy(alpha = flash * 0.6f),
                    1f to Color.Transparent, center = center, radius = glow
                ),
                glow, center, blendMode = BlendMode.Plus
            )
        }
    }
}
