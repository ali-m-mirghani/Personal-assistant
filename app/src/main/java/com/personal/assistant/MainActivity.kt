package com.personal.assistant

import com.personal.assistant.net.AndroidKeys
import com.personal.assistant.net.Keys
import com.personal.assistant.net.Services
import com.personal.assistant.net.Watches
import com.personal.assistant.net.scheduleWatches
import com.personal.assistant.net.HttpsTransport
import com.personal.assistant.net.Online
import android.content.Intent
import com.personal.assistant.features.AndroidCalendarSource
import com.personal.assistant.features.AndroidPhone
import com.personal.assistant.features.Features
import com.personal.assistant.notify.NotificationFormatter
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
import com.personal.assistant.actions.DeviceActions
import com.personal.assistant.actions.InstalledApps
import com.personal.assistant.actions.WhatsAppModule
import com.personal.assistant.contacts.ContactResolver
import com.personal.assistant.assistant.AssistantSetup
import com.personal.assistant.ai.ChatTitler
import com.personal.assistant.data.Conversations
import com.personal.assistant.ui.MemoryScreen
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.local.LocalModels
import androidx.compose.runtime.LaunchedEffect
import com.personal.assistant.assistant.AnvoWidget
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.tasks.AndroidTaskScheduler
import com.personal.assistant.tasks.taskStore
import com.personal.assistant.notify.AndroidNotificationSource
import com.personal.assistant.ui.AnvoTheme
import com.personal.assistant.ui.AssistantSetupScreen
import com.personal.assistant.ui.ChatDeps
import com.personal.assistant.ui.ChatScreen
import com.personal.assistant.ui.ChatViewModel
import com.personal.assistant.ui.DiagnosticsScreen
import com.personal.assistant.ui.LocaleContext
import com.personal.assistant.ui.SettingsScreen
import com.personal.assistant.ui.resolve
import java.io.File
import com.personal.assistant.voice.SpeechInput
import com.personal.assistant.voice.SpeechOutput

open class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleContext.wrap(newBase, SettingsStore.readUiLanguage(newBase)))
    }

    /** The model is big: free it when the system asks for memory (SPEC.md section 7). */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        LocalModels.peek()?.onTrimMemory(level)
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
                    val features = remember {
                    Features(
                        applicationContext.filesDir,
                        AndroidPhone(applicationContext),
                        AndroidCalendarSource(applicationContext),
                        taskStore(applicationContext),
                        notificationSummary = {
                            val source = AndroidNotificationSource(applicationContext)
                            if (source.hasAccess()) source.current()?.let { NotificationFormatter.summary(it) } else null
                        }
                    )
                    }
                    val models = remember { LocalModels.get(applicationContext, settings) }
                    val keys = remember { AndroidKeys.get(applicationContext) }
                    val vm: ChatViewModel = viewModel()
                    val log = remember {
                        Conversations(
                            File(applicationContext.filesDir, "chats"),
                            File(applicationContext.filesDir, "chat_log.txt")
                        )
                    }
                    vm.attach(
                        ChatDeps(
                            settings,
                            ContactResolver(applicationContext),
                            WhatsAppModule(applicationContext),
                            DeviceActions(applicationContext),
                            InstalledApps(applicationContext),
                            models.backend,
                            models.catalog.confirmAllModelToolCalls,
                            log,
                            { m ->
                                val context = m.lang?.let { LocaleContext.forLanguage(this@MainActivity, it) }
                                    ?: this@MainActivity
                                m.body.resolve(context)
                            },
                            PersonalMemory(File(applicationContext.filesDir, "memory.txt")),
                            AndroidNotificationSource(applicationContext),
                            PersonalMemory(File(applicationContext.filesDir, "notes.txt"), maxEntries = 200),
                            taskStore(applicationContext),
                            AndroidTaskScheduler(applicationContext),
                            features,
                            Online(
                                HttpsTransport(),
                                enabled = { keys.flag(Keys.ONLINE) },
                                searchKey = { keys.get(Keys.SEARCH_KEY) },
                                savedCity = { features.savedCity() },
                                feeds = { features.feeds() }
                            ),
                            Services(
                                HttpsTransport(), keys, Watches(applicationContext.filesDir),
                                reschedule = { scheduleWatches(applicationContext) }
                            ),
                            ChatTitler(models.engine)::title
                        )
                    )
                    // 0 chat, 1 settings, 2 assistant setup, 3 model diagnostics, 4 memory. First run starts on the assistant setup
                    // unless Anvo already is the default assistant.
                    var screen by rememberSaveable {
                        mutableStateOf(
                            if (!settings.onboardingDone && !AssistantSetup.isDefault(applicationContext)) SCREEN_SETUP
                            else SCREEN_CHAT
                        )
                    }
                    // The home screen widget. Only fixed flags are read: other apps can start the assist activity.
                    LaunchedEffect(Unit) {
                        if (savedInstanceState == null) {
                            if (intent.action == Intent.ACTION_SEND) {
                                intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }?.let {
                                    screen = SCREEN_CHAT
                                    vm.offerShared(it)
                                }
                            } else if (intent.getBooleanExtra(AnvoWidget.EXTRA_LISTEN, false)) {
                                screen = SCREEN_CHAT
                                vm.listenRequest = true
                            } else if (intent.getBooleanExtra(AnvoWidget.EXTRA_TASKS, false)) {
                                screen = SCREEN_CHAT
                                vm.send(if (resources.configuration.locales[0].language == "ar") "مهامي" else "my tasks")
                            }
                        }
                    }
                    when (screen) {
                        SCREEN_SETUP -> AssistantSetupScreen(
                            isFirstRun = !settings.onboardingDone,
                            onDone = { settings.onboardingDone = true; screen = SCREEN_CHAT }
                        )
                        SCREEN_SETTINGS -> SettingsScreen(
                            settings = settings,
                            onBack = { screen = SCREEN_CHAT },
                            onLanguageChanged = { recreate() },
                            onOpenAssistantSetup = { screen = SCREEN_SETUP },
                            models = models,
                            onOpenDiagnostics = { screen = SCREEN_DIAGNOSTICS },
                            log = log
                        )
                        SCREEN_DIAGNOSTICS -> DiagnosticsScreen(models = models, onBack = { screen = SCREEN_SETTINGS })
                        SCREEN_MEMORY -> MemoryScreen(onBack = { screen = SCREEN_CHAT })
                        else -> ChatScreen(
                            vm = vm,
                            settings = settings,
                            speechInput = speechInput,
                            speechOutput = speechOutput,
                            onOpenSettings = { screen = SCREEN_SETTINGS },
                            onOpenMemory = { screen = SCREEN_MEMORY }
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val SCREEN_CHAT = 0
        const val SCREEN_SETTINGS = 1
        const val SCREEN_SETUP = 2
        const val SCREEN_DIAGNOSTICS = 3
        const val SCREEN_MEMORY = 4
    }
}
