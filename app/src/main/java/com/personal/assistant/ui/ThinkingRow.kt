package com.personal.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.local.ReadingProgress
import androidx.compose.runtime.collectAsState

/** The mark flipping its arms while a reply is being prepared. */
@Composable
fun ThinkingRow() {
    val reading by ReadingProgress.state.collectAsState()
    if (!Appearance.look.classic) {
        NewThinking(reading?.let { it.done to it.total }, reading?.seconds)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AnvoMark(96.dp, state = MarkState.THINKING)
        val at = reading
        Text(
            if (at == null) stringResource(R.string.thinking_label)
            else stringResource(R.string.thinking_reading, at.done, at.total, at.seconds), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
