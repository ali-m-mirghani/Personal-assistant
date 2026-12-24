package com.personal.assistant.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.personal.assistant.R
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.features.Alerts
import com.personal.assistant.tasks.Reminders
import kotlin.math.roundToInt

/** Exact reminders (idea 34) and the automatic summaries (ideas 4, 59, 74). */
@Composable
fun ReminderSettings(settings: SettingsStore) {
    val context = LocalContext.current
    var exact by remember { mutableStateOf(settings.exactReminders) }
    var morning by remember { mutableStateOf(settings.morningDigest) }
    var minute by remember { mutableStateOf(settings.morningMinute) }
    var weekly by remember { mutableStateOf(settings.weeklyDigest) }
    var monthly by remember { mutableStateOf(settings.monthlyDigest) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun digest(on: Boolean, save: () -> Unit) {
        save()
        Reminders.digests(context)
        if (on && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    SwitchRow(R.string.setting_exact_reminders, exact) { on ->
        exact = on
        settings.exactReminders = on
        Reminders.reschedule(context)
        if (on && !Alerts.canExact(context)) {
            Alerts.exactSettings(context)?.let { runCatching { context.startActivity(it) } }
        }
    }
    Text(stringResource(R.string.battery_hint), style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = {
        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }) { Text(stringResource(R.string.battery_open)) }

    SwitchRow(R.string.setting_morning_digest, morning) { on ->
        morning = on
        digest(on) { settings.morningDigest = on }
    }
    if (morning) {
        Text(stringResource(R.string.morning_time, "%02d:%02d".format(java.util.Locale.US, minute / 60, minute % 60)))
        // Half-hour steps from 4:00 to 11:00.
        Slider(
            value = minute.toFloat(),
            onValueChange = { minute = (it / 30).roundToInt() * 30 },
            onValueChangeFinished = { settings.morningMinute = minute; Reminders.digests(context) },
            valueRange = 240f..660f,
            steps = 13
        )
    }
    SwitchRow(R.string.setting_weekly_digest, weekly) { on ->
        weekly = on
        digest(on) { settings.weeklyDigest = on }
    }
    SwitchRow(R.string.setting_monthly_digest, monthly) { on ->
        monthly = on
        digest(on) { settings.monthlyDigest = on }
    }
}
