package com.personal.assistant.ui

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.personal.assistant.R
import com.personal.assistant.actions.DeviceKind
import com.personal.assistant.features.ChatExport
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Format(val extension: String, val mime: String, val label: Int) {
    TEXT("txt", "text/plain", R.string.export_text),
    MARKDOWN("md", "text/markdown", R.string.export_markdown),
    PDF("pdf", "application/pdf", R.string.export_pdf)
}

/** Notifications, contacts and system hints stay in the app. */
private fun exportable(body: MessageBody): Boolean = when (body) {
    is MessageBody.Notice, is MessageBody.ContactsFound, is MessageBody.NotificationList, is MessageBody.Personal -> false
    is MessageBody.DeviceDone -> body.kind != DeviceKind.CALL
    else -> true
}

/**
 * Share or save the conversation on screen, whole or chosen messages (idea 47). Part of the chat screen and not
 * a dialog window, so the app lock covers it.
 */
@Composable
fun ExportScreen(messages: List<ChatMessage>, hideAmounts: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val entries = remember(messages.size, hideAmounts, arabic) {
        messages.filter { exportable(it.body) }.mapNotNull { m ->
            val shown = m.body.resolve(LocaleContext.forLanguage(context, m.lang))
            ChatExport.clean(shown, m.fromUser, hideAmounts)?.let { m.id to ChatExport.Entry(m.fromUser, it) }
        }
    }
    // Ids the user unticked: everything else goes.
    var left by remember { mutableStateOf(emptySet<Long>()) }
    var format by rememberSaveable { mutableStateOf(Format.TEXT) }
    var busy by remember { mutableStateOf(false) }
    /** The file waiting for the place the user picks; kept if the screen is recreated meanwhile. */
    var saving by rememberSaveable { mutableStateOf("") }
    val chosen = entries.filter { it.first !in left }.map { it.second }

    fun toast(text: Int) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val target = result.data?.data
        val source = File(saving)
        if (result.resultCode == Activity.RESULT_OK && target != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { copy(context, source, target) }
                toast(if (ok) R.string.export_saved else R.string.export_failed)
                if (ok) onClose()
            }
        }
    }

    fun make(use: (File) -> Unit) {
        busy = true
        scope.launch {
            val file = withContext(Dispatchers.IO) { runCatching { build(context, chosen, format, arabic) }.getOrNull() }
            busy = false
            if (file == null) toast(R.string.export_failed) else runCatching { use(file) }.onFailure { toast(R.string.export_failed) }
        }
    }

    BackHandler(onBack = onClose)

    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Column {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconSlot(stringResource(R.string.back), onClose) { BackIcon(colors.onBackground) }
                Text(stringResource(R.string.export_title), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { left = if (left.isEmpty()) entries.map { it.first }.toSet() else emptySet() }) {
                    Text(stringResource(if (left.isEmpty()) R.string.export_none else R.string.export_all))
                }
            }
            Text(
                stringResource(R.string.export_note),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(entries, key = { it.first }) { (id, entry) ->
                    fun flip() { left = if (id in left) left - id else left + id }
                    Row(
                        Modifier.fillMaxWidth().clickable { flip() }.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = id !in left, onCheckedChange = { flip() })
                        Column(Modifier.weight(1f)) {
                            Text(ChatExport.speaker(entry, arabic), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                            Text(entry.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Format.values().forEach { option ->
                    Row(Modifier.clickable { format = option }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = format == option, onClick = null)
                        Text(stringResource(option.label), modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { make { share(context, it, format, chosen, arabic) } },
                    enabled = chosen.isNotEmpty() && !busy,
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.export_share)) }
                OutlinedButton(
                    onClick = {
                        make { file ->
                            saving = file.path
                            saver.launch(
                                Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType(format.mime).putExtra(Intent.EXTRA_TITLE, file.name)
                            )
                        }
                    },
                    enabled = chosen.isNotEmpty() && !busy,
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.export_save)) }
            }
        }
    }
}

private fun body(entries: List<ChatExport.Entry>, format: Format, arabic: Boolean): String {
    val date = LocalDate.now().toString()
    return if (format == Format.MARKDOWN) ChatExport.markdown(entries, arabic, date) else ChatExport.text(entries, arabic, date)
}

/** One export file at a time, in the cache; the earlier one is removed. */
private fun build(context: Context, entries: List<ChatExport.Entry>, format: Format, arabic: Boolean): File {
    val dir = File(context.cacheDir, "export")
    dir.deleteRecursively()
    dir.mkdirs()
    val date = LocalDate.now().toString()
    val file = File(dir, "anvo-chat-$date.${format.extension}")
    if (format == Format.PDF) PdfExport.write(file, entries, arabic, date)
    else file.writeText(body(entries, format, arabic), Charsets.UTF_8)
    return file
}

/** A short plain text goes as the message itself, so chat apps take it as text; the rest goes as a file. */
private fun share(context: Context, file: File, format: Format, entries: List<ChatExport.Entry>, arabic: Boolean) {
    val send = Intent(Intent.ACTION_SEND).setType(format.mime)
    val text = if (format == Format.TEXT) body(entries, format, arabic) else null
    if (text != null && text.length <= 50_000) {
        send.putExtra(Intent.EXTRA_TEXT, text)
    } else {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        send.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("", uri)
    }
    context.startActivity(Intent.createChooser(send, null))
}

private fun copy(context: Context, source: File, target: Uri): Boolean = runCatching {
    val out = context.contentResolver.openOutputStream(target) ?: return@runCatching false
    out.use { stream -> source.inputStream().use { it.copyTo(stream) } }
    true
}.getOrDefault(false)
