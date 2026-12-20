package com.personal.assistant

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.ui.ChatScreen
import com.personal.assistant.ui.ChatViewModel
import com.personal.assistant.ui.LocaleContext
import com.personal.assistant.ui.SettingsScreen

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleContext.wrap(newBase, SettingsStore.readUiLanguage(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val settings = remember { SettingsStore(applicationContext) }
                    val vm: ChatViewModel = viewModel()
                    var showSettings by rememberSaveable { mutableStateOf(false) }
                    if (showSettings) {
                        SettingsScreen(
                            settings = settings,
                            onBack = { showSettings = false },
                            onLanguageChanged = { recreate() }
                        )
                    } else {
                        ChatScreen(vm = vm, onOpenSettings = { showSettings = true })
                    }
                }
            }
        }
    }
}
