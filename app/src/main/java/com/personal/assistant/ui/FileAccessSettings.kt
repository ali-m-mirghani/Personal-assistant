package com.personal.assistant.ui

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.personal.assistant.R
import com.personal.assistant.files.AndroidDeviceStorage

/** Idea 17: the two switches, the chosen folders and one button that stops everything. */
@Composable
internal fun FileAccessSettings() {
    val context = LocalContext.current
    val storage = remember { AndroidDeviceStorage(context) }
    val colors = MaterialTheme.colorScheme
    var state by remember { mutableStateOf(storage.access.load()) }
    // Read again on return from Android's permission page.
    var granted by remember { mutableStateOf(storage.allGranted()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = storage.allGranted()
                state = storage.access.load()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            if (!storage.addFolder(uri)) Toast.makeText(context, R.string.attach_failed, Toast.LENGTH_LONG).show()
            state = storage.access.load()
        }
    }

    fun save(next: com.personal.assistant.files.FileAccess.State) {
        storage.access.save(next)
        state = next
    }

    Text(stringResource(R.string.files_hint), style = MaterialTheme.typography.bodySmall)

    SwitchRow(R.string.files_folders, state.folders) { on ->
        save(state.copy(folders = on))
        if (on && state.chosen.isEmpty()) picker.launch(null)
    }
    if (state.folders) {
        state.chosen.forEach { folder ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LineIcon(Glyph.FOLDER, MaterialTheme.colorScheme.tertiary, Modifier.padding(end = 8.dp).size(20.dp))
                Text(folder.name, modifier = Modifier.weight(1f))
                TextButton(onClick = { storage.removeFolder(folder); state = storage.access.load() }) {
                    Text(stringResource(R.string.files_remove))
                }
            }
            if (!storage.held(folder)) {
                Text(stringResource(R.string.files_lost), color = colors.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedButton(onClick = { picker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.files_add))
        }
    }

    if (!storage.allSupported()) {
        Text(stringResource(R.string.files_access_all), color = colors.onSurfaceVariant)
        Text(stringResource(R.string.files_all_unsupported), style = MaterialTheme.typography.bodySmall)
    } else {
        SwitchRow(R.string.files_access_all, state.all) { on ->
            save(state.copy(all = on))
            if (on && !granted) storage.openAllFilesSettings(context)
        }
        Text(stringResource(R.string.files_all_hint), style = MaterialTheme.typography.bodySmall)
        if (state.all) {
            Text(
                stringResource(if (granted) R.string.files_all_granted else R.string.files_all_waiting),
                color = if (granted) colors.onSurfaceVariant else colors.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        // Turning the switch off stops Anvo; only Android's page takes the permission itself back.
        if (state.all || granted) {
            OutlinedButton(onClick = { storage.openAllFilesSettings(context) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.files_all_system))
            }
        }
    }

    if (state.folders || state.all || state.chosen.isNotEmpty()) {
        OutlinedButton(onClick = { storage.stopAll(); state = storage.access.load() }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.files_stop))
        }
    }
}
