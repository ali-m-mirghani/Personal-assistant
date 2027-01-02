package com.personal.assistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import com.personal.assistant.files.AndroidReaders
import com.personal.assistant.files.Document
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.personal.assistant.R
import java.io.File

/**
 * The "+" sheet (camera, photos, files, shortcuts) and the chip of the picked attachment. The on-device model
 * reads text only, so an attachment can be shared to another app, and a text file can be kept as a note.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Attachments(
    open: Boolean, onClose: () -> Unit,
    onCommand: (String) -> Unit, onSaveText: (String) -> Unit,
    attached: List<String>, canRead: Boolean, onRead: (Document.Read, Boolean) -> Unit, onDetach: (Int) -> Unit, onOpen: (Int) -> Unit,
    onFill: (String) -> Unit, onGuide: () -> Unit
) {
    val context = LocalContext.current
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    var toolForm by rememberSaveable { mutableStateOf(false) }
    if (toolForm) McpFormDialog(onClose = { toolForm = false }, onSend = { toolForm = false; onCommand(it) })

    var reading by remember { mutableStateOf(false) }
    if (reading) Text(stringResource(R.string.attach_reading), modifier = Modifier.padding(horizontal = 20.dp))

    if (attached.isNotEmpty()) {
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            attached.forEachIndexed { index, name ->
                TextButton(onClick = { onOpen(index) }) {
                            LineIcon(Glyph.FILE, MaterialTheme.colorScheme.primary, Modifier.size(18.dp))
                            Text(name, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                        }
                TextButton(onClick = { onDetach(index) }) { LineIcon(Glyph.CLOSE, MaterialTheme.colorScheme.primary, Modifier.size(18.dp), description = stringResource(R.string.close_mark)) }
            }
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) picked = photo
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) picked = uri.toString()
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) picked = uri.toString()
    }

    picked?.let { value ->
        val uri = Uri.parse(value)
        val type = context.contentResolver.getType(uri) ?: "*/*"
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text(displayName(context, uri), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(
                stringResource(R.string.attach_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                run {
                    TextButton(enabled = canRead && !reading, onClick = {
                        val name = displayName(context, uri)
                        picked = null
                        reading = true
                        scope.launch {
                            val read = withContext(Dispatchers.IO) { readDocument(context, uri, name) }
                            reading = false
                            if (read == null) Toast.makeText(context, R.string.attach_failed, Toast.LENGTH_LONG).show()
                            else onRead(read, arabic)
                        }
                    }) { Text(stringResource(R.string.attach_read)) }
                }
                TextButton(onClick = { share(context, uri, type) }) { Text(stringResource(R.string.attach_share)) }
                if (type.startsWith("text/")) {
                    TextButton(onClick = { readText(context, uri)?.let(onSaveText); picked = null }) {
                        Text(stringResource(R.string.attach_save_note))
                    }
                }
                TextButton(onClick = { picked = null }) { Text(stringResource(R.string.attach_remove)) }
            }
        }
    }

    if (open) {
        val tasks = stringResource(R.string.command_tasks)
        val notes = stringResource(R.string.command_notes)
        val shopping = stringResource(R.string.command_shopping)
        val morning = stringResource(R.string.command_morning)
        ModalBottomSheet(onDismissRequest = onClose, containerColor = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Tile(Glyph.CAMERA, R.string.attach_camera, Modifier.weight(1f)) {
                        onClose()
                        val file = File(File(context.cacheDir, "camera").apply { mkdirs() }, "photo_${System.currentTimeMillis()}.jpg")
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                        photo = uri.toString()
                        camera.launch(uri)
                    }
                    Tile(Glyph.IMAGE, R.string.attach_photos, Modifier.weight(1f)) { onClose(); photos.launch("image/*") }
                    Tile(Glyph.FILE, R.string.attach_file, Modifier.weight(1f)) { onClose(); files.launch(arrayOf("*/*")) }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onClose(); onGuide() }.padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LineIcon(Glyph.INFO, MaterialTheme.colorScheme.primary)
                    Text(
                        stringResource(R.string.commands_title), style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f).padding(horizontal = 16.dp)
                    )
                    LineIcon(Glyph.CHEVRON, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp), directional = true)
                }

                Heading(R.string.menu_offline)
                SheetGrid(
                    listOf(
                        SheetItem(Glyph.CHECK, R.string.command_tasks) { onClose(); onCommand(tasks) },
                        SheetItem(Glyph.NOTE, R.string.command_notes) { onClose(); onCommand(notes) },
                        SheetItem(Glyph.CART, R.string.command_shopping) { onClose(); onCommand(shopping) },
                        SheetItem(Glyph.SUN, R.string.command_morning) { onClose(); onCommand(morning) }
                    ),
                    MaterialTheme.colorScheme.tertiary
                )

                OnlineGrids(
                    onSend = { onClose(); onCommand(it) },
                    onFill = { onClose(); onFill(it) },
                    onForm = { onClose(); toolForm = true }
                )
            }
        }
    }
}

