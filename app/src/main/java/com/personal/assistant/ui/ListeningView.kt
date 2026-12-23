package com.personal.assistant.ui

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
