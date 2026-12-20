package com.personal.assistant

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.ui.AnvoTheme
import com.personal.assistant.ui.ChatScreen
import com.personal.assistant.ui.ChatViewModel
import com.personal.assistant.ui.LocaleContext
import com.personal.assistant.ui.SettingsScreen
import com.personal.assistant.voice.SpeechInput
import com.personal.assistant.voice.SpeechOutput

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleContext.wrap(newBase, SettingsStore.readUiLanguage(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AnvoTheme {
                val bg = MaterialTheme.colorScheme.background
                val dark = isSystemInDarkTheme()
                SideEffect {
                    window.statusBarColor = bg.toArgb()
                    window.navigationBarColor = bg.toArgb()
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = !dark
                    controller.isAppearanceLightNavigationBars = !dark
                }
                Surface(modifier = Modifier.fillMaxSize(), color = bg) {
                    val settings = remember { SettingsStore(applicationContext) }
                    val speechInput = remember { SpeechInput(applicationContext) }
                    val speechOutput = remember { SpeechOutput(applicationContext) }
                    DisposableEffect(Unit) {
                        onDispose {
                            speechInput.destroy()
                            speechOutput.shutdown()
                        }
                    }
                    val vm: ChatViewModel = viewModel()
                    var showSettings by rememberSaveable { mutableStateOf(false) }
                    if (showSettings) {
                        SettingsScreen(
                            settings = settings,
                            onBack = { showSettings = false },
                            onLanguageChanged = { recreate() }
                        )
                    } else {
                        ChatScreen(
                            vm = vm,
                            settings = settings,
                            speechInput = speechInput,
                            speechOutput = speechOutput,
                            onOpenSettings = { showSettings = true }
                        )
                    }
                }
            }
        }
    }
}
