package com.personal.assistant.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.local.DownloadMeter
import com.personal.assistant.local.DownloadService
import com.personal.assistant.local.FileState
import com.personal.assistant.local.LocalModels
import com.personal.assistant.local.ModelSpec
import com.personal.assistant.local.ModelState
import com.personal.assistant.local.Tier

/** The minds this phone can run: never one above what it was measured for. */
fun mindChoices(models: LocalModels): List<ModelSpec> {
    val phone = models.probe.detectedTier()
    return Tier.values().filter { it.ordinal <= phone.ordinal }.mapNotNull { models.catalog.specFor(it) }
}

/** Offered once after the first-run setup, when no model is on the phone yet. */
fun wantsMindSetup(settings: SettingsStore, models: LocalModels): Boolean {
    if (Appearance.look.classic || !settings.modelEnabled) return false
    val choices = mindChoices(models)
    return choices.isNotEmpty() && choices.none { models.manager.fileState(it) == FileState.READY }
}

/** "Choose Anvo's mind", then its download with the flower for company. Both can be left at any time. */
@Composable
fun MindSetupScreen(settings: SettingsStore, models: LocalModels, onDone: () -> Unit) {
    val context = LocalContext.current
    val choices = remember { mindChoices(models) }
    val best = choices.lastOrNull()
    if (best == null) {
        TextButton(onClick = onDone) { Text(stringResource(R.string.onboarding_continue)) }
        return
    }
    var tierName by rememberSaveable { mutableStateOf(best.tier.name) }
    var started by rememberSaveable { mutableStateOf(false) }
    var mobileData by remember { mutableStateOf(settings.allowMobileDownload) }
    val spec = choices.firstOrNull { it.tier.name == tierName } ?: best
    val state by models.manager.state.collectAsState()
    val filesVersion by models.manager.filesVersion.collectAsState()
    val fileState = remember(filesVersion, state, spec) { models.manager.fileState(spec) }

    fun startNow() {
        started = true
        // "auto" follows the phone; another choice is remembered as such.
        settings.memoryTier = if (spec.tier == models.probe.detectedTier()) "auto" else spec.tier.name
        models.manager.startDownload(spec, mobileData)
        DownloadService.start(context)
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { startNow() }
    val download: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else startNow()
    }
    BackHandler(onBack = onDone)

    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!started) {
            Text(
                stringResource(R.string.mind_title), style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold, modifier = Modifier.fillMaxWidth()
            )
            Text(stringResource(R.string.mind_hint), color = colors.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
            choices.asReversed().forEach { choice ->
                MindCard(choice, choice == spec, choice == best) { tierName = choice.tier.name }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.model_mobile_data), Modifier.weight(1f))
                Switch(checked = mobileData, onCheckedChange = { mobileData = it; settings.allowMobileDownload = it })
            }
            PillButton(stringResource(R.string.mind_download), onClick = download)
            TextButton(onClick = onDone) { Text(stringResource(R.string.mind_later)) }
        } else {
            val ready = fileState == FileState.READY
            BreathingFlower(230.dp)
            Text(
                stringResource(if (ready) R.string.model_state_ready else R.string.mind_preparing),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                color = if (ready) readyColor() else colors.onSurface, textAlign = TextAlign.Center
            )
            Text(stringResource(R.string.model_name_size, spec.name, spec.sizeMb.toInt()), color = colors.onSurfaceVariant)
            val current = state
            var busy = false
            if (!ready) when (current) {
                is ModelState.Downloading -> {
                    busy = true
                    val total = current.total.coerceAtLeast(1L)
                    ProgressLine(current.done.toFloat() / total)
                    Text(
                        stringResource(
                            R.string.model_progress, DownloadMeter.megabytes(current.done), DownloadMeter.megabytes(total),
                            (current.done * 100 / total).toInt()
                        )
                    )
                    Text(
                        stringResource(R.string.model_speed, DownloadMeter.megabytes(current.speed), DownloadMeter.duration(current.eta)),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                    )
                }
                is ModelState.Verifying -> {
                    busy = true
                    Text(stringResource(R.string.model_verifying))
                }
                is ModelState.Failed -> Text(modelErrorText(current.error, current.detail), color = colors.error, textAlign = TextAlign.Center)
                else -> Unit
            }
            if (!ready && !busy) {
                // Paused or failed: go on from where it stopped, on mobile data too if now allowed.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.model_mobile_data), Modifier.weight(1f))
                    Switch(checked = mobileData, onCheckedChange = { mobileData = it; settings.allowMobileDownload = it })
                }
                PillButton(stringResource(R.string.model_resume), onClick = download)
                OutlinedButton(onClick = { started = false }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.mind_change))
                }
                TextButton(onClick = onDone) { Text(stringResource(R.string.mind_later)) }
            } else {
                Text(
                    if (ready) "" else stringResource(R.string.mind_background),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center
                )
                PillButton(stringResource(if (ready) R.string.onboarding_continue else R.string.mind_continue), onClick = onDone)
                if (current is ModelState.Downloading) {
                    OutlinedButton(onClick = { models.manager.pause() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.model_pause))
                    }
                }
            }
        }
    }
}

@Composable
private fun MindCard(spec: ModelSpec, chosen: Boolean, best: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (chosen) colors.primaryContainer else colors.surfaceContainer)
            .border(1.5.dp, if (chosen) colors.primary else colors.outlineVariant, shape)
            .selectable(selected = chosen, onClick = onClick, role = Role.RadioButton)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(spec.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (best) Text(stringResource(R.string.mind_best), style = MaterialTheme.typography.labelMedium, color = colors.primary)
        Text(
            stringResource(
                when (spec.tier) {
                    Tier.S -> R.string.mind_desc_s
                    Tier.M -> R.string.mind_desc_m
                    Tier.L -> R.string.mind_desc_l
                }
            ),
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant
        )
        Text(stringResource(R.string.mind_size, spec.sizeMb.toInt()), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}
