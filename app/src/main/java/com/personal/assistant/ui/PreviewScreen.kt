package com.personal.assistant.ui

import androidx.compose.foundation.layout.size
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.personal.assistant.R
import com.personal.assistant.files.Document
import com.personal.assistant.files.Preview
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ROWS = 1000

/** Idea 20: a file on the whole screen. [original] is null when only the text is at hand. */
@Composable
fun PreviewScreen(document: Document, original: ByteArray?, path: File?, onAsk: () -> Unit, onClose: () -> Unit, draft: Boolean = false) {
    val context = LocalContext.current
    val mode = Preview.mode(document, original != null, path != null)
    var zoom by remember { mutableStateOf(1f) }
    var script by remember { mutableStateOf(false) }
    val name = Preview.outName(document.name, original != null)
    fun bytes() = original ?: document.lines.joinToString("\n").toByteArray()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            val done = runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes()) } }.isSuccess
            Toast.makeText(context, if (done) R.string.preview_saved else R.string.attach_failed, Toast.LENGTH_SHORT).show()
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onClose) { LineIcon(Glyph.CLOSE, MaterialTheme.colorScheme.primary, Modifier.size(18.dp), description = stringResource(R.string.close_mark)) }
                    Text(document.name, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                    // A draft leaves nowhere before it is approved.
                    if (!draft) {
                        TextButton(onClick = { sendFile(context, name, bytes(), view = false) }) { Text(stringResource(R.string.attach_share)) }
                        TextButton(onClick = { save.launch(name) }) { Text(stringResource(R.string.preview_save)) }
                        TextButton(onClick = { sendFile(context, name, bytes(), view = true) }) { Text(stringResource(R.string.preview_open_with)) }
                        TextButton(onClick = onAsk) { Text(stringResource(R.string.preview_ask)) }
                    }
                    if (mode == Preview.Mode.PDF || mode == Preview.Mode.PICTURE) {
                        TextButton(onClick = { zoom = (zoom - 0.5f).coerceAtLeast(1f) }) { Text("−") }
                        TextButton(onClick = { zoom = (zoom + 0.5f).coerceAtMost(3f) }) { Text("+") }
                    }
                }
                if (Preview.approximate(document.kind)) Note(stringResource(R.string.preview_approximate))
                if (original == null) Note(stringResource(R.string.preview_text_only))
                when (mode) {
                    Preview.Mode.PDF -> Pages(path!!, zoom)
                    Preview.Mode.PICTURE -> Picture(original!!, zoom)
                    Preview.Mode.WEB -> {
                        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.preview_script))
                            Switch(checked = script, onCheckedChange = { script = it }, modifier = Modifier.padding(start = 8.dp))
                        }
                        val html = remember(original) { original!!.toString(Charsets.UTF_8) }
                        HtmlPreview(html, script, Modifier.fillMaxSize())
                    }
                    Preview.Mode.TABLE -> Sheets(document)
                    Preview.Mode.MARKDOWN -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                        // Very long Markdown would be laid out all at once.
                        MarkdownText(document.lines.take(ROWS).joinToString("\n"), MaterialTheme.colorScheme.onSurface)
                        if (document.lines.size > ROWS) Note(stringResource(R.string.preview_cut, ROWS))
                    }
                    Preview.Mode.TEXT, Preview.Mode.LIST -> {
                        val lines = if (mode == Preview.Mode.LIST) Preview.listing(document.lines) else document.lines
                        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                            items(lines) { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(
    text, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
private fun Sheets(document: Document) {
    val sheets = remember(document) { Preview.sheets(document) }
    var shown by remember { mutableStateOf(0) }
    val across = rememberScrollState()
    if (sheets.size > 1) Row(Modifier.horizontalScroll(rememberScrollState())) {
        sheets.forEachIndexed { i, sheet -> TextButton(enabled = i != shown, onClick = { shown = i }) { Text(sheet.first) } }
    }
    val rows = sheets.getOrNull(shown)?.second.orEmpty()
    if (rows.size > ROWS) Note(stringResource(R.string.preview_cut, ROWS))
    LazyColumn(Modifier.fillMaxSize().horizontalScroll(across).width((140 * (rows.maxOfOrNull { it.size } ?: 1).coerceAtMost(50)).dp)) {
        items(rows.take(ROWS)) { row ->
            Row {
                row.take(50).forEach {
                    Text(it, Modifier.width(140.dp).padding(6.dp), maxLines = 3, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun Picture(bytes: ByteArray, zoom: Float) {
    val bitmap = remember(bytes) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
    if (bitmap == null) return Note(stringResource(R.string.attach_failed))
    val width = LocalConfiguration.current.screenWidthDp
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
        Image(bitmap.asImageBitmap(), null, Modifier.width((width * zoom).dp), contentScale = ContentScale.FillWidth)
    }
}

/** One page is open at a time, and nothing is rendered after the file is closed. */
private class Pdf(file: File) {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try {
        PdfRenderer(descriptor)
    } catch (e: Exception) {
        descriptor.close()
        throw e
    }
    private var closed = false
    val pages = renderer.pageCount

    @Synchronized
    fun page(index: Int, width: Int): Bitmap? = if (closed) null else renderer.openPage(index).use { page ->
        val height = (width.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, 6000)
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.eraseColor(Color.WHITE)
            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }

    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        renderer.close()
        descriptor.close()
    }
}

@Composable
private fun Pages(file: File, zoom: Float) {
    // A locked or damaged PDF cannot be opened.
    val pdf = remember(file) { runCatching { Pdf(file) }.getOrNull() } ?: return Note(stringResource(R.string.attach_failed))
    DisposableEffect(pdf) { onDispose { pdf.close() } }
    val dp = LocalConfiguration.current.screenWidthDp * zoom
    val width = with(LocalDensity.current) { dp.dp.roundToPx() }.coerceIn(1, 2400)
    LazyColumn(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).width(dp.dp)) {
        items(pdf.pages) { index ->
            val bitmap by produceState<Bitmap?>(null, pdf, index, width) {
                value = withContext(Dispatchers.IO) { runCatching { pdf.page(index, width) }.getOrNull() }
            }
            bitmap?.let {
                Image(it.asImageBitmap(), null, Modifier.width(dp.dp).padding(bottom = 8.dp), contentScale = ContentScale.FillWidth)
            } ?: Text("${index + 1}…", Modifier.padding(32.dp))
        }
    }
}

/** A copy in the cache, handed to another app only when the user asks. */
internal fun sendFile(context: Context, name: String, bytes: ByteArray, view: Boolean) {
    try {
        val dir = File(context.cacheDir, "preview")
        dir.deleteRecursively()
        dir.mkdirs()
        val file = File(dir, name).apply { writeBytes(bytes) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val type = Preview.type(name)
        val intent = if (view) Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
        else Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(name, uri)
        context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (e: Exception) {
        Toast.makeText(context, R.string.attach_failed, Toast.LENGTH_SHORT).show()
    }
}
