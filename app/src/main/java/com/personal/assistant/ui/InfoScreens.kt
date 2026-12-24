package com.personal.assistant.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.personal.assistant.BuildConfig
import com.personal.assistant.R
import com.personal.assistant.features.CommandGuide

@Composable
private fun InfoPage(titleRes: Int, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        IconSlot(stringResource(R.string.back), onBack) { BackIcon(colors.onBackground) }
        Text(stringResource(titleRes), style = MaterialTheme.typography.titleLarge)
        content()
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val subject = "Anvo ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MODEL}"
    InfoPage(R.string.about_title, onBack) {
        Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME))
        Text(stringResource(R.string.about_privacy_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.about_privacy_body))
        Text(stringResource(R.string.about_licenses_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.about_licenses_body))
        OutlinedButton(
            onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, subject)
                    .putExtra(Intent.EXTRA_TEXT, subject + "\n\n")
                context.startActivity(Intent.createChooser(send, null))
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.about_feedback)) }
        UpdateCheck()
    }
}

internal class Access(val nameRes: Int, val whyRes: Int, val granted: (Context) -> Boolean)

private fun permission(name: String): (Context) -> Boolean =
    { it.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED }

internal fun accesses(): List<Access> = buildList {
    add(Access(R.string.perm_mic, R.string.perm_mic_why, permission(Manifest.permission.RECORD_AUDIO)))
    add(Access(R.string.perm_contacts, R.string.perm_contacts_why, permission(Manifest.permission.READ_CONTACTS)))
    add(Access(R.string.perm_phone, R.string.perm_phone_why, permission(Manifest.permission.CALL_PHONE)))
    add(Access(R.string.perm_calendar, R.string.perm_calendar_why, permission(Manifest.permission.READ_CALENDAR)))
    add(Access(R.string.perm_calendar_write, R.string.perm_calendar_write_why, permission(Manifest.permission.WRITE_CALENDAR)))
    add(Access(R.string.perm_location, R.string.perm_location_why, permission(Manifest.permission.ACCESS_FINE_LOCATION)))
    if (Build.VERSION.SDK_INT >= 33) {
        add(Access(R.string.perm_notify, R.string.perm_notify_why, permission(Manifest.permission.POST_NOTIFICATIONS)))
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        add(Access(R.string.files_access_all, R.string.files_all_hint) { android.os.Environment.isExternalStorageManager() })
    }
}

/** Every access Anvo can hold, whether it is granted and why it is asked. Changes happen in Android settings. */
@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var checks by remember { mutableStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) checks++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val listener = remember(checks) {
        Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            .orEmpty().split(':').any { it.substringBefore('/') == context.packageName }
    }

    InfoPage(R.string.permissions_title, onBack) {
        accesses().forEach { access ->
            val granted = remember(checks) { access.granted(context) }
            AccessRow(access.nameRes, access.whyRes, granted)
        }
        AccessRow(R.string.perm_listener, R.string.perm_listener_why, listener)
        OutlinedButton(
            onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.perm_open_app)) }
        OutlinedButton(
            onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.perm_open_listener)) }
    }
}

@Composable
private fun AccessRow(nameRes: Int, whyRes: Int, granted: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column {
        Text(stringResource(nameRes), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(if (granted) R.string.perm_granted else R.string.perm_denied),
            color = if (granted) colors.primary else colors.onSurfaceVariant
        )
        Text(stringResource(whyRes), style = MaterialTheme.typography.bodySmall)
    }
}

/** "What can I say?": the fixed phrases with a search; a tap puts the example in the input box. */
@Composable
fun CommandsScreen(arabic: Boolean, onBack: () -> Unit, onPick: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(query, arabic) { CommandGuide.search(query, arabic) }
    val colors = MaterialTheme.colorScheme
    InfoPage(R.string.commands_title, onBack) {
        Text(stringResource(R.string.commands_hint), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.commands_search)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (found.isEmpty()) Text(stringResource(R.string.commands_none), color = colors.onSurfaceVariant)
        found.forEach { group ->
            Text(group.title(arabic), style = MaterialTheme.typography.titleSmall, color = colors.tertiary)
            if (group.online) Text(stringResource(R.string.commands_online), style = MaterialTheme.typography.bodySmall)
            group.examples(arabic).forEach { example ->
                Text(example, modifier = Modifier.fillMaxWidth().clickable { onPick(example) }.padding(vertical = 8.dp))
            }
        }
    }
}
