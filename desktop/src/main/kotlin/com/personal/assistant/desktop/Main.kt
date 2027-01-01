package com.personal.assistant.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.util.Properties
import kotlinx.coroutines.delay
import javax.imageio.ImageIO
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Image
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

// The phone's new design, in the same colours.
private val Light = lightColorScheme(
    primary = Color(0xFFB0105C), onPrimary = Color.White,
    background = Color(0xFFFBF6F9), onBackground = Color(0xFF1C0F1F),
    surface = Color.White, onSurface = Color(0xFF1C0F1F),
    surfaceVariant = Color.White, onSurfaceVariant = Color(0xFF5E4C61),
    outline = Color(0xFFD9C4D2), outlineVariant = Color(0xFFE8D9E3),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFD81B70), onPrimary = Color.White,
    background = Color(0xFF07030A), onBackground = Color(0xFFF6EFF4),
    surface = Color(0xFF100A13), onSurface = Color(0xFFF6EFF4),
    surfaceVariant = Color(0xFF160E1A), onSurfaceVariant = Color(0xFFB9AABB),
    outline = Color(0xFF3A2A3B), outlineVariant = Color(0xFF30222F),
)

private val home = File(System.getProperty("user.home"))
private val chatFile = File(home, ".anvo/chat.json")
private val actionLog = File(home, ".anvo/actions.log")

fun main() = application {
    val mind = remember { Mind() }
    val frame = rememberWindowState(size = DpSize(1100.dp, 750.dp))
    Window(onCloseRequest = { mind.close(); exitApplication() }, state = frame, title = "Anvo ${version()}") {
        LaunchedEffect(Unit) { this@Window.window.minimumSize = Dimension(860, 560) }
        MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Screen(mind) { away -> frame.isMinimized = away } }
            }
        }
    }
}

@Composable
private fun Screen(mind: Mind, stepAside: (Boolean) -> Unit) {
    // The last screenshot, until dismissed.
    var shot by remember { mutableStateOf<ImageBitmap?>(null) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val lines = remember { mutableStateListOf<Line>().apply { addAll(ChatStore.load(chatFile)) } }
    val apps = remember { Action.installedApps() }
    // Something asked for and not yet agreed to. Only one at a time.
    var waiting by remember { mutableStateOf<Action?>(null) }
    LaunchedEffect(Unit) { mind.loadSaved() }

    fun add(line: Line) {
        lines.add(line)
        ChatStore.save(chatFile, lines)
    }

    fun send(text: String) {
        add(Line(true, text))
        waiting = Action.parse(text, home, apps)
        if (waiting != null) return
        val known = Answers.known(text)
        if (known != null || !mind.ready) {
            add(Line(false, known ?: Answers.noModel(text)))
            return
        }
        busy = true
        scope.launch {
            add(Line(false, mind.ask(text)))
            busy = false
        }
    }

    fun decide(agreed: Boolean) {
        val action = waiting ?: return
        waiting = null
        Action.note(actionLog, action, agreed)
        if (!agreed) {
            add(Line(false, "لم أنفّذ شيئاً."))
            return
        }
        busy = true
        scope.launch {
            if (action.needsScreen) {
                shot = null
                stepAside(true)
                // The window takes a moment to go, and the one behind it to take the keyboard.
                delay(700)
            }
            val result = withContext(Dispatchers.IO) { runCatching { action.run() } }
            if (action.needsScreen) stepAside(false)
            if (action is Action.Screenshot && result.isSuccess) {
                shot = withContext(Dispatchers.IO) { runCatching { ImageIO.read(action.file).toComposeImageBitmap() }.getOrNull() }
            }
            add(Line(false, result.getOrElse { "تعذر: " + it.message.orEmpty() }))
            busy = false
        }
    }

    Row(Modifier.fillMaxSize()) {
        Surface(Modifier.width(320.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Side(mind, busy) {
                    lines.clear()
                    waiting = null
                    mind.forget()
                    ChatStore.save(chatFile, lines)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 780.dp).fillMaxSize().padding(16.dp)) {
                Talk(lines, Modifier.weight(1f))
                shot?.let { image ->
                    ScreenPicture(image, onPick = { x, y -> if (!busy) waiting = Action.Click(x, y) }, onClose = { shot = null })
                }
                waiting?.let { Approval(it, ::decide) }
                Composer(busy, ::send)
            }
        }
    }
}

/** The model and the two ways to the phone. */
@Composable
private fun Side(mind: Mind, busy: Boolean, onClear: () -> Unit) {
    val scope = rememberCoroutineScope()
    Text("Anvo", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
    Text(mind.status, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), maxLines = 6)
    Button(
        enabled = !mind.loading && !busy,
        onClick = { pickModel()?.let { file -> scope.launch { mind.load(file) } } },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("اختر نموذجاً") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("مشاركة مع الهاتف", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = mind.sharing, enabled = !mind.loading && !busy, onCheckedChange = { scope.launch { mind.share(it) } })
    }
    if (mind.sharing) SharingHelp(mind.shareKey)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("ربط في البيت برمز QR", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = mind.atHome, enabled = !mind.loading && !busy, onCheckedChange = { scope.launch { mind.linkAtHome(it) } })
    }
    if (mind.atHome) HomeHelp(mind.pairing, mind.linkProblem)
    Text(
        "أوامر على هذا الحاسوب، ولا ينفَّذ شيء قبل موافقتك:\n" +
            "افتح <برنامج أو موقع أو مسار>\nابحث عن ملف <اسم>\nاقرأ ملف <مسار>\n" +
            "أنشئ مجلد <مسار>\nانقل <مسار> إلى <مسار>\nانسخ <مسار> إلى <مسار>\nأعد تسمية <مسار> إلى <اسم>\nاحذف <مسار>\n" +
            "البرامج المفتوحة\nأغلق <برنامج>\nنفّذ أمر <أمر PowerShell>\n" +
            "صورة الشاشة\nانقر <x> <y>\nاكتب في النافذة <نص>\nاضغط <ctrl+s>",
        style = MaterialTheme.typography.bodySmall,
    )
    TextButton(enabled = !busy, onClick = onClear) { Text("مسح المحادثة") }
}

