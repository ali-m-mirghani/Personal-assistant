package com.personal.assistant.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
fun Attachments(open: Boolean, onClose: () -> Unit, onCommand: (String) -> Unit, onSaveText: (String) -> Unit) {
    val context = LocalContext.current
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }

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
            Row {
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
        ModalBottomSheet(onDismissRequest = onClose) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
                SheetRow(R.string.attach_camera) {
                    onClose()
                    val file = File(File(context.cacheDir, "camera").apply { mkdirs() }, "photo_${System.currentTimeMillis()}.jpg")
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                    photo = uri.toString()
                    camera.launch(uri)
                }
                SheetRow(R.string.attach_photos) { onClose(); photos.launch("image/*") }
                SheetRow(R.string.attach_file) { onClose(); files.launch(arrayOf("*/*")) }
                SheetRow(R.string.command_tasks) { onClose(); onCommand(tasks) }
                SheetRow(R.string.command_notes) { onClose(); onCommand(notes) }
                SheetRow(R.string.command_shopping) { onClose(); onCommand(shopping) }
                SheetRow(R.string.command_morning) { onClose(); onCommand(morning) }
            }
        }
    }
}

@Composable
private fun SheetRow(label: Int, onClick: () -> Unit) {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp)
    )
}

private fun displayName(context: Context, uri: Uri): String = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: uri.lastPathSegment.orEmpty()
} catch (e: Exception) {
    uri.lastPathSegment.orEmpty()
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
