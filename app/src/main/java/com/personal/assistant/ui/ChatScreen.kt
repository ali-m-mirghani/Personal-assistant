package com.personal.assistant.ui

import com.personal.assistant.net.AndroidKeys
import com.personal.assistant.net.Keys
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalUriHandler
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.launch
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.personal.assistant.R
import com.personal.assistant.ai.Source
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.lang.LanguageDetector
import com.personal.assistant.voice.SpeakResult
import com.personal.assistant.voice.SpeechError
import com.personal.assistant.voice.SpeechInput
import com.personal.assistant.voice.SpeechListener
import com.personal.assistant.voice.SpeechOutput

@Composable
fun ChatScreen(
    vm: ChatViewModel,
    settings: SettingsStore,
    speechInput: SpeechInput,
    speechOutput: SpeechOutput,
    onOpenSettings: () -> Unit,
    onOpenMemory: () -> Unit
) {
    val context = LocalContext.current
    val uiLang = if (LocalConfiguration.current.locales[0].language == "ar") "ar" else "en"
    val inputState = rememberSaveable { mutableStateOf("") }
    var voiceLang by rememberSaveable { mutableStateOf(uiLang) }
    var listening by remember { mutableStateOf(false) }
    var processing by remember { mutableStateOf(false) }
    var speak by remember { mutableStateOf(settings.speakReplies) }
    val listState = rememberLazyListState()
    val count = vm.messages.size
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(count, vm.pending) {
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    // Speak each new assistant reply once, in the language of the reply.
    val last = vm.messages.lastOrNull()
    LaunchedEffect(last?.id) {
        if (last != null && !last.fromUser && last.body !is MessageBody.Notice && last.body !is MessageBody.ContactsFound && last.body !is MessageBody.Web && last.id > vm.lastSpokenId) {
            vm.lastSpokenId = last.id
            if (speak) {
                val text = last.body.resolve(LocaleContext.forLanguage(context, last.lang))
                val lang = LanguageDetector.detect(text, uiLang)
                if (speechOutput.speak(text, lang) == SpeakResult.VOICE_MISSING) {
                    vm.addNoticeOnce(NoticeKind.TTS_MISSING, lang)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { speechInput.cancel() }
    }

    val listener = remember(voiceLang) {
        object : SpeechListener {
            override fun onPartial(text: String) {
                inputState.value = text
            }

            override fun onFinal(text: String) {
                inputState.value = text
                listening = false
            }

            override fun onProcessing() {
                processing = true
            }

            override fun onCancelled() {
                listening = false
            }

            override fun onError(error: SpeechError) {
                listening = false
                when (error) {
                    SpeechError.NO_SPEECH -> vm.addNotice(NoticeKind.NO_SPEECH)
                    SpeechError.PERMISSION -> vm.addNotice(NoticeKind.MIC_DENIED)
                    SpeechError.RECOGNIZER_MISSING,
                    SpeechError.LANGUAGE_UNAVAILABLE -> vm.addNotice(NoticeKind.STT_MISSING, voiceLang)
                    SpeechError.GENERIC -> vm.addNotice(NoticeKind.STT_ERROR)
                    SpeechError.LOW_MEMORY -> vm.addNotice(NoticeKind.STT_LOW_MEMORY)
                }
            }

            override fun onNotLocal() {
                vm.addNoticeOnce(NoticeKind.STT_NOT_LOCAL)
            }
        }
    }

    val startListening: () -> Unit = {
        speechOutput.stop()
        listening = true
        processing = false
        speechInput.start(voiceLang, listener)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening() else vm.addNotice(NoticeKind.MIC_DENIED)
    }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.onContactsPermissionResult(granted)
    }
    LaunchedEffect(vm.contactsPermissionRequest) {
        if (vm.contactsPermissionRequest) {
            vm.contactsPermissionRequestShown()
            contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }
    val callLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.onCallPermissionResult(granted)
    }
    LaunchedEffect(vm.callPermissionRequest) {
        if (vm.callPermissionRequest) {
            vm.callPermissionRequestShown()
            callLauncher.launch(Manifest.permission.CALL_PHONE)
        }
    }
    val onMicClick: () -> Unit = {
        if (listening) {
            speechInput.stop()
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startListening()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(vm.listenRequest) {
        if (vm.listenRequest) {
            vm.listenRequest = false
            if (!listening) onMicClick()
        }
    }

    if (listening) {
        ListeningView(
            words = inputState.value,
            processing = processing,
            onStop = { speechInput.stop() },
            onCancel = { speechInput.cancel(); listening = false }
        )
    }

    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var sheetOpen by remember { mutableStateOf(false) }
    val partial by vm.partialReply.collectAsState()
    LaunchedEffect(partial.length) {
        if (partial.isNotEmpty()) listState.scrollToItem(vm.messages.size, Int.MAX_VALUE / 2)
    }
    var chatsVersion by remember { mutableStateOf(0) }
    var chatQuery by rememberSaveable { mutableStateOf("") }
    val keys = remember { AndroidKeys.get(context) }
    var online by remember { mutableStateOf(keys.flag(Keys.ONLINE)) }
    fun setOnline(on: Boolean) {
        online = on
        keys.flag(Keys.ONLINE, on)
        if (!on) vm.searchMode = false
    }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ChatDrawer(
                userName = settings.userName,
                // Read again each time the list opens or closes, and after a delete.
                chats = remember(drawer.targetValue, chatsVersion, count, chatQuery) { vm.chats(chatQuery) },
                query = chatQuery,
                onQuery = { chatQuery = it },
                onRenameChat = { id, title -> vm.renameChat(id, title); chatsVersion++ },
                onNewChat = { speechOutput.stop(); vm.newChat(); scope.launch { drawer.close() } },
                onOpenChat = { speechOutput.stop(); vm.openChat(it); scope.launch { drawer.close() } },
                onDeleteChat = { vm.deleteChat(it); chatsVersion++ },
                onMemory = onOpenMemory,
                onCommand = { vm.send(it); scope.launch { drawer.close() } },
                onSettings = onOpenSettings
            )
        }
    ) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Top bar: menu, title, speaker toggle
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconSlot(stringResource(R.string.cd_menu), { scope.launch { drawer.open() } }) { MenuIcon(colors.onBackground) }
            Text(
                text = "ANVO",
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif, letterSpacing = 8.sp)
            )
            IconSlot(stringResource(R.string.cd_new_chat), { speechOutput.stop(); vm.newChat() }) { PlusIcon(colors.onBackground) }
            IconSlot(
                stringResource(if (speak) R.string.cd_speak_on else R.string.cd_speak_off),
                {
                    speak = !speak
                    settings.speakReplies = speak
                    if (!speak) speechOutput.stop()
                }
            ) { SpeakerIcon(speak, colors.onBackground) }
        }

        // Messages or the empty greeting
        if (vm.messages.isEmpty()) {
            val hour = remember { java.time.LocalTime.now().hour }
            val greeting = stringResource(if (hour in 4..11) R.string.hello_morning else R.string.hello_evening)
            val name = settings.userName.trim()
            val morning = stringResource(R.string.command_morning)
            val tasks = stringResource(R.string.chip_tasks)
            val message = stringResource(R.string.chip_message)
            val messageStart = stringResource(R.string.chip_message_start)
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                AnvoLogo(Modifier.fillMaxWidth(0.82f).weight(1f, fill = false))
                Text(
                    text = if (name.isEmpty()) greeting else greeting + stringResource(R.string.hello_comma) + name,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                Text(stringResource(R.string.hello_start), color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(morning) { vm.send(morning) }
                    Chip(tasks) { vm.send(tasks) }
                    Chip(message) { inputState.value = messageStart }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(Appearance.look.spacing.dp)
            ) {
                items(vm.messages, key = { it.id }) { MessageItem(it) }
                if (partial.isNotEmpty()) {
                    item(key = "partial") { Text(partial, style = MaterialTheme.typography.bodyLarge) }
                } else if (vm.busy) {
                    item(key = "thinking") { ThinkingRow() }
                }
            }
        }

        vm.pending?.let { card ->
            val cardContext = LocaleContext.forLanguage(context, vm.pendingLang)
            CompositionLocalProvider(
                LocalContext provides cardContext,
                LocalConfiguration provides cardContext.resources.configuration
            ) {
                PendingCard(card, vm::chooseContact, vm::confirmPending, vm::cancelPending)
            }
        }

        Attachments(
            open = sheetOpen,
            onClose = { sheetOpen = false },
            onCommand = { vm.send(it) },
            onSaveText = vm::offerShared,
            onFill = { inputState.value = it }
        )

        // Input card
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            shape = RoundedCornerShape(30.dp),
            color = colors.surfaceVariant,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)) {
                if (listening && processing) {
                    Text(
                        text = stringResource(R.string.speech_processing),
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary
                    )
                }
                if (vm.searchMode) {
                    Text(
                        text = stringResource(R.string.search_mode_on),
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary
                    )
                }
                NativeInput(
                    value = inputState.value,
                    onChange = { inputState.value = it },
                    hint = stringResource(R.string.chat_hint),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircleButton(
                        background = colors.surfaceVariant,
                        description = stringResource(R.string.cd_attach),
                        onClick = { sheetOpen = true }
                    ) { PlusIcon(colors.onSurfaceVariant) }
                    Spacer(Modifier.padding(4.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, colors.outline),
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { voiceLang = if (voiceLang == "ar") "en" else "ar" }
                    ) {
                        Text(
                            text = stringResource(if (voiceLang == "ar") R.string.lang_ar else R.string.lang_en),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.padding(4.dp))
                    CircleButton(
                        background = if (online) colors.primary else colors.surfaceVariant,
                        description = stringResource(if (online) R.string.cd_online_on else R.string.cd_online_off),
                        onClick = { setOnline(!online) }
                    ) { GlobeIcon(if (online) colors.onPrimary else colors.onSurfaceVariant) }
                    Spacer(Modifier.padding(4.dp))
                    CircleButton(
                        background = if (vm.searchMode) colors.primary else colors.surfaceVariant,
                        description = stringResource(R.string.cd_search_mode),
                        onClick = {
                            if (!vm.searchMode) setOnline(true) // searching needs the connection
                            vm.searchMode = !vm.searchMode
                        }
                    ) { SearchIcon(if (vm.searchMode) colors.onPrimary else colors.onSurfaceVariant) }
                    Spacer(Modifier.weight(1f))
                    CircleButton(
                        background = if (listening) colors.tertiary else colors.primary,
                        description = stringResource(R.string.cd_mic),
                        onClick = onMicClick
                    ) { MicIcon(colors.onPrimary) }
                    Spacer(Modifier.padding(4.dp))
                    val canSend = inputState.value.isNotBlank() && !vm.busy
                    CircleButton(
                        background = if (canSend) colors.primary else colors.outlineVariant,
                        description = stringResource(R.string.send),
                        enabled = canSend,
                        onClick = {
                            speechInput.cancel()
                            listening = false
                            speechOutput.stop()
                            vm.send(inputState.value)
                            inputState.value = ""
                        }
                    ) { SendIcon(if (canSend) colors.onPrimary else colors.onSurfaceVariant) }
                }
            }
        }
    }
    }
}

