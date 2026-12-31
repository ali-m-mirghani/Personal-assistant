package com.personal.assistant.ui

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.annotation.RequiresApi
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.personal.assistant.files.AndroidDeviceStorage
import com.personal.assistant.local.ModelFolder
import java.io.File
import com.personal.assistant.local.DownloadMeter
import com.personal.assistant.local.DownloadService
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.local.FileState
import com.personal.assistant.local.LocalModels
import com.personal.assistant.local.ManagerError
import com.personal.assistant.local.ModelSpec
import com.personal.assistant.local.ModelState
import kotlinx.coroutines.launch

/** The "On-device model" part of the settings: status, download, import, delete, diagnostics. */
@Composable
fun ModelSection(settings: SettingsStore, models: LocalModels, onOpenDiagnostics: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by models.manager.state.collectAsState()
    // Re-read the file state when a download, import or delete finishes.
    val filesVersion by models.manager.filesVersion.collectAsState()
    var mobileData by remember { mutableStateOf(settings.allowMobileDownload) }
    val tier = models.effectiveTier()
    val spec: ModelSpec? = models.specInUse()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && spec != null) models.manager.startImport(context.contentResolver, uri, spec)
    }

    val fresh = !Appearance.look.classic
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.model_section), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.model_tier_in_use, tier.name), style = MaterialTheme.typography.bodyMedium)

        if (spec == null) {
            Text(stringResource(R.string.model_none_for_tier), style = MaterialTheme.typography.bodyMedium)
        } else if (!spec.usable) {
            Text(stringResource(R.string.model_not_usable), style = MaterialTheme.typography.bodyMedium)
        } else {
            // While it arrives, the flower keeps the user company.
            if (fresh && ((state as? ModelState.Downloading)?.spec == spec || (state as? ModelState.Verifying)?.spec == spec)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { BreathingFlower(160.dp) }
            }
            Text(
                stringResource(R.string.model_name_size, spec.name, spec.sizeMb.toInt()),
                style = if (fresh) MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                else MaterialTheme.typography.titleMedium
            )
            val busyHere = (state as? ModelState.Downloading)?.spec == spec || (state as? ModelState.Verifying)?.spec == spec
            // filesVersion is read so this block recomposes after a file change.
            val fileState = remember(filesVersion, state) { models.manager.fileState(spec) }
            val startNow = {
                models.manager.startDownload(spec, mobileData)
                DownloadService.start(context)
            }
            // The download starts whatever the answer; without the permission there is only no notification.
            val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { startNow() }
            val download = {
                if (Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else startNow()
            }
            when (val st = state) {
                is ModelState.Downloading -> if (st.spec == spec) {
                    val total = st.total.coerceAtLeast(1L)
                    if (st.importing) {
                        Text(
                            stringResource(R.string.model_importing, (st.done / 1_048_576L).toInt(), (total / 1_048_576L).toInt()),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Text(
                            stringResource(
                                R.string.model_progress, DownloadMeter.megabytes(st.done), DownloadMeter.megabytes(total),
                                (st.done * 100 / total).toInt()
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            stringResource(R.string.model_speed, DownloadMeter.megabytes(st.speed), DownloadMeter.duration(st.eta)),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (fresh) ProgressLine(st.done.toFloat() / total)
                    else LinearProgressIndicator(progress = { (st.done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.tertiary)
                }
                is ModelState.Paused -> if (st.spec == spec) Text(
                    stringResource(R.string.model_paused, DownloadMeter.megabytes(st.done), DownloadMeter.megabytes(st.total)),
                    style = MaterialTheme.typography.bodyMedium
                )
                is ModelState.Verifying -> if (st.spec == spec) Text(stringResource(R.string.model_verifying))
                is ModelState.Failed -> if (st.spec == spec) Text(
                    modelErrorText(st.error, st.detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                ModelState.Idle -> Unit
            }
            if (!busyHere && state !is ModelState.Paused) {
                Text(
                    when (fileState) {
                        FileState.NONE -> stringResource(R.string.model_state_none)
                        FileState.PARTIAL -> stringResource(R.string.model_state_partial, (models.manager.partialBytes(spec) / 1_048_576L).toInt())
                        FileState.UNVERIFIED -> stringResource(R.string.model_state_unverified)
                        FileState.READY -> stringResource(R.string.model_state_ready)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (fresh && fileState == FileState.READY) readyColor() else Color.Unspecified
                )
            }
            val idle = state !is ModelState.Downloading && state !is ModelState.Verifying
            if (fresh && !busyHere && idle && (fileState == FileState.NONE || fileState == FileState.PARTIAL)) {
                PillButton(
                    stringResource(if (fileState == FileState.PARTIAL) R.string.model_resume else R.string.model_download),
                    onClick = download
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (busyHere) {
                    val downloading = state as? ModelState.Downloading
                    if (downloading != null && !downloading.importing) {
                        Button(onClick = { models.manager.pause() }) { Text(stringResource(R.string.model_pause)) }
                    }
                    OutlinedButton(onClick = { models.manager.discard(spec) }) { Text(stringResource(R.string.model_cancel)) }
                } else {
                    if (!(fresh && idle) && (fileState == FileState.NONE || fileState == FileState.PARTIAL)) {
                        Button(onClick = download, enabled = state !is ModelState.Downloading && state !is ModelState.Verifying) {
                            Text(stringResource(if (fileState == FileState.PARTIAL) R.string.model_resume else R.string.model_download))
                        }
                    }
                    if (fileState == FileState.PARTIAL) {
                        OutlinedButton(onClick = { models.manager.discard(spec) }) { Text(stringResource(R.string.model_cancel)) }
                    } else if (fileState != FileState.NONE) {
                        OutlinedButton(onClick = { scope.launch { models.deleteModel(spec) } }) {
                            Text(stringResource(R.string.model_delete))
                        }
                    }
                }
            }
            if (!busyHere && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ModelFolderControls(models, spec, fileState, enabled = state !is ModelState.Downloading && state !is ModelState.Verifying)
            }
            if (!busyHere && (fileState == FileState.NONE || fileState == FileState.PARTIAL)) {
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    enabled = state !is ModelState.Downloading && state !is ModelState.Verifying,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.model_import)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.model_mobile_data), modifier = Modifier.weight(1f))
                Switch(checked = mobileData, onCheckedChange = { mobileData = it; settings.allowMobileDownload = it })
            }
        }
        OutlinedButton(onClick = onOpenDiagnostics, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.model_diagnostics))
        }
    }
}

/** Idea 175: keep the model in a folder of the user's files. Android 11 and later, with "all files access". */
@RequiresApi(Build.VERSION_CODES.R)
@Composable
private fun ModelFolderControls(models: LocalModels, spec: ModelSpec, fileState: FileState, enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Looked at again on return from Android's permission page.
    var resumes by remember { mutableStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumes++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val allowed = remember(resumes) { Environment.isExternalStorageManager() }
    val folder = models.manager.folder
    val inFolder = remember(resumes, fileState) { models.manager.inFolder(spec) }
    var badFolder by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            val path = ModelFolder.path(
                uri.authority, DocumentsContract.getTreeDocumentId(uri), Environment.getExternalStorageDirectory().path
            )
            badFolder = path == null
            if (path != null) scope.launch { models.moveModel(spec, File(path)) }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        if (inFolder) {
            Text(stringResource(R.string.model_in_folder, folder?.path.orEmpty()), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = { scope.launch { models.moveModel(spec, null) } }, enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.model_folder_back)) }
        } else {
            if (folder != null && fileState == FileState.NONE) Text(
                stringResource(R.string.model_folder_lost, folder.path),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
            )
            if (fileState != FileState.PARTIAL) {
                OutlinedButton(
                    onClick = {
                        if (allowed) pick.launch(null) else AndroidDeviceStorage(context).openAllFilesSettings(context)
                    },
                    enabled = enabled, modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(if (fileState == FileState.NONE) R.string.model_folder_use else R.string.model_folder_save))
                }
                if (!allowed) Text(stringResource(R.string.model_folder_access), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (badFolder) Text(
            stringResource(R.string.model_folder_unsupported),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
internal fun modelErrorText(error: ManagerError, detail: String): String = when (error) {
    ManagerError.OFFLINE -> stringResource(R.string.model_err_offline)
    ManagerError.NEED_WIFI -> stringResource(R.string.model_err_need_wifi)
    ManagerError.NO_SPACE -> stringResource(R.string.model_err_no_space)
    ManagerError.NETWORK -> stringResource(R.string.model_err_network)
    ManagerError.HTTP -> stringResource(R.string.model_err_http, detail)
    ManagerError.BAD_SIZE -> stringResource(R.string.model_err_bad_size)
    ManagerError.HASH_MISMATCH -> stringResource(R.string.model_err_hash)
    ManagerError.IMPORT_FAILED -> stringResource(R.string.model_err_import)
    ManagerError.FOLDER_WRITE -> stringResource(R.string.model_err_folder_write)
    ManagerError.FOLDER_MISSING -> stringResource(R.string.model_err_folder_missing)
    ManagerError.NOT_LOADABLE -> stringResource(R.string.model_err_not_loadable)
    ManagerError.HASH_MISMATCH_KEPT -> stringResource(R.string.model_err_folder_hash)
}
