package com.personal.assistant.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.personal.assistant.R
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.features.Alerts
import com.personal.assistant.features.Features
import com.personal.assistant.features.Hijri
import com.personal.assistant.features.PrayerAlerts
import java.time.LocalDate
import kotlin.math.roundToInt

/** Hijri day correction, birthday reminders (idea 39) and adhan alerts (idea 56). */
@Composable
fun OccasionsSettings(settings: SettingsStore) {
    val context = LocalContext.current
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    var adjust by remember { mutableStateOf(settings.hijriAdjust) }
    var birthdays by remember { mutableStateOf(settings.birthdayReminders) }
    var adhan by remember { mutableStateOf(settings.adhanOn) }
    var prayers by remember { mutableStateOf(settings.adhanPrayers) }
    var before by remember { mutableStateOf(settings.adhanBefore) }
    var contactsDenied by remember { mutableStateOf(false) }
    // Read again on return from the system screens.
    var checks by remember { mutableStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) checks++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val city = remember(checks) { Features(context.filesDir).savedCity() }
    val exact = remember(checks, adhan) { Alerts.canExact(context) }
    val notifications = remember(checks) {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()
    }

    val birthdayLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val granted = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        contactsDenied = !granted
        birthdays = granted
        settings.birthdayReminders = granted
        Alerts.birthdays(context, force = true)
        checks++
    }
    val notifyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checks++ }

    Text(stringResource(R.string.hijri_today, Hijri.text(LocalDate.now(), adjust, arabic)))
    Text(stringResource(R.string.hijri_adjust, if (adjust > 0) "+$adjust" else "$adjust"))
    Slider(
        value = adjust.toFloat(),
        onValueChange = { adjust = it.roundToInt(); settings.hijriAdjust = adjust },
        valueRange = -2f..2f,
        steps = 3
    )

    SwitchRow(R.string.setting_birthdays, birthdays) { on ->
        if (on) {
            val wanted = if (Build.VERSION.SDK_INT >= 33) {
                arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.POST_NOTIFICATIONS)
            } else arrayOf(Manifest.permission.READ_CONTACTS)
            birthdayLauncher.launch(wanted)
        } else {
            birthdays = false
            settings.birthdayReminders = false
            Alerts.birthdays(context, force = true)
        }
    }
    if (contactsDenied) Text(stringResource(R.string.birthdays_denied), color = MaterialTheme.colorScheme.error)

    SwitchRow(R.string.setting_adhan, adhan) { on ->
        adhan = on
        settings.adhanOn = on
        Alerts.adhan(context, force = true)
        if (on && Build.VERSION.SDK_INT >= 33) notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (!adhan) return

    if (city == null) Text(stringResource(R.string.adhan_no_city), color = MaterialTheme.colorScheme.error)
    else Text(
        stringResource(R.string.adhan_city, if (arabic) city.names.first() else city.names.last()),
        style = MaterialTheme.typography.bodySmall
    )
    if (!notifications) Text(stringResource(R.string.adhan_no_notifications), color = MaterialTheme.colorScheme.error)
    val names = stringArrayResource(R.array.prayer_names)
    PrayerAlerts.PRAYERS.forEach { index ->
        val label = names[index]
        SwitchRow(label, index in prayers) { on ->
            prayers = if (on) prayers + index else prayers - index
            settings.adhanPrayers = prayers
            Alerts.adhan(context, force = true)
        }
    }
    Text(
        if (before == 0) stringResource(R.string.adhan_before_off) else stringResource(R.string.adhan_before, before)
    )
    Slider(
        value = before.toFloat(),
        onValueChange = { before = it.roundToInt(); settings.adhanBefore = before },
        onValueChangeFinished = { Alerts.adhan(context, force = true) },
        valueRange = 0f..PrayerAlerts.MAX_BEFORE.toFloat(),
        steps = PrayerAlerts.MAX_BEFORE / 5 - 1
    )
    if (!exact) {
        Text(stringResource(R.string.adhan_inexact), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = {
            Alerts.exactSettings(context)?.let { runCatching { context.startActivity(it) } }
        }) { Text(stringResource(R.string.adhan_allow_exact)) }
    }
}
