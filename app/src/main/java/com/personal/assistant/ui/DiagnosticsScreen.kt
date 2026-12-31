package com.personal.assistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.personal.assistant.local.Trace
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.local.LocalModels
import com.personal.assistant.local.NativeLlama
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Numbers to copy into HANDOFF.md after the phone test, and one box to run a command straight on the model.
 * Everything is selectable text. Nothing here sends data anywhere.
 */
@Composable
fun DiagnosticsScreen(models: LocalModels, onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val report by models.engine.report.collectAsState()
    val filesVersion by models.manager.filesVersion.collectAsState()
    var probeText by remember { mutableStateOf("") }
    var probeOut by remember { mutableStateOf("") }
    var probeRunning by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }

    val snap = remember(refresh, report) { models.probe.snapshot() }
    val spec = models.specInUse()
    val native = remember { NativeLlama.availability()?.name ?: "OK" }
    val sysInfo = remember { NativeLlama.systemInfo() }
    val fileLine = remember(filesVersion, spec) {
        if (spec == null) "-" else "${spec.file}: ${models.manager.fileState(spec).name}"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconSlot(stringResource(R.string.back), onBack) { BackIcon(colors.onBackground) }
            Text(
                text = stringResource(R.string.diag_title),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif)
            )
        }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Line(stringResource(R.string.diag_tier, models.effectiveTier().name, models.probe.detectedTier().name))
                    Line(stringResource(R.string.diag_ram, snap.totalMb.toInt(), snap.availMb.toInt()))
                    Line(stringResource(R.string.diag_cpu, if (models.probe.isArm64()) "arm64-v8a" else "other", models.probe.cores()))
                    Line(stringResource(R.string.diag_native, native))
                    if (sysInfo.isNotBlank()) Line(sysInfo.trim())
                    if (models.catalogError.isNotEmpty()) Line(stringResource(R.string.diag_catalog_error, models.catalogError))
                    Line(stringResource(R.string.diag_file, fileLine))
                    if (report.generations > 0 || report.loadMs > 0.0) {
                        Line(
                            stringResource(
                                R.string.diag_report,
                                report.loadMs.toInt(), report.freeBeforeLoadMb.toInt(), report.freeAfterLoadMb.toInt(),
                                report.freeAfterUnloadMb.toInt(), report.promptTokens, report.generatedTokens,
                                String.format(Locale.US, "%.1f", report.tokensPerSecond)
                            )
                        )
                    }
                    report.lastIssue?.let { Line(stringResource(R.string.diag_last_issue, it.name + if (report.lastError.isNotBlank()) ": " + report.lastError else "")) }
                    if (report.lastIssue == null && report.lastError.isNotBlank()) Line(report.lastError)
                }
            }

            OutlinedButton(
                onClick = { scope.launch { models.engine.unloadAndWait(); refresh++ } },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.diag_unload)) }

            var testing by remember { mutableStateOf(false) }
            Button(
                enabled = spec != null && !testing,
                onClick = {
                    testing = true
                    scope.launch {
                        spec?.let { models.engine.speedTest(it) }
                        testing = false
                        refresh++
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(if (testing) R.string.diag_probe_running else R.string.trace_speed_test)) }

            var logChat by remember { mutableStateOf(Trace.chat) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(stringResource(R.string.trace_log_chat), modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(checked = logChat, onCheckedChange = { logChat = it; Trace.chat = it })
            }
            val clipboard = LocalClipboardManager.current
            val log = remember(refresh, report) { Trace.read() }
            OutlinedButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.trace_log_refresh))
            }
            OutlinedButton(
                onClick = { clipboard.setText(AnnotatedString(Trace.read().takeLast(60_000))) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.trace_log_copy)) }
            OutlinedButton(onClick = { Trace.clear(); refresh++ }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.trace_log_clear))
            }
            SelectionContainer {
                Text(
                    log.lines().takeLast(80).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)
                )
            }

            OutlinedTextField(
                value = probeText,
                onValueChange = { probeText = it },
                label = { Text(stringResource(R.string.diag_probe_hint)) },
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                enabled = probeText.isNotBlank() && !probeRunning,
                onClick = {
                    probeRunning = true
                    probeOut = ""
                    scope.launch {
                        val r = withContext(Dispatchers.Default) {
                            try { models.probeModel(probeText.trim()).toString() } catch (e: Exception) { e.toString() }
                        }
                        probeOut = r
                        probeRunning = false
                        refresh++
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(if (probeRunning) R.string.diag_probe_running else R.string.diag_probe_run)) }
            if (probeOut.isNotEmpty()) {
                SelectionContainer {
                    Text(
                        probeOut,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)
                    )
                }
            }
        }
    }
}

@Composable
private fun Line(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
}