/** The https links of a web answer, as buttons that open the browser. */
@Composable
private fun WebLinks(text: String) {
    val uriHandler = LocalUriHandler.current
    Regex("https://\\S+").findAll(text).map { it.value }.distinct().take(8).toList().forEach { url ->
        TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) {
            Text(url.removePrefix("https://").take(45), maxLines = 1)
        }
    }
}

/** Copies the whole message; a long press on the text selects part of it. */
@Composable
private fun CopyButton(text: String) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val done = stringResource(R.string.copied)
    IconSlot(stringResource(R.string.copy), {
        clipboard.setText(AnnotatedString(text))
        // Android 13 and later show their own confirmation.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, done, Toast.LENGTH_SHORT).show()
    }) { CopyIcon(MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun MessageItem(message: ChatMessage) {
    val baseContext = LocalContext.current
    val context = remember(baseContext, message.lang) { LocaleContext.forLanguage(baseContext, message.lang) }
    val colors = MaterialTheme.colorScheme
    val look = Appearance.look
    val bubble = if (!look.userBubble) Color.Transparent
    else Look.color(look.bubble)?.let { Color(it) } ?: colors.primaryContainer
    val text = message.body.resolve(context)
    when {
        message.body is MessageBody.Notice -> Text(
            text = text,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )

        message.fromUser -> Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Surface(
                shape = RoundedCornerShape(look.corner.dp),
                color = bubble,
                contentColor = if (bubble == Color.Transparent || look.bubble.isEmpty()) colors.onSurface
                else if (bubble.luminance() > 0.4f) Color.Black else Color.White,
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                NativeSelectableText(
                    text = text,
                    color = if (bubble == Color.Transparent || look.bubble.isEmpty()) colors.onSurface
                    else if (bubble.luminance() > 0.4f) Color.Black else Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
            CopyButton(text)
        }

        else -> Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            NativeSelectableText(
                text = text,
                color = colors.onBackground,
                modifier = Modifier.fillMaxWidth(),
                family = when (look.responseFont) {
                    1 -> family(look.font)
                    2 -> FontFamily.Monospace
                    else -> FontFamily.Serif
                },
                lineScale = 1.15f * look.linePercent / 100f
            )
            (message.body as? MessageBody.Web)?.let { WebLinks(it.text) }
            CopyButton(text)
            message.source?.let { src ->
                Text(
                    text = context.getString(if (src == Source.MODEL) R.string.badge_model else R.string.badge_rule),
                    modifier = Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Chip(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick)
    ) { Text(label, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge) }
}
