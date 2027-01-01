package com.personal.assistant.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.util.Properties
import kotlinx.coroutines.launch

private data class Line(val mine: Boolean, val text: String)

private fun version(): String {
    val stream = Line::class.java.getResourceAsStream("/version.properties") ?: return ""
    return stream.use { Properties().apply { load(it) } }.getProperty("VERSION_NAME", "")
}

/** What to do once, on both devices, for the phone to use this computer's model. */
@Composable
private fun SharingHelp(key: String) {
    val clipboard = LocalClipboardManager.current
    SelectionContainer {
        Text(
            "١. ثبّت Tailscale على الحاسوب والهاتف بالحساب نفسه.\n" +
                "٢. في موجّه الأوامر، مرة واحدة: tailscale serve --bg ${LocalModel.SHARE_PORT}\n" +
                "٣. انسخ العنوان الذي يظهر وأضف /v1، وضعه في الهاتف: الإعدادات، الاتصال، حاسوبي.\n" +
                "٤. انسخ المفتاح إلى خانة مفتاح الحاسوب. لا تشاركه.",
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
        )
    }
    TextButton(onClick = { clipboard.setText(AnnotatedString(key)) }) { Text("انسخ المفتاح") }
}

/** The code the phone scans. It holds the key, so it stays hidden until asked for. */
@Composable
private fun HomeHelp(code: String, problem: String) {
    val clipboard = LocalClipboardManager.current
    var shown by remember { mutableStateOf(false) }
    if (problem.isNotEmpty()) Text(problem, style = MaterialTheme.typography.bodySmall)
    if (code.isEmpty()) {
        if (problem.isEmpty()) Text("حمّل نموذجاً ليظهر الرمز.", style = MaterialTheme.typography.bodySmall)
        return
    }
    Text(
        "امسح الرمز بكاميرا الهاتف، أو انسخه إلى: الإعدادات، الاتصال، حاسوبي، رمز الربط. إن سألك ويندوز عن الجدار الناري فاسمح للشبكات الخاصة. لا ترسل الرمز لأحد.",
        style = MaterialTheme.typography.bodySmall,
    )
    Row {
        TextButton(onClick = { shown = !shown }) { Text(if (shown) "أخفِ الرمز" else "أظهر الرمز") }
        TextButton(onClick = { clipboard.setText(AnnotatedString(code)) }) { Text("انسخ رمز الربط") }
    }
    if (shown) QrCode(code, Modifier.size(260.dp))
}

private fun pickModel(): File? {
    val dialog = FileDialog(null as Frame?, "GGUF", FileDialog.LOAD)
    // Windows ignores filename filters in this dialog but honours a pattern typed as the file name.
    dialog.file = "*.gguf"
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}

fun main() = application {
    val mind = remember { Mind() }
    Window(onCloseRequest = { mind.close(); exitApplication() }, title = "Anvo ${version()}") {
        val crimson = Color(0xFFB3123A)
        val colors = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFFFF5C7A))
        else lightColorScheme(primary = crimson)
        MaterialTheme(colorScheme = colors) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Surface(Modifier.fillMaxSize()) { Chat(mind) }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Chat(mind: Mind) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { mind.loadSaved() }
    val lines = remember { mutableStateListOf<Line>() }
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    // Arabic and English lines each read in their own direction.
    val own = LocalTextStyle.current.copy(textDirection = TextDirection.Content)

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || busy) return
        lines.add(Line(true, text))
        input = ""
        val known = Answers.known(text)
        if (known != null || !mind.ready) {
            lines.add(Line(false, known ?: Answers.noModel(text)))
            return
        }
        busy = true
        scope.launch {
            lines.add(Line(false, mind.ask(text)))
            busy = false
        }
    }
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.animateScrollToItem(lines.lastIndex) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(mind.status, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), maxLines = 4)
            TextButton(
                enabled = !mind.loading && !busy,
                onClick = { pickModel()?.let { file -> scope.launch { mind.load(file) } } },
            ) { Text("اختر نموذجاً") }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("مشاركة مع الهاتف", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = mind.sharing, enabled = !mind.loading && !busy, onCheckedChange = { scope.launch { mind.share(it) } })
        }
        if (mind.sharing) SharingHelp(mind.shareKey)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("ربط في البيت برمز QR", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = mind.atHome, enabled = !mind.loading && !busy, onCheckedChange = { scope.launch { mind.linkAtHome(it) } })
        }
        if (mind.atHome) HomeHelp(mind.pairing, mind.linkProblem)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(lines) { line ->
                Box(Modifier.fillMaxWidth(), contentAlignment = if (line.mine) Alignment.CenterStart else Alignment.CenterEnd) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (line.mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.widthIn(max = 560.dp),
                    ) {
                        SelectionContainer { Text(line.text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = own) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                textStyle = own,
                placeholder = { Text("اكتب هنا") },
                modifier = Modifier.weight(1f).onPreviewKeyEvent {
                    if (it.key != Key.Enter) false
                    else {
                        if (it.type == KeyEventType.KeyDown) send()
                        true
                    }
                },
            )
            Button(onClick = { send() }, enabled = !busy, modifier = Modifier.padding(start = 8.dp)) { Text(if (busy) "يكتب…" else "إرسال") }
        }
    }
}
