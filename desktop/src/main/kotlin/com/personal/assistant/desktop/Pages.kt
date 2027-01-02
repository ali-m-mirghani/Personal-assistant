package com.personal.assistant.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlinx.coroutines.launch
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What to do once, on both devices, for the phone to use this computer's model. */
@Composable
fun SharingHelp(key: String, controlKey: String?) {
    val clipboard = LocalClipboardManager.current
    SelectionContainer {
        Text(
            tr("١. ثبّت Tailscale على الحاسوب والهاتف بالحساب نفسه.\n", "1. Install Tailscale on the computer and the phone with the same account.\n") +
                tr("٢. في موجّه الأوامر، مرة واحدة: tailscale serve --bg ${if (controlKey == null) LocalModel.SHARE_PORT else HomeLink.DOOR}\n", "2. In a command prompt, once: tailscale serve --bg ${if (controlKey == null) LocalModel.SHARE_PORT else HomeLink.DOOR}\n") +
                tr("٣. انسخ العنوان الذي يظهر وأضف /v1، وضعه في الهاتف: الإعدادات، الاتصال، حاسوبي.\n", "3. Copy the address shown, add /v1, and enter it on the phone: Settings, Online, My computer.\n") +
                tr("٤. انسخ المفتاح إلى خانة مفتاح الحاسوب. لا تشاركه.", "4. Copy the key into the computer key field. Do not share it."),
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
        )
    }
    TextButton(onClick = { clipboard.setText(AnnotatedString(key)) }) { Text(tr("انسخ المفتاح", "Copy key")) }
    if (controlKey != null) TextButton(onClick = { clipboard.setText(AnnotatedString(controlKey)) }) { Text(tr("انسخ مفتاح التحكم", "Copy control key")) }
}

/** The code the phone scans. It holds the key, so it stays hidden until asked for. */
@Composable
fun HomeHelp(code: String, problem: String) {
    val clipboard = LocalClipboardManager.current
    var shown by remember { mutableStateOf(false) }
    if (problem.isNotEmpty()) Text(problem, style = MaterialTheme.typography.bodySmall)
    if (code.isEmpty()) {
        if (problem.isEmpty()) Text(tr("حمّل نموذجاً ليظهر الرمز.", "Load a model to show the code."), style = MaterialTheme.typography.bodySmall)
        return
    }
    Text(
        tr("امسح الرمز بكاميرا الهاتف، أو انسخه إلى: الإعدادات، الاتصال، حاسوبي، رمز الربط. إن سألك ويندوز عن الجدار الناري فاسمح للشبكات الخاصة. لا ترسل الرمز لأحد.", "Scan the code with the phone camera, or paste it in: Settings, Online, My computer, pairing code. If Windows asks about the firewall, allow private networks. Send the code to no one."),
        style = MaterialTheme.typography.bodySmall,
    )
    Row {
        TextButton(onClick = { shown = !shown }) { Text(if (shown) tr("أخفِ الرمز", "Hide code") else tr("أظهر الرمز", "Show code")) }
        TextButton(onClick = { clipboard.setText(AnnotatedString(code)) }) { Text(tr("انسخ رمز الربط", "Copy pairing code")) }
    }
    if (shown) QrCode(code, Modifier.size(260.dp))
}

fun pickModel(): File? {
    val dialog = FileDialog(null as Frame?, "GGUF", FileDialog.LOAD)
    // Windows ignores filename filters in this dialog but honours a pattern typed as the file name.
    dialog.file = "*.gguf"
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}

fun pickTextFile(): File? {
    val dialog = FileDialog(null as Frame?, tr("إرفاق ملف نصي", "Attach a text file"), FileDialog.LOAD)
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}

/** An inner page: a heavy title, then its cards. */
@Composable
internal fun Page(title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
        content()
    }
}

@Composable
internal fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().card().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

/** One stored thing with its removal, which takes a second press. */
@Composable
private fun Entry(text: String, onDelete: () -> Unit) {
    var asked by remember(text) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().card().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
        TextButton(onClick = { if (asked) onDelete() else asked = true }) { Text(if (asked) tr("تأكيد الحذف", "Confirm delete") else tr("حذف", "Delete")) }
    }
}

