package com.personal.assistant.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.assistant.R
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

private const val KEPT_LINES = 3000
private const val SHARED_CHARS = 100_000 // the clipboard and share sheet refuse very large texts

/**
 * Temporary: the app's own logcat, live, like a terminal. An app can read only its own lines, so this needs
 * no permission. Lines of a run that crashed stay until Android drops them.
 */
@Composable
fun DebugLogScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val incoming = remember { ConcurrentLinkedQueue<String>() }
    val lines = remember { mutableStateListOf<String>() }
    val listState = rememberLazyListState()

    DisposableEffect(Unit) {
        var process: Process? = null
        try {
            process = ProcessBuilder("logcat", "-v", "time", "AnvoLlama:V", "*:W").redirectErrorStream(true).start()
            val reader = process.inputStream.bufferedReader()
            thread(isDaemon = true) { runCatching { reader.forEachLine { incoming.add(it) } } }
        } catch (e: Exception) {
            incoming.add("logcat: ${e.message}")
        }
        onDispose { process?.destroy() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val fresh = generateSequence { incoming.poll() }.toList()
            if (fresh.isNotEmpty()) {
                // Follow the end, unless the user scrolled up to read.
                val atEnd = !listState.canScrollForward
                lines.addAll(fresh)
                if (lines.size > KEPT_LINES) lines.removeRange(0, lines.size - KEPT_LINES)
                if (atEnd) listState.scrollToItem(lines.lastIndex)
            }
            delay(300)
        }
    }

    fun text() = lines.joinToString("\n").takeLast(SHARED_CHARS)

    Column(Modifier.fillMaxSize().background(Color.Black).padding(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onClose) { Text(stringResource(R.string.back)) }
            TextButton(onClick = { clipboard.setText(AnnotatedString(text())) }) { Text(stringResource(R.string.copy)) }
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text())
                context.startActivity(Intent.createChooser(send, null))
            }) { Text(stringResource(R.string.debug_share)) }
            TextButton(onClick = {
                runCatching { ProcessBuilder("logcat", "-c").start() }
                lines.clear()
            }) { Text(stringResource(R.string.debug_clear)) }
        }
        Text(stringResource(R.string.debug_note), color = Color.Gray, fontSize = 11.sp)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                items(lines) {
                    Text(it, color = Color(0xFF7CFC7C), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
                }
            }
        }
    }
}