@Composable
private fun Talk(lines: List<Line>, modifier: Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.animateScrollToItem(lines.lastIndex) }
    // Arabic and English lines each read in their own direction.
    val own = LocalTextStyle.current.copy(textDirection = TextDirection.Content)
    LazyColumn(modifier.fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(lines) { line ->
            Box(Modifier.fillMaxWidth(), contentAlignment = if (line.mine) Alignment.CenterStart else Alignment.CenterEnd) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (line.mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.widthIn(max = 620.dp),
                ) {
                    SelectionContainer { Text(line.text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = own) }
                }
            }
        }
    }
}

/** The screenshot, small. A tap on it asks for a click at the same place on the screen. */
@Composable
private fun ScreenPicture(image: ImageBitmap, onPick: (Int, Int) -> Unit, onClose: () -> Unit) {
    var shown by remember { mutableStateOf(IntSize.Zero) }
    // A screen is read left to right whatever the window's language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                image,
                contentDescription = "صورة الشاشة",
                modifier = Modifier.heightIn(max = 300.dp)
                    .aspectRatio(image.width.toFloat() / image.height, matchHeightConstraintsFirst = true)
                    .onSizeChanged { shown = it }
                    .pointerInput(image) {
                        detectTapGestures { at ->
                            if (shown.width > 0 && shown.height > 0) {
                                onPick((at.x * image.width / shown.width).toInt(), (at.y * image.height / shown.height).toInt())
                            }
                        }
                    },
            )
            TextButton(onClick = onClose) { Text("إخفاء الصورة") }
        }
    }
}

/** What will be done, in full, and the two answers. Nothing happens without the first. */
@Composable
private fun Approval(action: Action, decide: (Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(action.question(), style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
            // Apart from the sentence, so that right-to-left text cannot reorder a path or a command.
            if (action.exact.isNotEmpty()) SelectionContainer {
                Text(
                    action.exact,
                    Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(max = 160.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                )
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { decide(true) }) { Text("نفّذ") }
                OutlinedButton(onClick = { decide(false) }) { Text("إلغاء") }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Composer(busy: Boolean, onSend: (String) -> Unit) {
    var input by remember { mutableStateOf("") }
    val own = LocalTextStyle.current.copy(textDirection = TextDirection.Content)

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || busy) return
        input = ""
        onSend(text)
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
        Button(onClick = { send() }, enabled = !busy, modifier = Modifier.padding(start = 8.dp)) { Text(if (busy) "يعمل…" else "إرسال") }
    }
}
