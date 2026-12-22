package com.personal.assistant.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.data.Backup
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.persona.personaStore
import com.personal.assistant.tasks.AndroidTaskScheduler
import com.personal.assistant.tasks.taskStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** App lock, and the encrypted backup of the user's data. */
@Composable
fun PrivacySection(settings: SettingsStore, onRestored: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ask = rememberAuthenticator()
    var mode by remember { mutableStateOf(settings.lockMode) }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(0) }
    var chosen by remember { mutableStateOf<Uri?>(null) }
    val secure = AppLock.possible(context)

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch {
            status = R.string.backup_working
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val data = Backup.create(context.filesDir, password.toCharArray(), personaStore(context).export())
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(data) }
                }.isSuccess
            }
            status = if (ok) R.string.backup_saved else R.string.backup_failed
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { chosen = it }

    fun restore(uri: Uri) {
        scope.launch {
            status = R.string.backup_working
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = ByteArrayOutputStream()
                    context.contentResolver.openInputStream(uri)!!.use { input ->
                        val buffer = ByteArray(8192)
                        while (bytes.size() <= Backup.MAX_BYTES) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            bytes.write(buffer, 0, n)
                        }
                    }
                    val files = Backup.open(bytes.toByteArray(), password.toCharArray())
                    // Alarms follow the tasks: cancel the current ones, schedule the restored ones.
                    val tasks = taskStore(context)
                    val scheduler = AndroidTaskScheduler(context)
                    tasks.all().forEach { scheduler.cancel(it) }
                    try {
                        personaStore(context).restore(files)
                        Backup.restore(context.filesDir, files)
                    } finally {
                        tasks.all().forEach { scheduler.schedule(it) }
                    }
                }.isSuccess
            }
            status = if (ok) R.string.backup_restored else R.string.backup_failed
            if (ok) onRestored()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.lock_section), style = MaterialTheme.typography.titleSmall)
        listOf(R.string.lock_off, R.string.lock_app, R.string.lock_memory).forEachIndexed { index, label ->
            val pick = {
                if (index != mode) ask {
                    AppLock.unlocked = true
                    mode = index
                    settings.lockMode = index
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().selectable(selected = mode == index, enabled = secure, onClick = pick),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = mode == index, onClick = null, enabled = secure)
                Text(stringResource(label))
            }
        }
        if (!secure) Text(stringResource(R.string.lock_no_screen_lock), style = MaterialTheme.typography.bodySmall)

        Text(stringResource(R.string.backup_section), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.backup_hint), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = password, onValueChange = { password = it }, singleLine = true,
            label = { Text(stringResource(R.string.backup_password)) },
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
        )
        val ready = password.length >= Backup.MIN_PASSWORD
        fun guarded(action: () -> Unit) = if (mode != 0) ask(action) else action()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = ready, onClick = { guarded { export.launch("anvo-backup.anvo") } }) {
                Text(stringResource(R.string.backup_export))
            }
            OutlinedButton(enabled = ready, onClick = { guarded { import.launch(arrayOf("*/*")) } }) {
                Text(stringResource(R.string.backup_import))
            }
        }
        if (status != 0) Text(stringResource(status), style = MaterialTheme.typography.bodySmall)
    }

    chosen?.let { uri ->
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text(stringResource(R.string.backup_import)) },
            text = { Text(stringResource(R.string.backup_replace_warning)) },
            confirmButton = { TextButton(onClick = { chosen = null; restore(uri) }) { Text(stringResource(R.string.backup_import)) } },
            dismissButton = { TextButton(onClick = { chosen = null }) { Text(stringResource(R.string.card_cancel)) } }
        )
    }
}
