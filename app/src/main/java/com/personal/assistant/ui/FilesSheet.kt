package com.personal.assistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.files.Document
import com.personal.assistant.files.FileList
import com.personal.assistant.files.Preview

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesSheet(vm: ChatViewModel, onPreview: (Document) -> Unit, onGo: (Long) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(FileList.Tab.ALL) }
    var saving by remember { mutableStateOf<Document?>(null) }
    fun bytes(d: Document) = vm.original(d) ?: d.lines.joinToString("\n").toByteArray()
    fun name(d: Document) = Preview.outName(d.name, vm.original(d) != null)

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val document = saving
        saving = null
        if (uri != null && document != null) {
            val done = runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes(document)) } }.isSuccess
            Toast.makeText(context, if (done) R.string.preview_saved else R.string.attach_failed, Toast.LENGTH_SHORT).show()
        }
    }

    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            Row {
                listOf(R.string.files_all, R.string.files_mine, R.string.files_assistant).forEachIndexed { i, label ->
                    TextButton(enabled = tab.ordinal != i, onClick = { tab = FileList.Tab.values()[i] }) { Text(stringResource(label)) }
                }
            }
            val shown = FileList.of(vm.files, tab)
            if (shown.isEmpty()) Text(stringResource(R.string.files_none), Modifier.padding(12.dp))
            shown.forEach { document ->
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LineIcon(Glyph.FILE, MaterialTheme.colorScheme.primary, Modifier.size(20.dp))
                    Text("${document.name} · ${document.kind.name}")
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = { onPreview(document) }) { Text(stringResource(R.string.files_preview)) }
                    TextButton(onClick = { sendFile(context, name(document), bytes(document), view = false) }) {
                        Text(stringResource(R.string.attach_share))
                    }
                    TextButton(onClick = { saving = document; save.launch(name(document)) }) { Text(stringResource(R.string.preview_save)) }
                    val message = vm.messageOf(document)
                    if (message != null) TextButton(onClick = { onGo(message) }) { Text(stringResource(R.string.files_go)) }
                }
            }
        }
    }
}
