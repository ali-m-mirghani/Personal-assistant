package com.personal.assistant.ui

import androidx.compose.foundation.layout.size
import com.personal.assistant.lang.Marks
import android.app.NotificationManager
import android.content.Context
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.personal.assistant.BuildConfig
import com.personal.assistant.R
import com.personal.assistant.assistant.AssistantSetup
import com.personal.assistant.data.AutoBackup
import com.personal.assistant.data.SafeFile
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.features.Alerts
import com.personal.assistant.features.AndroidPlaces
import com.personal.assistant.features.Places
import com.personal.assistant.files.AndroidDeviceStorage
import com.personal.assistant.files.Ocr
import com.personal.assistant.local.FileState
import com.personal.assistant.local.LocalModels
import com.personal.assistant.local.ModelSpec
import com.personal.assistant.local.NativeLlama
import com.personal.assistant.notify.NotificationKind
import com.personal.assistant.local.WhisperCatalog
import com.personal.assistant.notify.AndroidNotificationSource
import com.personal.assistant.tasks.AndroidTaskScheduler
import com.personal.assistant.tasks.taskStore
import java.io.File
import java.time.LocalDate

/** [optional]: not being on is a choice, not a fault. */
private class Check(val name: String, val ok: Boolean, val detail: String, val optional: Boolean = false) {
    val mark get() = if (ok) Marks.done else if (optional) "-" else Marks.failed
}

/**
 * What works on this phone (idea 33): read from the system where it can be, and ticked by the user where only
 * trying it tells. The copied report holds no names, messages or task titles.
 */
