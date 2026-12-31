package com.personal.assistant.ui

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.assistant.R

/** Full-screen listening state: the mark breathes while the words appear. */
@Composable
fun ListeningView(words: String, processing: Boolean, onStop: () -> Unit, onCancel: () -> Unit) {
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        if (!Appearance.look.classic) {
            NewListening(words, processing, onStop, onCancel)
            return@Dialog
        }
        val pulse by rememberInfiniteTransition(label = "listen").animateFloat(
            0.94f, 1.04f, infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "pulse"
        )
        Column(
            Modifier.fillMaxSize().background(Color(0xFF0B070C)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            AnvoLogo(Modifier.fillMaxWidth(0.8f).graphicsLayer { scaleX = pulse; scaleY = pulse })
            Text(
                stringResource(if (processing) R.string.speech_processing else R.string.listening_title),
                color = Color(0xFFC9A35B), style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(12.dp))
            Text(words, color = Color(0xFFEDE6DA), textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(32.dp))
            Button(onClick = onStop, modifier = Modifier.height(48.dp)) { Text(stringResource(R.string.listening_done)) }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.card_cancel), color = Color(0xFFB3AAB4)) }
        }
    }
}

/** The new design: the flower in its halo, the words in a light hand, one large button. */
@Composable
private fun NewListening(words: String, processing: Boolean, onStop: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(colors.background).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(if (processing) R.string.speech_processing else R.string.listening_title),
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(top = 16.dp)
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            BreathingFlower(minOf(maxWidth, maxHeight, 320.dp))
        }
        // A long dictation scrolls instead of pushing the buttons off the screen.
        Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
            Text(
                words, fontSize = 22.sp, lineHeight = 36.sp, fontWeight = FontWeight.Light,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(24.dp))
        val done = stringResource(R.string.listening_done)
        val cancel = stringResource(R.string.card_cancel)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Box(
                Modifier.size(58.dp).clip(CircleShape).background(colors.secondaryContainer).clickable(onClick = onCancel)
                    .semantics { contentDescription = cancel },
                contentAlignment = Alignment.Center
            ) { PlusIcon(colors.onBackground, Modifier.size(22.dp).rotate(45f)) }
            Box(
                Modifier.size(84.dp).glow().clip(CircleShape).background(MicBrush).clickable(onClick = onStop)
                    .semantics { contentDescription = done },
                contentAlignment = Alignment.Center
            ) { LineIcon(Glyph.CHECK, Color.White, Modifier.size(34.dp)) }
            // Balances the row, so the large button stays in the middle.
            Spacer(Modifier.size(58.dp))
        }
        Spacer(Modifier.height(16.dp))
    }
}
