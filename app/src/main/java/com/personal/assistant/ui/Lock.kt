package com.personal.assistant.ui

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.TextButton
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.personal.assistant.R

/** Whether the user proved who they are. Forgotten with the process, or after 30 seconds in the background. */
object AppLock {
    var unlocked by mutableStateOf(false)
    private var leftAt = 0L

    fun left() {
        leftAt = SystemClock.elapsedRealtime()
    }

    fun returned() {
        if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > 30_000) unlocked = false
        leftAt = 0
    }

    /** Without a screen lock there is nothing to check against, so the app never locks the user out. */
    fun possible(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
}

/** Returns a function that asks for fingerprint, face or the screen lock, then runs the given action. */
@Composable
fun rememberAuthenticator(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    val title = stringResource(R.string.lock_prompt)
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val keyguard = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) pending?.invoke()
        pending = null
    }
    return ask@{ done ->
        if (!AppLock.possible(context)) {
            done()
            return@ask
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val builder = BiometricPrompt.Builder(context).setTitle(title)
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }
            builder.build().authenticate(
                CancellationSignal(), context.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done()
                })
        } else {
            @Suppress("DEPRECATION")
            val intent = context.getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(title, null)
            pending = done
            keyguard.launch(intent)
        }
    }
}

/** Covers what is behind it until the user unlocks. */
@Composable
fun LockScreen(onBack: (() -> Unit)? = null) {
    val ask = rememberAuthenticator()
    val unlock = { ask { AppLock.unlocked = true } }
    LaunchedEffect(Unit) { unlock() }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!Appearance.look.classic) Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            BreathingFlower(220.dp)
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.lock_title), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(32.dp))
            PillButton(stringResource(R.string.lock_unlock), onClick = unlock)
            if (onBack != null) TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
        } else Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            AnvoLogo(Modifier.fillMaxWidth(0.6f))
            Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.height(24.dp))
            Button(onClick = unlock, modifier = Modifier.fillMaxWidth(0.7f).height(48.dp)) { Text(stringResource(R.string.lock_unlock)) }
            if (onBack != null) TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
        }
    }
}
