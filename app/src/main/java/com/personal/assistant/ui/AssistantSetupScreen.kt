package com.personal.assistant.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.personal.assistant.R
import com.personal.assistant.assistant.AssistantSetup

/**
 * First-run screen and the "Default assistant" entry in settings. Explains the gesture, asks for the
 * assistant role (or opens the settings screen) and re-checks the result when the user comes back.
 */
@Composable
fun AssistantSetupScreen(isFirstRun: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var isDefault by remember { mutableStateOf(AssistantSetup.isDefault(context)) }
    var openFailed by remember { mutableStateOf(false) }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = AssistantSetup.isDefault(context)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) isDefault = AssistantSetup.isDefault(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val fresh = !Appearance.look.classic
        if (fresh) BreathingFlower(200.dp) else AnvoLogo(Modifier.fillMaxWidth(0.6f))
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.onboarding_title),
            style = if (fresh) MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            else MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.onboarding_body), textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.onboarding_steps),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(if (isDefault) R.string.onboarding_status_on else R.string.onboarding_status_off),
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center
        )
        if (openFailed) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.onboarding_open_failed),
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(20.dp))

        val requestRole = {
            val intent = AssistantSetup.roleRequestIntent(context)
            if (intent != null) {
                roleLauncher.launch(intent)
            } else {
                openFailed = !AssistantSetup.openSettings(context)
            }
            Unit
        }
        if (!isDefault) {
            if (fresh) PillButton(stringResource(R.string.onboarding_set), onClick = requestRole)
            else Button(onClick = { requestRole() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.onboarding_set)) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { openFailed = !AssistantSetup.openSettings(context) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.onboarding_open_settings)) }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onDone) {
                Text(stringResource(if (isFirstRun) R.string.onboarding_skip else R.string.back))
            }
        } else if (fresh) {
            PillButton(stringResource(R.string.onboarding_continue), onClick = onDone)
        } else {
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.onboarding_continue))
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.onboarding_fallback_hint),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
