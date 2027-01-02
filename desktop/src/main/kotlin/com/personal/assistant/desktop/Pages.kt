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
            "١. ثبّت Tailscale على الحاسوب والهاتف بالحساب نفسه.\n" +
                "٢. في موجّه الأوامر، مرة واحدة: tailscale serve --bg ${if (controlKey == null) LocalModel.SHARE_PORT else HomeLink.DOOR}\n" +
                "٣. انسخ العنوان الذي يظهر وأضف /v1، وضعه في الهاتف: الإعدادات، الاتصال، حاسوبي.\n" +
                "٤. انسخ المفتاح إلى خانة مفتاح الحاسوب. لا تشاركه.",
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
        )
    }
    TextButton(onClick = { clipboard.setText(AnnotatedString(key)) }) { Text("انسخ المفتاح") }
    if (controlKey != null) TextButton(onClick = { clipboard.setText(AnnotatedString(controlKey)) }) { Text("انسخ مفتاح التحكم") }
}

/** The code the phone scans. It holds the key, so it stays hidden until asked for. */
@Composable
fun HomeHelp(code: String, problem: String) {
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

fun pickModel(): File? {
    val dialog = FileDialog(null as Frame?, "GGUF", FileDialog.LOAD)
    // Windows ignores filename filters in this dialog but honours a pattern typed as the file name.
    dialog.file = "*.gguf"
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}

fun pickTextFile(): File? {
    val dialog = FileDialog(null as Frame?, "إرفاق ملف نصي", FileDialog.LOAD)
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}

/** An inner page: a heavy title, then its cards. */
@Composable
private fun Page(title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
        content()
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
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
        TextButton(onClick = { if (asked) onDelete() else asked = true }) { Text(if (asked) "تأكيد الحذف" else "حذف") }
    }
}

@Composable
fun MemoryPage(facts: Facts, modifier: Modifier) {
    var all by remember { mutableStateOf(facts.all()) }
    Page("ذاكرتي", modifier) {
        Text("للإضافة اكتب في المحادثة: «تذكر أن أمي هي فاطمة».", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (all.isEmpty()) Text("لا أتذكر شيئاً بعد.")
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
    Page("تذكيراتي", modifier) {
        Text("للإضافة اكتب: «ذكرني غدا الساعة 9 أن …». تنبّه وAnvo مفتوح.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (all.isEmpty()) Text("لا تذكيرات.")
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
        "افتح <برنامج أو موقع أو مسار>", "ابحث عن ملف <اسم>", "اقرأ ملف <مسار>", "أنشئ مجلد <مسار>",
        "انقل <مسار> إلى <مسار>", "انسخ <مسار> إلى <مسار>", "أعد تسمية <مسار> إلى <اسم>", "احذف <مسار>",
        "البرامج المفتوحة", "أغلق <برنامج>", "نفّذ أمر <أمر PowerShell>",
        "صورة الشاشة", "انقر <x> <y>", "اكتب في النافذة <نص>", "اضغط <ctrl+s>",
    )
    val onPhone = listOf("على الهاتف افتح <تطبيق أو رابط>", "على الهاتف مؤقت 5", "على الهاتف انسخ <نص>", "على الهاتف رسالة <نص>")
    val other = listOf("صلاة بغداد", "التاريخ", "25 * 4", "مهامي", "ماذا تتذكر")
    Page("الأوامر", modifier) {
        Section("على هذا الحاسوب (بعد موافقتك)") { onComputer.forEach { Text(it) } }
        Section("على الهاتف (مع تفعيل التحكم)") { onPhone.forEach { Text(it) } }
        Section("دون نموذج: اضغط لتجرّب") { other.forEach { TextButton(onClick = { onTry(it) }) { Text(it) } } }
    }
}

@Composable
fun SettingsPage(
    mind: Mind, busy: Boolean, theme: String, onTheme: (String) -> Unit,
    speaking: Boolean, onSpeaking: (Boolean) -> Unit, version: String, modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val free = !mind.loading && !busy
    Page("الإعدادات", modifier) {
        Section("النموذج") {
            Text(mind.status, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), maxLines = 8)
            PillButton("اختر نموذجاً", enabled = free) { pickModel()?.let { file -> scope.launch { mind.load(file) } } }
        }
        Section("المظهر") {
            listOf("auto" to "مثل النظام", "light" to "فاتح", "dark" to "داكن").forEach { (value, name) ->
                Choice(name, theme == value) { onTheme(value) }
            }
        }
        Section("الهاتف") {
            Toggle("مشاركة النموذج مع الهاتف (Tailscale)", mind.sharing, free) { scope.launch { mind.share(it) } }
            if (mind.sharing) SharingHelp(mind.shareKey, mind.controlKey.takeIf { mind.control })
            Toggle("ربط في البيت برمز QR", mind.atHome, free) { scope.launch { mind.linkAtHome(it) } }
            if (mind.atHome) HomeHelp(mind.pairing, mind.linkProblem)
        }
        Section("التحكم") {
            Toggle("التحكم من الهاتف", mind.control, free) { scope.launch { mind.allowControl(it) } }
            if (mind.control) {
                Text("يحتاج نموذجاً محمّلاً وإحدى طريقتي الربط أعلاه. بعد تفعيله امسح رمز QR من جديد.", style = MaterialTheme.typography.bodySmall)
                Text("من يوافق على أوامر الهاتف:", style = MaterialTheme.typography.bodySmall)
                listOf(Who.BOTH to "أيٌّ من الجهازين", Who.COMPUTER to "الحاسوب فقط", Who.PHONE to "الهاتف فقط").forEach { (who, name) ->
                    Choice(name, mind.who == who) { mind.chooseWho(who) }
                }
            }
        }
        if (Speech.available) Section("الصوت") {
            Toggle("اقرأ الردود بصوت", speaking, true, onSpeaking)
            Text(
                "للإملاء اضغط Win + H داخل خانة الكتابة. إملاء ويندوز يرسل صوتك إلى مايكروسوفت.",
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
    Section("التحديث") {
        Text(
            "نزّل Anvo-windows.zip من مستودعك، ثم اختره هنا. لا تختر ملفاً من مصدر آخر: ما فيه سيعمل على حاسوبك.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (Updater.log.isFile) Text("لم يكتمل التحديث الأخير، وبقيت النسخة السابقة.", style = MaterialTheme.typography.bodySmall)
        when (val now = result) {
            is Updater.Result.Ready -> {
                Text("من $version إلى ${now.version}. يُغلق Anvo ثم يفتح من جديد.", style = MaterialTheme.typography.bodyMedium)
                PillButton("حدّث وأعد التشغيل", enabled = free) {
                    Updater.start(install)
                    Speech.stop()
                    mind.close()
                    exitProcess(0)
                }
                TextButton(onClick = {
                    Updater.discard(install)
                    result = null
                }) { Text("إلغاء") }
            }
            else -> {
                if (now is Updater.Result.Refused) Text(now.why, style = MaterialTheme.typography.bodySmall)
                if (unpacking) Text("يفك الملف…")
                else PillButton("اختر ملف التحديث", enabled = free) {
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
