package com.personal.assistant.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personal.assistant.R

/** What a chat in the list is doing: nothing, being answered, or answered and not yet seen. */
enum class ChatState { IDLE, WORKING, DONE }

/** A blinking grey dot while the answer is being written, a steady blue one once it waits to be read. */
@Composable
fun ChatDot(state: ChatState) {
    if (state == ChatState.IDLE) return
    val working = state == ChatState.WORKING
    val label = stringResource(if (working) R.string.chat_working else R.string.chat_done)
    val color = if (working) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF5AA9E6)
    var dot = Modifier.size(10.dp).semantics { contentDescription = label }
    if (working) {
        val alpha = rememberInfiniteTransition(label = "chat").animateFloat(
            initialValue = 1f, targetValue = 0.2f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "blink"
        )
        // Read while drawing, so blinking redraws the dot without recomposing the list.
        dot = dot.graphicsLayer { this.alpha = alpha.value }
    }
    Box(dot.background(color, CircleShape))
}
