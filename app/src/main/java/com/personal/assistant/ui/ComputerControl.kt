package com.personal.assistant.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.assistant.R
import com.personal.assistant.net.HttpsTransport
import com.personal.assistant.net.Keys
import com.personal.assistant.net.Pairing
import com.personal.assistant.net.Remote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Commands for the user's computer: each shows what will happen there and waits for a yes. */
@Composable
fun ComputerControl(keys: Keys, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authenticate = rememberAuthenticator()
    val remote = remember { Remote(HttpsTransport { Pairing.pinFor(keys.get(Keys.PC_PIN), it) }, keys) }
    var input by remember { mutableStateOf("") }
    var card by remember { mutableStateOf<Remote.Card?>(null) }
    var status by remember { mutableStateOf<Remote.Status?>(null) }
    var problem by remember { mutableStateOf(0) }
    var sending by remember { mutableStateOf(false) }

    fun failed(e: Throwable) {
        problem = when ((e as? Remote.Refused)?.code) {
            0 -> R.string.control_not_ready
            401, 404 -> R.string.control_off
            409 -> R.string.control_busy
            422 -> R.string.control_unknown
            403 -> R.string.control_not_allowed
            else -> R.string.control_unreachable
        }
    }

    fun ask(text: String) {
        if (text.isBlank() || sending) return
        sending = true
        problem = 0
        status = null
        card = null
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { remote.ask(text) } }.onSuccess { card = it }.onFailure(::failed)
            sending = false
        }
    }

    fun decide(id: String, yes: Boolean) {
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { remote.decide(id, yes) } }.onFailure(::failed)
        }
    }

    // Follows the request until it is settled, whichever device settles it.
    LaunchedEffect(card?.id) {
        val id = card?.id ?: return@LaunchedEffect
        var misses = 0
        while (misses < 5) {
            delay(1200)
            val now = withContext(Dispatchers.IO) { runCatching { remote.status(id) } }.getOrNull()
            if (now == null) {
                misses++
                continue
            }
            misses = 0
            status = now
            if (now.state != "waiting" && now.state != "running") return@LaunchedEffect
        }
        problem = R.string.control_unreachable
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.control_title), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onClose) { Text(stringResource(R.string.back)) }
                }
                Text(stringResource(R.string.control_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = input, onValueChange = { input = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { ask(input) }, enabled = !sending) { Text(stringResource(R.string.control_send)) }
                    OutlinedButton(onClick = { ask("screenshot") }, enabled = !sending) { Text(stringResource(R.string.control_screen)) }
                }
                if (problem != 0) Text(stringResource(problem), color = MaterialTheme.colorScheme.error)
                card?.let { shown ->
                    val state = status?.state ?: "waiting"
                    Text(shown.question, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                    if (shown.exact.isNotEmpty()) Text(
                        shown.exact,
                        Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)
                    )
                    if (state == "waiting") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (shown.mayApprove) Button(onClick = {
                            // Without a screen lock there is nothing to check the finger against.
                            if (AppLock.possible(context)) authenticate { decide(shown.id, true) }
                            else problem = R.string.control_needs_lock
                        }) { Text(stringResource(R.string.control_yes)) }
                        else Text(stringResource(R.string.control_at_computer))
                        OutlinedButton(onClick = { decide(shown.id, false) }) { Text(stringResource(R.string.pair_no)) }
                    } else Text(
                        stringResource(
                            when (state) {
                                "running" -> R.string.control_running
                                "refused" -> R.string.control_refused
                                "expired" -> R.string.control_expired
                                else -> R.string.control_done
                            }
                        )
                    )
                    status?.result?.takeIf { it.isNotEmpty() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content))
                    }
                }
                status?.takeIf { it.image.isNotEmpty() }?.let { shot ->
                    val picture = remember(shot.image) {
                        runCatching {
                            val bytes = Base64.decode(shot.image, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }.getOrNull()
                    }
                    var size by remember { mutableStateOf(IntSize.Zero) }
                    if (picture != null) Image(
                        picture,
                        contentDescription = stringResource(R.string.control_screen),
                        modifier = Modifier.fillMaxWidth().aspectRatio(picture.width.toFloat() / picture.height)
                            .onSizeChanged { size = it }
                            .pointerInput(shot.image) {
                                detectTapGestures { at ->
                                    // A tap only asks: the click has its own card and its own yes.
                                    if (size.width > 0 && size.height > 0) {
                                        ask("click ${(at.x * shot.width / size.width).toInt()} ${(at.y * shot.height / size.height).toInt()}")
                                    }
                                }
                            }
                    )
                }
            }
        }
    }
}