@Composable
fun SelfCheckScreen(settings: SettingsStore, models: LocalModels, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    // Read again on return from the system screens.
    var reads by remember { mutableStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) reads++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val yes = stringResource(R.string.check_yes)
    val no = stringResource(R.string.check_no)
    val missing = stringResource(R.string.check_missing)
    val ready = stringResource(R.string.check_ready)
    val unsupported = stringResource(R.string.check_cpu)

    fun yesNo(name: String, ok: Boolean, optional: Boolean = false) = Check(name, ok, if (ok) yes else no, optional)

    fun file(name: String, spec: ModelSpec): Check {
        val ok = models.manager.fileState(spec) == FileState.READY
        return Check(name, ok, spec.file + " — " + if (ok) ready else missing)
    }

    val channelsName = stringResource(R.string.section_notifications)
    val allOn = stringResource(R.string.check_channels_on)
    val blocked = NotificationKind.entries.associateWith { stringResource(it.label) }

    val permissions = accesses().map { yesNo(stringResource(it.nameRes), it.granted(context), optional = true) }

    val assistantName = stringResource(R.string.setting_assistant)
    val notifyName = stringResource(R.string.check_notifications)
    val exactName = stringResource(R.string.check_exact)
    val listenerName = stringResource(R.string.perm_listener)
    val engineName = stringResource(R.string.check_engine)
    val modelName = stringResource(R.string.section_model)
    val rulesOnly = stringResource(R.string.check_rules_only)
    val modelOff = stringResource(R.string.check_model_off)
    val whisperName = stringResource(R.string.check_whisper)
    val systemSpeech = stringResource(R.string.check_system_speech)
    val remindersName = stringResource(R.string.check_reminders)

    val exactRemindersName = stringResource(R.string.setting_exact_reminders)

    val placesName = stringResource(R.string.check_places)
    val backupName = stringResource(R.string.check_auto_backup)
    val backupNone = stringResource(R.string.check_backup_none)
    val echoName = stringResource(R.string.check_echo)

    val savingName = stringResource(R.string.check_saving)
    val ocrName = stringResource(R.string.check_ocr)

    val foldersName = stringResource(R.string.files_folders)
    val allFilesName = stringResource(R.string.files_access_all)

    val system = remember(reads) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifications = manager.areNotificationsEnabled()
        val off = blocked.filterKeys { !it.enabled(manager) }.values.joinToString("، ")
        val cpu = NativeLlama.availability()
        val spec = models.specInUse()
        val speech = WhisperCatalog.byFile(settings.speechModel)
        val tasks = taskStore(context).all().size
        val placeCount = Places(context.filesDir).reminders().size
        val backupOn = AutoBackup.enabled(context)
        val backupDay = AutoBackup.lastDay(context)
        // Idea 169: the way every data file is saved, tried on a throwaway file.
        val saves = runCatching {
            val probe = File(context.filesDir, "self_check.probe")
            SafeFile.write(probe, "ok")
            (probe.readText() == "ok").also { SafeFile.delete(probe) }
        }.getOrDefault(false)
        val free = context.filesDir.usableSpace / (1024 * 1024)
        val storage = AndroidDeviceStorage(context)
        val files = storage.access.load()
        val lost = files.chosen.count { !storage.held(it) }
        listOf(
            // A chosen folder whose permission is gone is a fault; a switch that is off is a choice.
            Check(
                foldersName, files.folders && files.chosen.isNotEmpty() && lost == 0,
                if (!files.folders) no else "${files.chosen.size - lost}/${files.chosen.size}",
                optional = !files.folders || files.chosen.isEmpty()
            ),
            Check(allFilesName, files.all && storage.allGranted(), if (files.all && storage.allGranted()) yes else no, optional = !files.all),
            Check(savingName, saves, context.getString(R.string.check_free_space, free)),
            yesNo(ocrName, Ocr.available(context)),
            yesNo(assistantName, AssistantSetup.isDefault(context), optional = true),
            yesNo(notifyName, notifications),
            Check(channelsName, off.isEmpty(), off.ifEmpty { allOn }, optional = true),
            yesNo(exactName, Alerts.canExact(context), optional = true),
            yesNo(exactRemindersName, settings.exactReminders && Alerts.canExact(context), optional = true),
            yesNo(listenerName, AndroidNotificationSource(context).hasAccess(), optional = true),
            Check(engineName, cpu == null, if (cpu == null) ready else unsupported),
            when {
                !settings.modelEnabled -> Check(modelName, false, modelOff, optional = true)
                spec == null -> Check(modelName, false, rulesOnly, optional = true)
                else -> file(modelName, spec)
            },
            if (speech != null) file(whisperName, speech)
            else Check(whisperName, SpeechRecognizer.isRecognitionAvailable(context), systemSpeech),
            Check(remindersName, notifications, context.getString(R.string.check_tasks, tasks)),
            // With reminders waiting, a missing permission is a fault and not a choice.
            Check(
                placesName, AndroidPlaces.allowed(context),
                context.getString(R.string.check_tasks, placeCount), optional = placeCount == 0
            ),
            // A weekly copy that is more than a week and a day old has been failing.
            Check(
                backupName,
                backupOn && backupDay != null && LocalDate.now().toEpochDay() - backupDay <= 8,
                when {
                    !backupOn -> no
                    backupDay == null -> backupNone
                    else -> LocalDate.ofEpochDay(backupDay).toString()
                },
                optional = !backupOn
            ),
            yesNo(echoName, AcousticEchoCanceler.isAvailable(), optional = true)
        )
    }
    val checks = system + permissions

    val manual = stringArrayResource(R.array.check_manual)
    val prefs = remember { context.getSharedPreferences("self_check", Context.MODE_PRIVATE) }
    var tried by remember { mutableStateOf(prefs.getStringSet("tried", null).orEmpty().toSet()) }
    fun flip(index: Int) {
        val key = index.toString()
        tried = if (key in tried) tried - key else tried + key
        prefs.edit().putStringSet("tried", tried).apply()
    }

    val testTitle = stringResource(R.string.check_test_title)
    val testSet = stringResource(R.string.check_test_set)
    val testFailed = stringResource(R.string.check_test_failed)
    val copied = stringResource(R.string.copied)

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun report(): String = buildString {
        appendLine("Anvo ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_TYPE}), Android ${Build.VERSION.RELEASE}, ${Build.MODEL}")
        checks.forEach { appendLine("${it.mark} ${it.name}: ${it.detail}") }
        manual.forEachIndexed { i, text -> appendLine("${if (i.toString() in tried) Marks.done else "-"} $text") }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconSlot(stringResource(R.string.back), onBack) { BackIcon(colors.onBackground) }
        Text(stringResource(R.string.check_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.check_legend), style = MaterialTheme.typography.bodySmall)
        checks.forEach { check ->
            val tint = if (!check.ok && !check.optional) colors.error else colors.onBackground
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth()) {
                LineIcon(
                    if (check.ok) Glyph.CHECK else if (check.optional) Glyph.DASH else Glyph.CLOSE, tint,
                    Modifier.padding(end = 10.dp).size(18.dp), description = check.mark
                )
                Text("${check.name}: ${check.detail}", color = tint)
            }
        }

        // The whole path of a reminder: stored, alarm, receiver, notification.
        OutlinedButton(
            onClick = {
                val task = taskStore(context).add(System.currentTimeMillis() + 60_000, testTitle)
                if (task == null) toast(testFailed) else {
                    AndroidTaskScheduler(context).schedule(task)
                    reads++
                    toast(testSet)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.check_test)) }

        Text(stringResource(R.string.check_manual_title), style = MaterialTheme.typography.titleSmall)
        manual.forEachIndexed { i, text ->
            Row(Modifier.fillMaxWidth().clickable { flip(i) }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = i.toString() in tried, onCheckedChange = { flip(i) })
                Text(text, modifier = Modifier.weight(1f))
            }
        }

        OutlinedButton(
            onClick = { clipboard.setText(AnnotatedString(report())); toast(copied) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.check_copy)) }
    }
}