@Composable
fun MemoryPage(facts: Facts, modifier: Modifier) {
    var all by remember { mutableStateOf(facts.all()) }
    Page(tr("ذاكرتي", "My memory"), modifier) {
        Text(tr("للإضافة اكتب في المحادثة: «تذكر أن أمي هي فاطمة».", "To add, type in the chat: “remember that my mother is Fatima”."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (all.isEmpty()) Text(tr("لا أتذكر شيئاً بعد.", "I remember nothing yet."))
        all.forEach { fact ->
            Entry("${fact.alias}: ${fact.name}") {
                facts.forget(fact.alias)
                all = facts.all()
            }
        }
    }
}

@Composable
fun RemindersPage(reminders: Reminders, modifier: Modifier) {
    var all by remember { mutableStateOf(reminders.all()) }
    Page(tr("تذكيراتي", "My reminders"), modifier) {
        Text(tr("للإضافة اكتب: «ذكرني غدا الساعة 9 أن …». تنبّه وAnvo مفتوح.", "To add, type: “remind me tomorrow at 9 to …”. It rings while Anvo is open."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (all.isEmpty()) Text(tr("لا تذكيرات.", "No reminders."))
        all.forEach { task ->
            Entry("${reminders.time(task)}  ${task.title}") {
                reminders.remove(task.id)
                all = reminders.all()
            }
        }
    }
}

@Composable
fun CommandsPage(modifier: Modifier, onTry: (String) -> Unit) {
    val onComputer = listOf(
        tr("افتح <برنامج أو موقع أو مسار>", "open <app, site or path>"), tr("ابحث عن ملف <اسم>", "find file <name>"), tr("اقرأ ملف <مسار>", "read file <path>"), tr("أنشئ مجلد <مسار>", "new folder <path>"),
        tr("انقل <مسار> إلى <مسار>", "move <path> to <path>"), tr("انسخ <مسار> إلى <مسار>", "copy <path> to <path>"), tr("أعد تسمية <مسار> إلى <اسم>", "rename <path> to <name>"), tr("احذف <مسار>", "delete <path>"),
        tr("البرامج المفتوحة", "running programs"), tr("أغلق <برنامج>", "close <program>"), tr("نفّذ أمر <أمر PowerShell>", "run command <PowerShell command>"),
        tr("صورة الشاشة", "screenshot"), tr("انقر <x> <y>", "click <x> <y>"), tr("اكتب في النافذة <نص>", "type text <text>"), tr("اضغط <ctrl+s>", "press <ctrl+s>"),
    )
    val onPhone = listOf(tr("على الهاتف افتح <تطبيق أو رابط>", "on phone open <app or link>"), tr("على الهاتف مؤقت 5", "on phone timer 5"), tr("على الهاتف انسخ <نص>", "on phone copy <text>"), tr("على الهاتف رسالة <نص>", "on phone message <text>"))
    val other = listOf(tr("صلاة بغداد", "prayer baghdad"), tr("التاريخ", "date"), "25 * 4", tr("مهامي", "my tasks"), tr("ماذا تتذكر", "what do you remember"))
    Page(tr("الأوامر", "Commands"), modifier) {
        Section(tr("على هذا الحاسوب (بعد موافقتك)", "On this computer (after you approve)")) { onComputer.forEach { Text(it) } }
        Section(tr("على الهاتف (مع تفعيل التحكم)", "On the phone (with control turned on)")) { onPhone.forEach { Text(it) } }
        Section(tr("دون نموذج: اضغط لتجرّب", "Without a model: tap to try")) { other.forEach { TextButton(onClick = { onTry(it) }) { Text(it) } } }
    }
}

@Composable
fun SettingsPage(
    mind: Mind, busy: Boolean, theme: String, onTheme: (String) -> Unit,
    speaking: Boolean, onSpeaking: (Boolean) -> Unit, version: String, modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val free = !mind.loading && !busy
    Page(tr("الإعدادات", "Settings"), modifier) {
        Section(tr("الإملاء", "Dictation")) {
            Text(tr("يعمل دون إنترنت بنموذج Whisper تختاره من جهازك.", "Works offline with a Whisper model you pick from this computer."))
            TextButton(onClick = { pickWhisperModel() }) { Text(tr("اختر نموذج Whisper", "Choose the Whisper model")) }
        }
        Section(tr("النموذج", "Model")) {
            Text(mind.status, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), maxLines = 8)
            PillButton(tr("اختر نموذجاً", "Choose a model"), enabled = free) { pickModel()?.let { file -> scope.launch { mind.load(file) } } }
        }
        Section("اللغة / Language") {
            listOf(false to "العربية", true to "English").forEach { (english, name) ->
                TextButton(onClick = { Lang.choose(english) }) { Text((if (Lang.english == english) "● " else "○ ") + name) }
            }
        }
        Section(tr("المظهر", "Appearance")) {
            listOf("auto" to tr("مثل النظام", "Same as system"), "light" to tr("فاتح", "Light"), "dark" to tr("داكن", "Dark")).forEach { (value, name) ->
                Choice(name, theme == value) { onTheme(value) }
            }
        }
        Section(tr("الهاتف", "Phone")) {
            Toggle(tr("مشاركة النموذج مع الهاتف (Tailscale)", "Share the model with the phone (Tailscale)"), mind.sharing, free) { scope.launch { mind.share(it) } }
            if (mind.sharing) SharingHelp(mind.shareKey, mind.controlKey.takeIf { mind.control })
            Toggle(tr("ربط في البيت برمز QR", "Link at home with a QR code"), mind.atHome, free) { scope.launch { mind.linkAtHome(it) } }
            if (mind.atHome) HomeHelp(mind.pairing, mind.linkProblem)
        }
        Section(tr("التحكم", "Control")) {
            Toggle(tr("التحكم من الهاتف", "Control from the phone"), mind.control, free) { scope.launch { mind.allowControl(it) } }
            if (mind.control) {
                Text(tr("يحتاج نموذجاً محمّلاً وإحدى طريقتي الربط أعلاه. بعد تفعيله امسح رمز QR من جديد.", "Needs a loaded model and one of the links above. After turning it on, scan the QR code again."), style = MaterialTheme.typography.bodySmall)
                Text(tr("من يوافق على أوامر الهاتف:", "Who approves the phone’s commands:"), style = MaterialTheme.typography.bodySmall)
                listOf(Who.BOTH to tr("أيٌّ من الجهازين", "Either device"), Who.COMPUTER to tr("الحاسوب فقط", "Computer only"), Who.PHONE to tr("الهاتف فقط", "Phone only")).forEach { (who, name) ->
                    Choice(name, mind.who == who) { mind.chooseWho(who) }
                }
            }
        }
        if (Speech.available) Section(tr("الصوت", "Voice")) {
            Toggle(tr("اقرأ الردود بصوت", "Read replies aloud"), speaking, true, onSpeaking)
            Text(
                tr("للإملاء اضغط Win + H داخل خانة الكتابة. إملاء ويندوز يرسل صوتك إلى مايكروسوفت.", "To dictate, press Win + H in the text box. Windows dictation sends your voice to Microsoft."),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Updater.folder?.let { UpdateSection(it, mind, free, version) }
        Text("Anvo $version", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UpdateSection(install: File, mind: Mind, free: Boolean, version: String) {
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<Updater.Result?>(null) }
    var unpacking by remember { mutableStateOf(false) }
    Section(tr("التحديث", "Update")) {
        Text(
            tr("نزّل Anvo-windows.zip من مستودعك، ثم اختره هنا. لا تختر ملفاً من مصدر آخر: ما فيه سيعمل على حاسوبك.", "Download Anvo-windows.zip from your repository, then choose it here. Never use a file from anywhere else: what is in it will run on your computer."),
            style = MaterialTheme.typography.bodySmall,
        )
        if (Updater.log.isFile) Text(tr("لم يكتمل التحديث الأخير، وبقيت النسخة السابقة.", "The last update did not finish. The previous version was kept."), style = MaterialTheme.typography.bodySmall)
        when (val now = result) {
            is Updater.Result.Ready -> {
                Text(tr("من $version إلى ${now.version}. يُغلق Anvo ثم يفتح من جديد.", "From $version to ${now.version}. Anvo closes and opens again."), style = MaterialTheme.typography.bodyMedium)
                PillButton(tr("حدّث وأعد التشغيل", "Update and restart"), enabled = free) {
                    Updater.start(install)
                    Speech.stop()
                    mind.close()
                    exitProcess(0)
                }
                TextButton(onClick = {
                    Updater.discard(install)
                    result = null
                }) { Text(tr("إلغاء", "Cancel")) }
            }
            else -> {
                if (now is Updater.Result.Refused) Text(now.why, style = MaterialTheme.typography.bodySmall)
                if (unpacking) Text(tr("يفك الملف…", "Unpacking…"))
                else PillButton(tr("اختر ملف التحديث", "Choose the update file"), enabled = free) {
                    pickUpdate()?.let { zip ->
                        unpacking = true
                        scope.launch {
                            result = withContext(Dispatchers.IO) { Updater.prepare(zip, install) }
                            unpacking = false
                        }
                    }
                }
            }
        }
    }
}

private fun pickUpdate(): File? {
    val dialog = FileDialog(null as Frame?, "Anvo-windows.zip", FileDialog.LOAD)
    dialog.file = "*.zip"
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}

@Composable
private fun Toggle(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}
