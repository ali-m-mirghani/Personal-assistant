package com.personal.assistant.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.local.DownloadMeter
import com.personal.assistant.local.DownloadService
import com.personal.assistant.local.FileState
import com.personal.assistant.local.LocalModels
import com.personal.assistant.local.ModelSpec
import com.personal.assistant.local.ModelState
import com.personal.assistant.local.WhisperCatalog

/** Speech recognition: the system recognizer, or one of the Whisper models downloaded on demand. */
@Composable
fun SpeechModelSection(settings: SettingsStore, models: LocalModels) {
    val context = LocalContext.current
    val state by models.manager.state.collectAsState()
    val filesVersion by models.manager.filesVersion.collectAsState()
    var fast by remember { mutableStateOf(settings.fastSpeech) }
    var chosen by remember { mutableStateOf(settings.speechModel) }
    val totalMb = remember { models.probe.snapshot().totalMb }
    val recommended = WhisperCatalog.recommended(totalMb)

    fun choose(file: String) {
        chosen = file
        settings.speechModel = file
    }

    // The picker and the permission dialog return later; remember which model they were for.
    var target by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val spec = WhisperCatalog.byFile(target)
        if (uri != null && spec != null) models.manager.startImport(context.contentResolver, uri, spec)
    }
    fun startNow(spec: ModelSpec) {
        models.manager.startDownload(spec, settings.allowMobileDownload)
        DownloadService.start(context)
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        WhisperCatalog.byFile(target)?.let(::startNow)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.speech_section), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.speech_hint), style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.speech_fast))
                Text(stringResource(R.string.speech_fast_hint), style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = fast, onCheckedChange = { fast = it; settings.fastSpeech = it })
        }
        Choice(chosen.isEmpty(), true, stringResource(R.string.speech_system)) { choose("") }

        val busySpec = when (val s = state) {
            is ModelState.Downloading -> s.spec
            is ModelState.Verifying -> s.spec
            else -> null
        }
        WhisperCatalog.all.forEach { spec ->
            val fileState = remember(filesVersion, state) { models.manager.fileState(spec) }
            val ready = fileState == FileState.READY
            val mine = busySpec == spec
            val label = stringResource(R.string.model_name_size, spec.name, spec.sizeMb.toInt())
            ModelCard(chosen == spec.file && ready) {
            Choice(chosen == spec.file && ready, ready, label) { choose(spec.file) }
            if (spec == recommended) {
                Text(stringResource(R.string.speech_recommended), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary)
            }
            if (!WhisperCatalog.suitsPhone(spec, totalMb)) {
                Text(stringResource(R.string.speech_heavy), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
            }
            when (val s = state) {
                is ModelState.Downloading -> if (s.spec == spec) {
                    val total = s.total.coerceAtLeast(1L)
                    Text(
                        stringResource(R.string.model_progress, DownloadMeter.megabytes(s.done),
                            DownloadMeter.megabytes(total), (s.done * 100 / total).toInt()),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!Appearance.look.classic) ProgressLine(s.done.toFloat() / total)
                    else LinearProgressIndicator(progress = { (s.done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
                is ModelState.Verifying -> if (s.spec == spec) Text(stringResource(R.string.model_verifying))
                is ModelState.Failed -> if (s.spec == spec) Text(modelErrorText(s.error, s.detail),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                else -> Unit
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mine) {
                    val s = state as? ModelState.Downloading
                    if (s != null && !s.importing) {
                        Button(onClick = { models.manager.pause() }) { Text(stringResource(R.string.model_pause)) }
                    }
                    OutlinedButton(onClick = { models.manager.discard(spec) }) { Text(stringResource(R.string.model_cancel)) }
                } else if (!ready) {
                    Button(enabled = busySpec == null, onClick = {
                        target = spec.file
                        if (Build.VERSION.SDK_INT >= 33 &&
                            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else startNow(spec)
                    }) {
                        Text(stringResource(if (fileState == FileState.PARTIAL) R.string.model_resume else R.string.model_download))
                    }
                    OutlinedButton(enabled = busySpec == null, onClick = {
                        target = spec.file
                        picker.launch(arrayOf("*/*"))
                    }) { Text(stringResource(R.string.model_import)) }
                }
                if (!mine && fileState != FileState.NONE) {
                    OutlinedButton(onClick = {
                        if (chosen == spec.file) choose("")
                        models.manager.delete(spec)
                    }) { Text(stringResource(R.string.speech_delete)) }
                }
            }
            }
        }
    }
}

/** In the new design a model and its buttons share one card; the classic look lists them bare. */
@Composable
private fun ModelCard(chosen: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Column(
        if (Appearance.look.classic) Modifier.fillMaxWidth()
        else Modifier.fillMaxWidth().clip(shape).background(colors.surfaceContainer)
            .border(if (chosen) 1.5.dp else 1.dp, if (chosen) colors.primary else colors.outlineVariant, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
private fun Choice(selected: Boolean, enabled: Boolean, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}
