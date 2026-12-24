package com.personal.assistant.ui

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.personal.assistant.R
import com.personal.assistant.notify.NotificationKind
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.personal.assistant.data.SettingsStore

/** One row per notification type (idea 122); each opens Android's own screen, where it is switched on or off. */
@Composable
fun NotificationsSettings(settings: SettingsStore) {
    val context = LocalContext.current
    var notifyDone by remember { mutableStateOf(settings.notifyDone) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    // Read again on return from the system screens.
    var reads by remember { mutableStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) reads++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val manager = remember { context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
    val (all, on) = remember(reads) {
        NotificationKind.entries.forEach { it.ensure(context, manager) }
        manager.areNotificationsEnabled() to NotificationKind.entries.filter { it.enabled(manager) }.toSet()
    }

    fun open(action: String, channel: String? = null) {
        val intent = Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        if (channel != null) intent.putExtra(Settings.EXTRA_CHANNEL_ID, channel)
        runCatching { context.startActivity(intent) }
    }

    Text(stringResource(R.string.notifications_hint), style = MaterialTheme.typography.bodySmall)
    if (!all) Text(stringResource(R.string.notifications_all_off), color = MaterialTheme.colorScheme.error)
    SwitchRow(R.string.setting_notify_done, notifyDone) { on ->
        notifyDone = on
        settings.notifyDone = on
        if (on && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    ReminderSettings(settings)
    NotificationKind.entries.forEach { kind ->
        Row(
            modifier = Modifier.fillMaxWidth()
                .clickable { open(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, kind.channel) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(kind.label), modifier = Modifier.weight(1f))
            val active = all && kind in on
            Text(
                stringResource(if (active) R.string.notification_on else R.string.notification_off),
                color = if (active) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
            )
        }
    }
    OutlinedButton(onClick = { open(Settings.ACTION_APP_NOTIFICATION_SETTINGS) }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.notifications_app))
    }
}