private class SheetItem(val glyph: Glyph, val label: Int, val onClick: () -> Unit)

/** Blue means the request leaves the phone. */
private val OnlineBlue = Color(0xFF5AA9E6)

/** What works over the internet. An item with a missing detail only fills the input box. */
@Composable
private fun OnlineGrids(onSend: (String) -> Unit, onFill: (String) -> Unit, onForm: () -> Unit) {
    @Composable
    fun send(glyph: Glyph, label: Int, command: Int): SheetItem {
        val text = stringResource(command)
        return SheetItem(glyph, label) { onSend(text) }
    }

    @Composable
    fun fill(glyph: Glyph, label: Int, start: Int): SheetItem {
        val text = stringResource(start)
        return SheetItem(glyph, label) { onFill(text) }
    }

    Heading(R.string.menu_online)
    SheetGrid(
        listOf(
            send(Glyph.WEATHER, R.string.menu_weather, R.string.cmd_weather),
            send(Glyph.NEWS, R.string.menu_news, R.string.cmd_news),
            fill(Glyph.MONEY, R.string.menu_money, R.string.cmd_money),
            fill(Glyph.BOOK, R.string.menu_wiki, R.string.cmd_wiki),
            fill(Glyph.CLOUD, R.string.menu_cloud, R.string.cmd_cloud),
            fill(Glyph.TRANSLATE, R.string.menu_translate, R.string.cmd_translate),
            fill(Glyph.SUMMARY, R.string.menu_summarize, R.string.cmd_summarize),
            fill(Glyph.PIN, R.string.menu_nearby, R.string.cmd_nearby),
            fill(Glyph.BELL, R.string.menu_watch, R.string.cmd_watch)
        ),
        OnlineBlue
    )
    Heading(R.string.menu_services)
    SheetGrid(
        listOf(
            send(Glyph.MAIL, R.string.menu_mail, R.string.cmd_mail),
            send(Glyph.CALENDAR, R.string.menu_calendar, R.string.cmd_calendar),
            fill(Glyph.FOLDER, R.string.menu_drive, R.string.cmd_drive),
            send(Glyph.CODE, R.string.menu_github, R.string.cmd_github),
            fill(Glyph.PAGE, R.string.menu_notion, R.string.cmd_notion),
            fill(Glyph.PLANE, R.string.menu_telegram, R.string.cmd_telegram),
            fill(Glyph.HOME, R.string.menu_home, R.string.cmd_home),
            send(Glyph.PLUG, R.string.menu_mcp, R.string.cmd_mcp),
            SheetItem(Glyph.PLUG, R.string.menu_mcp_form, onForm),
            fill(Glyph.PLUG, R.string.menu_mcp_ask, R.string.cmd_mcp_ask)
        ),
        OnlineBlue
    )
}

/** Four to a row, so everything is seen with little scrolling. */
@Composable
private fun SheetGrid(items: List<SheetItem>, tint: Color) {
    items.chunked(4).forEach { row ->
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            row.forEach { item ->
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClick = item.onClick)
                        .padding(vertical = 8.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant,
                        border = sheetEdge()
                    ) {
                        LineIcon(item.glyph, tint, Modifier.padding(12.dp).size(22.dp))
                    }
                    Text(
                        stringResource(item.label), style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun sheetEdge() =
    if (Appearance.look.classic) null
    else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun Heading(label: Int) {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun Tile(glyph: Glyph, label: Int, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = sheetEdge(),
        modifier = modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            LineIcon(glyph, MaterialTheme.colorScheme.onSurface, Modifier.size(26.dp))
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

internal fun displayName(context: Context, uri: Uri): String = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: uri.lastPathSegment.orEmpty()
} catch (e: Exception) {
    uri.lastPathSegment.orEmpty()
}

/** At most one byte over the limit is read, so a huge file is refused without being loaded. */
internal fun readDocument(context: Context, uri: Uri, name: String): Document.Read? = try {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        val limit = Document.limit(name)
        while (out.size() <= limit) {
            val n = input.read(buffer, 0, minOf(buffer.size, limit + 1 - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        val bytes = out.toByteArray()
        val read = AndroidReaders.read(context, name, bytes)
        if (read is Document.Read.Ok) read.copy(original = bytes) else read
    }
} catch (e: Exception) {
    null
}

private fun readText(context: Context, uri: Uri): String? = try {
    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
        val buffer = CharArray(2000)
        val n = reader.read(buffer)
        if (n > 0) String(buffer, 0, n) else null
    }
} catch (e: Exception) {
    null
}

private fun share(context: Context, uri: Uri, type: String) {
    val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(send, null))
    } catch (e: RuntimeException) {
        // no app accepts this file
    }
}
