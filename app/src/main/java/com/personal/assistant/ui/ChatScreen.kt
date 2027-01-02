package com.personal.assistant.ui

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.personal.assistant.features.VoiceConfirm
import com.personal.assistant.features.BreakTracker
import com.personal.assistant.features.Amounts
import com.personal.assistant.learning.Reason
import android.app.KeyguardManager
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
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
import androidx.compose.foundation.background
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.personal.assistant.R
import com.personal.assistant.features.ChatPage
import com.personal.assistant.ai.Source
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.data.ChatLimit
import com.personal.assistant.data.Conversations
import com.personal.assistant.features.ChatPresence
import com.personal.assistant.features.Markdown
import com.personal.assistant.notify.DoneNotifier
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.personal.assistant.lang.LanguageDetector
import com.personal.assistant.voice.SpeakResult
import com.personal.assistant.voice.SpeechError
import com.personal.assistant.voice.SpeechInput
import com.personal.assistant.voice.SpeechListener
import com.personal.assistant.voice.SpeechOutput

/** Outlives the screen, so visiting the settings does not restart the sitting. */
private val breaks = BreakTracker()

@Composable
fun ChatScreen(
    vm: ChatViewModel,
    settings: SettingsStore,
    speechInput: SpeechInput,
    speechOutput: SpeechOutput,
    onOpenSettings: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenPersona: () -> Unit
) {
    val context = LocalContext.current
    val uiLang = if (LocalConfiguration.current.locales[0].language == "ar") "ar" else "en"
    val inputState = rememberSaveable { mutableStateOf("") }
    var voiceLang by rememberSaveable { mutableStateOf(settings.voiceLang.ifEmpty { uiLang }) }
    var guideOpen by rememberSaveable { mutableStateOf(false) }
    var exportOpen by rememberSaveable { mutableStateOf(false) }
    var hideAmounts by remember { mutableStateOf(settings.hideAmounts) }
    fun shown(text: String) = if (hideAmounts) Amounts.hide(text) else text
    var holding by remember { mutableStateOf(false) }
    var voiceInput by remember { mutableStateOf(false) }
    var listenForCard by remember { mutableStateOf(false) }
    var conversation by remember { mutableStateOf(false) }
    fun phoneLocked() = !settings.voiceWhenLocked &&
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
    var listening by remember { mutableStateOf(false) }
    var processing by remember { mutableStateOf(false) }
    var speak by remember { mutableStateOf(settings.speakReplies) }
    val listState = rememberLazyListState()
    val view = LocalView.current
    var wasListening by remember { mutableStateOf(false) }
    LaunchedEffect(listening) {
        if (listening != wasListening && settings.haptics && !settings.quietNow()) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        wasListening = listening
    }
    val count = vm.messages.size
    var previewed by remember { mutableStateOf<com.personal.assistant.files.Document?>(null) }
    // A file not yet approved (idea 18).
    var draft by remember { mutableStateOf<Pair<com.personal.assistant.files.Document, ByteArray>?>(null) }
    val colors = MaterialTheme.colorScheme

    // Back to the newest page when another chat is opened.
    var pages by remember(vm.messages.firstOrNull()?.id) { mutableStateOf(1) }

    LaunchedEffect(count, vm.pending) {
        if (count > 0) listState.animateScrollToItem(ChatPage.row(count, pages, ChatPage.shown(count, pages) - 1))
    }

    // A chat that is opened, or changed while the app was away, is shown at its end.
    suspend fun toEnd() {
        val total = vm.messages.size
        if (total > 0) listState.scrollToItem(ChatPage.row(total, pages, ChatPage.shown(total, pages) - 1), Int.MAX_VALUE / 2)
    }
    var returned by remember { mutableStateOf(0) }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var left: Int? = null
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) left = vm.messages.size
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START && left != null &&
                (left != vm.messages.size || vm.busy)
            ) returned++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(vm.messages.firstOrNull()?.id, returned) {
        androidx.compose.runtime.withFrameNanos {}
        toEnd()
    }

    var filesOpen by remember { mutableStateOf(false) }

    // The message being read aloud, for its stop button.
    var readingId by remember { mutableStateOf<Long?>(null) }

    // Speak each new assistant reply once, in the language of the reply. A waiting message may follow it
    // at once, so this is the last answer and not the last message.
    val last = vm.messages.lastOrNull { !it.fromUser }
    LaunchedEffect(last?.id) {
        if (last != null && !last.fromUser && last.body !is MessageBody.Notice && last.body !is MessageBody.ContactsFound && last.body !is MessageBody.Web && last.body !is MessageBody.FromFile && last.body !is MessageBody.Personal && last.id > vm.lastSpokenId) {
            vm.lastSpokenId = last.id
            if (speak && !settings.quietNow()) {
                val text = Markdown.plain(shown(last.body.resolve(LocaleContext.forLanguage(context, last.lang))))
                val lang = LanguageDetector.detect(text, uiLang)
                when (speechOutput.speak(text, lang)) {
                    SpeakResult.SPOKEN -> readingId = last.id
                    SpeakResult.VOICE_MISSING -> vm.addNoticeOnce(NoticeKind.TTS_MISSING, lang)
                    SpeakResult.NOT_READY -> Unit
                }
            }
        }
    }

    val lastSent = vm.messages.lastOrNull { it.fromUser }?.id
    LaunchedEffect(lastSent) {
        if (lastSent != null && settings.breakReminder &&
            breaks.activity(System.currentTimeMillis(), settings.breakMinutes)
        ) vm.addNotice(NoticeKind.TAKE_BREAK)
    }

    DisposableEffect(speechOutput) {
        speechOutput.onFinished = { readingId = null }
        onDispose { speechOutput.onFinished = {} }
    }

    val undoOffer = vm.undo
    LaunchedEffect(undoOffer) {
        if (undoOffer != null) {
            kotlinx.coroutines.delay(8_000)
            vm.dismissUndo(undoOffer)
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
                listening = false
                if (text.trim().trimEnd('.', '!') in setOf("توقف", "انتهى", "stop")) {
                    conversation = false
                    return
                }
                val answer = if (settings.voiceConfirm && vm.pending != null) VoiceConfirm.answer(text) else null
                if (answer == null) {
                    inputState.value = text
                    voiceInput = true
                } else {
                    inputState.value = ""
                    vm.voiceAnswer(answer, phoneLocked())
                }
            }

            override fun onProcessing() {
                processing = true
            }

            override fun onCancelled() {
                listening = false
                conversation = false
            }

            override fun onError(error: SpeechError) {
                listening = false
                conversation = false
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
        speechInput.start(voiceLang, listener, holding)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // A held button was released while the system asked, so nothing starts then.
        if (!granted) vm.addNotice(NoticeKind.MIC_DENIED) else if (!settings.holdToTalk) startListening()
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
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(vm.calendarPermissionRequest) {
        if (vm.calendarPermissionRequest) {
            vm.calendarPermissionRequestShown()
            calendarLauncher.launch(Manifest.permission.WRITE_CALENDAR)
        }
    }
    PlaceRequests(vm)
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

    val micGranted = {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    // Idea 36. A card is left to the effect below, which listens only for cards a voice may confirm.
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    val listenAgain by androidx.compose.runtime.rememberUpdatedState({
        if (conversation && settings.continuousVoice && vm.pending == null && !listening && !phoneLocked() &&
            micGranted() && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        ) {
            holding = false
            startListening()
        }
    })
    DisposableEffect(speechOutput) {
        speechOutput.onCompleted = { listenAgain() }
        onDispose { speechOutput.onCompleted = {} }
    }
    LaunchedEffect(readingId) {
        if (readingId != null && conversation && settings.continuousVoice && settings.bargeIn && vm.pending == null &&
            !listening && !phoneLocked() && micGranted() &&
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
            com.personal.assistant.voice.BargeIn.heard()
        ) {
            holding = false
            startListening()
        }
    }
    // After a command that was spoken, listen once for the answer to its card.
    LaunchedEffect(vm.pending) {
        if (vm.pending != null && listenForCard && settings.voiceConfirm && vm.voiceConfirmable &&
            !listening && !phoneLocked() && micGranted()
        ) {
            listenForCard = false
            holding = false
            startListening()
        }
    }

    LaunchedEffect(vm.listenRequest) {
        if (vm.listenRequest) {
            vm.listenRequest = false
            if (!listening) onMicClick()
        }
    }

    // No full-screen view while the button is held: it would cover the button.
    if (listening && !holding) {
        ListeningView(
            words = inputState.value,
            processing = processing,
            onStop = { speechInput.stop() },
            onCancel = { speechInput.cancel(); listening = false }
        )
    }

    // A dialog, so the chat and what is typed stay as they are underneath.
    if (guideOpen) {
        Dialog(
            onDismissRequest = { guideOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(Modifier.fillMaxSize(), color = colors.background) {
                CommandsScreen(uiLang == "ar", settings, onBack = { guideOpen = false }) {
                    inputState.value = it
                    guideOpen = false
                }
            }
        }
    }

    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var sheetOpen by remember { mutableStateOf(false) }
    val streamed by vm.partialReply.collectAsState()
    val fromPc by vm.pcReply.collectAsState()
    val partial = if (vm.replyingElsewhere) "" else fromPc.ifEmpty { streamed }
    LaunchedEffect(partial.length) {
        if (partial.isNotEmpty()) {
            val total = vm.messages.size
            listState.scrollToItem(ChatPage.row(total, pages, ChatPage.shown(total, pages)), Int.MAX_VALUE / 2)
        }
    }
    var chatQuery by rememberSaveable { mutableStateOf("") }
    var allOpen by rememberSaveable { mutableStateOf(false) }
    var projectsOpen by rememberSaveable { mutableStateOf(false) }
    var debugOpen by rememberSaveable { mutableStateOf(false) } // temporary: the log screen
    var editing by remember { mutableStateOf<Conversations.Summary?>(null) }
    var edited by remember { mutableStateOf<Pair<Long, String>?>(null) }
    // The latest chats and the limit warning; read off the main thread when they may have changed.
    val drawerChats by produceState(
        emptyList<Conversations.Summary>(), drawer.targetValue, vm.chatsVersion, chatQuery
    ) {
        if (chatQuery.isNotBlank()) delay(250)
        value = vm.chats(chatQuery)
    }
    val fullness by produceState<Pair<Int, Int>?>(null, drawer.targetValue, vm.chatsVersion) {
        val log = vm.saved
        value = if (log == null) null else withContext(Dispatchers.IO) { log.activeCount() to log.limit }
    }
    val limitWarning = fullness?.let { (count, limit) ->
        if (ChatLimit.state(count, limit) == ChatLimit.State.OK) null
        else stringResource(R.string.chats_count_warning, count, limit)
    }
    // Replies that arrive while something covers the chat are announced by a notification.
    val covered = allOpen || exportOpen || debugOpen
    DisposableEffect(covered) {
        if (!covered) {
            ChatPresence.chatShown()
            DoneNotifier.clear(context)
        }
        onDispose { if (!covered) ChatPresence.chatHidden() }
    }
    // Android 13 asks before any notification. Once, after the first work that took a while.
    val notifyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var worked by remember { mutableStateOf(false) }
    LaunchedEffect(vm.busy) {
        if (vm.busy) worked = true
        else if (worked && Build.VERSION.SDK_INT >= 33 && settings.notifyDone && !settings.askedNotify &&
            vm.pending == null && !vm.contactsPermissionRequest && !vm.callPermissionRequest &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            settings.askedNotify = true
            notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val keys = remember { AndroidKeys.get(context) }
    var online by remember { mutableStateOf(keys.flag(Keys.ONLINE)) }
    fun setOnline(on: Boolean) {
        online = on
        keys.flag(Keys.ONLINE, on)
        if (!on) vm.searchMode = false
    }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }

    // An answer counts as seen once the conversation is on screen, not behind the side menu.
    LaunchedEffect(drawer.isClosed, vm.messages.size) { if (drawer.isClosed) vm.markSeen() }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ChatDrawer(
                userName = settings.displayName,
                chats = drawerChats,
                query = chatQuery,
                onQuery = { chatQuery = it },
                limitWarning = limitWarning,
                onEditChat = { editing = it },
                onViewAll = if (vm.saved == null) null else {
                    { allOpen = true; scope.launch { drawer.close() } }
                },
                onNewChat = { speechOutput.stop(); vm.newChat(); scope.launch { drawer.close() } },
                onOpenChat = { speechOutput.stop(); vm.openChat(it); scope.launch { drawer.close() } },
                onMemory = onOpenMemory,
                onPersona = onOpenPersona,
                onProjects = { projectsOpen = true; scope.launch { drawer.close() } },
                onSettings = onOpenSettings,
                shownTitle = ::shown,
                onShare = if (vm.privateChat || vm.messages.isEmpty() || vm.busy) null else {
                    { speechOutput.stop(); exportOpen = true; scope.launch { drawer.close() } }
                },
                onCommands = { guideOpen = true; scope.launch { drawer.close() } },
                stateOf = vm::chatState
            )
        }
    ) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Top bar: menu, title, speaker toggle
        val fresh = !Appearance.look.classic
        if (fresh) NewTopBar(
            project = vm.project?.name,
            online = online,
            speak = speak,
            private = vm.privateChat,
            hideAmounts = hideAmounts,
            onMenu = { scope.launch { drawer.open() } },
            onSpeak = {
                speak = !speak
                settings.speakReplies = speak
                if (!speak) speechOutput.stop()
            },
            onPrivate = { speechOutput.stop(); vm.togglePrivate() },
            onNewChat = { speechOutput.stop(); vm.newChat() },
            onAmounts = {
                speechOutput.stop()
                hideAmounts = !hideAmounts
                settings.hideAmounts = hideAmounts
            },
            onLog = { debugOpen = true }
        ) else Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconSlot(stringResource(R.string.cd_menu), { scope.launch { drawer.open() } }) { MenuIcon(colors.onBackground) }
            Text(
                text = vm.project?.name ?: "ANVO",
                maxLines = 1,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium.let {
                    // A project name is ordinary text; only the word ANVO takes the logo face.
                    if (vm.project == null) it.copy(fontFamily = Cinzel, letterSpacing = 8.sp) else it
                }
            )
            IconSlot(stringResource(R.string.debug_log), { debugOpen = true }) { LineIcon(Glyph.BUG, MaterialTheme.colorScheme.onBackground) }
            IconSlot(
                stringResource(if (vm.privateChat) R.string.cd_private_off else R.string.cd_private_on),
                { speechOutput.stop(); vm.togglePrivate() }
            ) { PrivateIcon(if (vm.privateChat) colors.primary else colors.onSurfaceVariant) }
            IconSlot(
                stringResource(if (hideAmounts) R.string.cd_amounts_show else R.string.cd_amounts_hide),
                {
                    speechOutput.stop()
                    hideAmounts = !hideAmounts
                    settings.hideAmounts = hideAmounts
                }
            ) { EyeIcon(hideAmounts, if (hideAmounts) colors.primary else colors.onSurfaceVariant) }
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

        if (vm.privateChat) {
            if (fresh) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).card(16).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(
                    stringResource(R.string.private_banner), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium, color = colors.primary
                )
            } else Text(
                stringResource(R.string.private_banner),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary
            )
        }

        val listed = com.personal.assistant.files.FileList.of(vm.files, com.personal.assistant.files.FileList.Tab.ALL).size
        if (listed > 0) TextButton(onClick = { filesOpen = true }, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(stringResource(R.string.files_button, listed))
        }
        if (filesOpen) FilesSheet(
            vm,
            onPreview = { filesOpen = false; previewed = it },
            onGo = { id ->
                filesOpen = false
                val total = vm.messages.size
                val index = vm.messages.indexOfFirst { it.id == id }
                if (index >= 0) {
                    pages = maxOf(pages, ChatPage.pagesFor(total, index))
                    val position = index - (total - ChatPage.shown(total, pages))
                    scope.launch { listState.scrollToItem(ChatPage.row(total, pages, position)) }
                }
            },
            onClose = { filesOpen = false }
        )

        // Messages or the empty greeting
        if (vm.messages.isEmpty() && fresh) {
            val morning = stringResource(R.string.command_morning)
            val tasks = stringResource(R.string.chip_tasks)
            val message = stringResource(R.string.chip_message)
            val messageStart = stringResource(R.string.chip_message_start)
            val learned = remember { vm.startButtons() }
            NewHome(
                name = settings.displayName,
                first = (learned + tasks).first { it != morning },
                message = message,
                onVoice = { holding = false; onMicClick() },
                onMorning = { vm.send(morning) },
                onFirst = { vm.send(it) },
                onMessage = { inputState.value = messageStart },
                onGuide = { guideOpen = true },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else if (vm.messages.isEmpty()) {
            val hour = remember { java.time.LocalTime.now().hour }
            val greeting = stringResource(if (hour in 4..11) R.string.hello_morning else R.string.hello_evening)
            val name = settings.displayName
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
                // The most used commands, filled up with the usual three.
                val learned = remember { vm.startButtons() }
                if (learned.isEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(morning) { vm.send(morning) }
                        Chip(tasks) { vm.send(tasks) }
                        Chip(message) { inputState.value = messageStart }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (learned + listOf(morning, tasks).filter { it !in learned }).take(3).forEach { command ->
                            Chip(command) { vm.send(command) }
                        }
                        Chip(message) { inputState.value = messageStart }
                    }
                }
                TextButton(onClick = { guideOpen = true }) { Text(stringResource(R.string.commands_title)) }
            }
        } else {
            val allVersions = remember(vm.messages.toList(), vm.chatsVersion) { vm.versions() }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(Appearance.look.spacing.dp)
            ) {
                val visible = vm.messages.takeLast(ChatPage.shown(vm.messages.size, pages))
                if (visible.size < vm.messages.size) {
                    item(key = "older") {
                        TextButton(
                            onClick = {
                                val total = vm.messages.size
                                val added = ChatPage.shown(total, pages + 1) - ChatPage.shown(total, pages)
                                pages++
                                // Stay on the message that was at the top.
                                scope.launch { listState.scrollToItem(ChatPage.row(total, pages, added)) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(stringResource(R.string.show_older)) }
                    }
                }
                items(visible, key = { it.id }) { message ->
                    val rateable = message.source == Source.MODEL && message.body is MessageBody.Plain && vm.canRate
                    val item: @Composable () -> Unit = {
                        val versions: @Composable () -> Unit = {
                            val action = when {
                                !vm.canEdit || !message.stored -> null
                                message.fromUser -> R.string.message_edit
                                message.source == Source.MODEL -> R.string.message_retry
                                else -> null
                            }
                            VersionActions(
                                allVersions[message.id], action,
                                onAction = {
                                    if (message.fromUser) edited = message.id to (message.body as? MessageBody.Plain)?.text.orEmpty()
                                    else vm.regenerate(message.id)
                                },
                                onSwitch = { vm.switchVersion(message.id, it) }
                            )
                        }
                        MessageItem(message, reading = readingId == message.id, hideAmounts = hideAmounts, versions = versions, onRead = { source ->
                        val text = Markdown.plain(source)
                        if (readingId == message.id) {
                            speechOutput.stop()
                        } else {
                            speechOutput.stop()
                            val lang = LanguageDetector.detect(text, uiLang)
                            when (speechOutput.speak(text, lang)) {
                                SpeakResult.SPOKEN -> readingId = message.id
                                SpeakResult.VOICE_MISSING -> vm.addNoticeOnce(NoticeKind.TTS_MISSING, lang)
                                SpeakResult.NOT_READY -> Unit
                            }
                        }
                        })
                    }
                    if (rateable) RatingRow(
                        asking = vm.ratingAsk == message.id, reasons = vm.reasonFor == message.id,
                        onRate = { up, reason -> vm.rate(message.id, up, reason) }, onStop = vm::stopAsking, content = item
                    ) else item()
                }
                if (vm.busy && partial.isNotEmpty()) {
                    item(key = "partial") { MarkdownText(shown(partial), colors.onBackground, Modifier.fillMaxWidth()) }
                } else if (vm.busy) {
                    item(key = "thinking") { ThinkingRow() }
                }
            }
        }

        undoOffer?.let {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.undo_hint), modifier = Modifier.weight(1f), color = colors.onSurfaceVariant)
                TextButton(onClick = { vm.takeBack() }) { Text(stringResource(R.string.undo)) }
            }
        }

        vm.sharedText?.let { shared ->
            val taskStart = stringResource(R.string.share_task_start)
            val askAbout = stringResource(R.string.share_ask_start, shared.take(500))
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(shared, maxLines = 3, overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
                Text(stringResource(R.string.share_cloud_note), style = MaterialTheme.typography.labelSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.share_summarize)) { vm.cloudShared(translate = false) }
                    Chip(stringResource(R.string.share_translate)) { vm.cloudShared(translate = true) }
                    Chip(stringResource(R.string.share_task)) {
                        inputState.value = taskStart + " " + shared.replace(Regex("\\s+"), " ").take(80)
                        vm.dismissShared()
                    }
                    Chip(stringResource(R.string.share_save)) { vm.saveShared(shared) }
                    Chip(stringResource(R.string.share_ask)) {
                        inputState.value = askAbout
                        vm.dismissShared()
                    }
                    Chip(stringResource(R.string.card_cancel)) { vm.dismissShared() }
                }
            }
        }

        vm.question?.takeIf { it.options.isNotEmpty() }?.let { q ->
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) { q.options.forEach { (label, command) -> Chip(label) { vm.send(command) } } }
        }

        vm.contactDraft?.let { draft ->
            LaunchedEffect(draft) { vm.contactHandedOver(openContact(context, draft)) }
        }

        // The user agreed on the card, so the found file is read and attached (idea 17).
        vm.fileToRead?.let { hit ->
            // Attaching waits for running work to end, so the file is not dropped.
            LaunchedEffect(hit, vm.busy) {
                if (!vm.busy) {
                    val read = withContext(Dispatchers.IO) { readDocument(context, android.net.Uri.parse(hit.uri), hit.name) }
                    vm.fileRead(read, vm.pendingLang != "en")
                }
            }
        }

        vm.pending?.let { card ->
            val cardContext = LocaleContext.forLanguage(context, vm.pendingLang)
            CompositionLocalProvider(
                LocalContext provides cardContext,
                LocalConfiguration provides cardContext.resources.configuration
            ) {
                val visible = if (hideAmounts && card is PendingAction.ConfirmLocal) card.copy(detail = shown(card.detail)) else card
                PendingCard(visible, vm::chooseContact, {
                    if (settings.haptics && !settings.quietNow()) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    vm.confirmPending()
                }, vm::cancelPending, vm::confirmContact, vm::confirmReceipt, vm::confirmCreateFile, { name, content ->
                    draft = vm.draft(name, content)
                    if (draft == null) android.widget.Toast.makeText(view.context, R.string.attach_failed, android.widget.Toast.LENGTH_SHORT).show()
                }, vm::confirmSkill, vm::sendCloud)
            }
        }

        // Waiting for the current work to end (idea 15).
        vm.queued?.let { waitingText ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.End) {
                Surface(
                    shape = RoundedCornerShape(Appearance.look.corner.dp),
                    color = colors.surfaceVariant,
                    border = BorderStroke(1.dp, colors.outline),
                    modifier = Modifier.widthIn(max = 300.dp)
                ) {
                    Text(
                        shown(waitingText), maxLines = 3, overflow = TextOverflow.Ellipsis,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
                Row {
                    TextButton(onClick = { vm.dropQueued() }) { Text(stringResource(R.string.card_cancel)) }
                    TextButton(
                        onClick = { speechOutput.stop(); vm.sendQueuedNow() },
                        enabled = vm.canSendNow
                    ) { Text(stringResource(R.string.queue_send_now)) }
                }
            }
        }

        // A file of a chat that was left is not shown.
        previewed?.takeIf { it in vm.files }?.let { document ->
            val original = remember(document) { vm.original(document) }
            PreviewScreen(
                document, original, vm.originalFile(document),
                onAsk = { vm.askAbout(document); previewed = null },
                onClose = { previewed = null }
            )
        }

        // Gone with its card. A PDF is drawn from a file, which a private chat does not get.
        draft?.takeIf { vm.pending is PendingAction.CreateFile }?.let { (document, bytes) ->
            val cache = view.context.cacheDir
            val file = remember(bytes) {
                if (document.kind != com.personal.assistant.files.Document.Kind.PDF || vm.privateChat) null
                else runCatching { java.io.File(cache, "draft.pdf").apply { writeBytes(bytes) } }.getOrNull()
            }
            androidx.compose.runtime.DisposableEffect(bytes) { onDispose { file?.delete() } }
            PreviewScreen(document, bytes, file, onAsk = {}, onClose = { draft = null }, draft = true)
        }

        Attachments(
            open = sheetOpen,
            onClose = { sheetOpen = false },
            onCommand = { vm.send(it) },
            onSaveText = vm::saveShared,
            attached = vm.files.map { "${it.name} · ${it.kind.name}" },
            canRead = !vm.busy,
            onRead = vm::attachFile,
            onDetach = vm::detachFile,
            onOpen = { previewed = vm.files.getOrNull(it) },
            onFill = { inputState.value = it },
            onGuide = { guideOpen = true }
        )

        // Input card
        val gap = if (fresh) 1.dp else 4.dp
        val micBrush = if (fresh && Appearance.look.accent.isEmpty() && !listening) MicBrush else null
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
                if (listening && holding && !processing) {
                    Text(
                        text = stringResource(R.string.listening_title),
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
                    modifier = Modifier.fillMaxWidth().padding(start = if (fresh) 0.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircleButton(
                        background = if (fresh) colors.secondaryContainer else colors.surfaceVariant,
                        description = stringResource(R.string.cd_attach),
                        onClick = { sheetOpen = true }
                    ) { PlusIcon(colors.onSurfaceVariant) }
                    Spacer(Modifier.padding(gap))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, colors.outline),
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                voiceLang = if (voiceLang == "ar") "en" else "ar"
                                settings.voiceLang = voiceLang
                            }
                    ) {
                        val speechLabel = stringResource(R.string.cd_speech_language)
                        Row(
                            modifier = Modifier
                                .semantics(mergeDescendants = true) { contentDescription = speechLabel }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MicIcon(colors.onSurfaceVariant, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(if (voiceLang == "ar") R.string.lang_ar else R.string.lang_en),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.padding(gap))
                    CircleButton(
                        background = if (online) colors.primary else colors.surfaceVariant,
                        description = stringResource(if (online) R.string.cd_online_on else R.string.cd_online_off),
                        onClick = { setOnline(!online) }
                    ) { GlobeIcon(if (online) colors.onPrimary else colors.onSurfaceVariant) }
                    Spacer(Modifier.padding(gap))
                    CircleButton(
                        background = if (vm.searchMode) colors.primary else colors.surfaceVariant,
                        description = stringResource(R.string.cd_search_mode),
                        onClick = {
                            if (!vm.searchMode) setOnline(true) // searching needs the connection
                            vm.searchMode = !vm.searchMode
                        }
                    ) { SearchIcon(if (vm.searchMode) colors.onPrimary else colors.onSurfaceVariant) }
                    Spacer(Modifier.padding(gap))
                    val askContext = androidx.compose.ui.platform.LocalContext.current
                    val askNote = stringResource(if (vm.askMode) R.string.ask_mode_off else R.string.ask_mode_on)
                    CircleButton(
                        background = if (vm.askMode) colors.primary else colors.surfaceVariant,
                        description = stringResource(R.string.cd_ask_mode),
                        onClick = {
                            if (!vm.askMode) setOnline(true) // Wikipedia needs the connection
                            vm.askMode = !vm.askMode
                            Toast.makeText(askContext, askNote, Toast.LENGTH_LONG).show()
                        }
                    ) { LineIcon(Glyph.BOOK, if (vm.askMode) colors.onPrimary else colors.onSurfaceVariant) }
                    Spacer(Modifier.weight(1f))
                    if (settings.holdToTalk) {
                        HoldButton(
                            background = if (listening) colors.tertiary else colors.primary,
                            description = stringResource(R.string.cd_mic),
                            brush = micBrush,
                            onStart = {
                                if (listening) speechInput.cancel()
                                holding = true
                                listening = false
                                onMicClick()
                            },
                            onEnd = { if (listening) speechInput.stop() }
                        ) { MicIcon(colors.onPrimary) }
                    } else {
                        CircleButton(
                            background = if (listening) colors.tertiary else colors.primary,
                            description = stringResource(R.string.cd_mic),
                            brush = micBrush,
                            onClick = { holding = false; onMicClick() }
                        ) { MicIcon(colors.onPrimary) }
                    }
                    Spacer(Modifier.padding(gap))
                    // While Anvo works: stop, and send as soon as something is typed; that one waits.
                    val typed = inputState.value.isNotBlank()
                    if (vm.canStop && !typed) {
                        CircleButton(
                            background = colors.primary,
                            description = stringResource(R.string.stop_answer),
                            onClick = { speechOutput.stop(); vm.stop()?.let { inputState.value = it } }
                        ) { StopIcon(colors.onPrimary) }
                    } else {
                        val canSend = typed
                        val wait = vm.busy || vm.queued != null
                        CircleButton(
                            background = if (canSend) colors.primary
                            else if (fresh) colors.secondaryContainer else colors.outlineVariant,
                            description = stringResource(if (wait) R.string.queue_add else R.string.send),
                            enabled = canSend,
                            onClick = {
                                speechInput.cancel()
                                listening = false
                                speechOutput.stop()
                                listenForCard = voiceInput && !wait
                                conversation = voiceInput && !wait
                                voiceInput = false
                                if (wait) vm.queue(inputState.value) else vm.send(inputState.value)
                                inputState.value = ""
                            }
                        ) { SendIcon(if (canSend) colors.onPrimary else colors.onSurfaceVariant) }
                    }
                }
            }
        }
    }
    }

    editing?.let { chat -> ChatEditDialog(vm, chat) { editing = null } }

    edited?.let { (id, old) ->
        var draft by remember(id) { mutableStateOf(old) }
        AlertDialog(
            onDismissRequest = { edited = null },
            title = { Text(stringResource(R.string.message_edit)) },
            text = { OutlinedTextField(value = draft, onValueChange = { draft = it }, maxLines = 8) },
            confirmButton = {
                TextButton(onClick = { edited = null; vm.editMessage(id, draft) }, enabled = draft.isNotBlank()) {
                    Text(stringResource(R.string.message_send_edit))
                }
            },
            dismissButton = { TextButton(onClick = { edited = null }) { Text(stringResource(R.string.card_cancel)) } }
        )
    }

    if (allOpen) {
        AllChatsScreen(
            vm = vm,
            shownTitle = ::shown,
            onOpen = { speechOutput.stop(); vm.openChat(it); allOpen = false },
            onClose = { allOpen = false }
        )
    }

    if (projectsOpen) {
        ProjectsScreen(
            vm = vm,
            onOpenChat = { speechOutput.stop(); vm.openChat(it); projectsOpen = false },
            onNewChat = { speechOutput.stop(); vm.newChat(it); projectsOpen = false },
            onClose = { projectsOpen = false }
        )
    }

    if (debugOpen) DebugLogScreen(onClose = { debugOpen = false })

    // Drawn last, over the chat; a private chat is never exported.
    if (exportOpen && !vm.privateChat) {
        ExportScreen(vm.messages, hideAmounts, onClose = { exportOpen = false })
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
private fun MessageActions(text: String, reading: Boolean, onRead: (String) -> Unit, extra: @Composable () -> Unit = {}) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        CopyButton(text)
        IconSlot(stringResource(if (reading) R.string.stop_reading else R.string.read_aloud), { onRead(text) }) {
            if (reading) StopIcon(color, Modifier.size(14.dp))
            else SpeakerIcon(true, color, Modifier.size(18.dp))
        }
        extra()
    }
}

/** Edit or answer again, and the arrows between versions (ideas 43, 98). */
@Composable
private fun VersionActions(version: Pair<Int, Int>?, action: Int?, onAction: () -> Unit, onSwitch: (Int) -> Unit) {
    if (action != null) TextButton(onClick = onAction) { Text(stringResource(action)) }
    if (version == null) return
    val (current, total) = version
    val previous = stringResource(R.string.version_previous)
    val next = stringResource(R.string.version_next)
    // Kept left to right so the count reads "current / total" in Arabic too.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onSwitch(-1) }, enabled = current > 1, modifier = Modifier.semantics { contentDescription = previous }) {
                Text("‹")
            }
            Text("$current / $total", style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = { onSwitch(1) }, enabled = current < total, modifier = Modifier.semantics { contentDescription = next }) {
                Text("›")
            }
        }
    }
}

@Composable
private fun MessageItem(
    message: ChatMessage, reading: Boolean, hideAmounts: Boolean, onRead: (String) -> Unit,
    versions: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val context = remember(baseContext, message.lang) { LocaleContext.forLanguage(baseContext, message.lang) }
    val colors = MaterialTheme.colorScheme
    val look = Appearance.look
    val bubble = if (!look.userBubble) Color.Transparent
    else Look.color(look.bubble)?.let { Color(it) } ?: colors.primaryContainer
    val resolved = message.body.resolve(context)
    val text = if (hideAmounts) Amounts.hide(resolved) else resolved
    when {
        message.body is MessageBody.Notice -> Text(
            text = text,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )

        message.fromUser -> Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            // The new design: a crimson gradient with a tail, unless the user picked colours of their own.
            val gradient = !look.classic && look.userBubble && look.bubble.isEmpty() && look.background.isEmpty() && look.accent.isEmpty()
            val round = if (look.classic || look.corner != 18) look.corner.dp else 22.dp
            val shape = if (look.classic) RoundedCornerShape(round)
            else RoundedCornerShape(topStart = round, topEnd = round, bottomEnd = minOf(round, 6.dp), bottomStart = round)
            Surface(
                shape = shape,
                color = if (gradient) Color.Transparent else bubble,
                contentColor = if (gradient) Color.White else if (bubble == Color.Transparent || look.bubble.isEmpty()) colors.onSurface
                else if (bubble.luminance() > 0.4f) Color.Black else Color.White,
                modifier = Modifier.widthIn(max = 300.dp).then(if (gradient) Modifier.background(BubbleBrush, shape) else Modifier)
            ) {
                NativeSelectableText(
                    text = text,
                    color = if (gradient) Color.White else if (bubble == Color.Transparent || look.bubble.isEmpty()) colors.onSurface
                    else if (bubble.luminance() > 0.4f) Color.Black else Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
            MessageActions(text, reading, onRead, versions)
        }

        else -> Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            (message.body as? MessageBody.Web)?.thinking?.takeIf { it.isNotEmpty() }?.let {
                ThinkingSection(
                    if (hideAmounts) Amounts.hide(it) else it, context.getString(R.string.thinking_steps)
                )
            }
            // A file is quoted as written: no Markdown and no links.
            if (message.body is MessageBody.FromFile) Text(text, color = colors.onBackground) else MarkdownText(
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
            MessageActions(text, reading, onRead, versions)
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

/** The model's thinking above its answer: folded until tapped (idea 152). */
@Composable
private fun ThinkingSection(thinking: String, title: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Text(
            text = title + if (open) "  ▴" else "  ▾",
            style = MaterialTheme.typography.labelLarge,
            color = color,
            modifier = Modifier.clickable { open = !open }.padding(vertical = 8.dp)
        )
        if (open) SelectionContainer {
            Text(thinking, style = MaterialTheme.typography.bodySmall, color = color)
        }
    }
}

/** Thumbs under a model's reply; a thumb down may be given a reason. */
@Composable
private fun RatingRow(
    asking: Boolean, reasons: Boolean, onRate: (Boolean, Reason) -> Unit, onStop: () -> Unit, content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        content()
        if (asking) Text(stringResource(R.string.rating_question), style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onRate(true, Reason.NONE) }) { LineIcon(Glyph.THUMB_UP, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp), description = stringResource(R.string.rate_up)) }
            TextButton(onClick = { onRate(false, Reason.NONE) }) { LineIcon(Glyph.THUMB_DOWN, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp), description = stringResource(R.string.rate_down)) }
            if (asking) TextButton(onClick = onStop) { Text(stringResource(R.string.rating_stop)) }
            if (reasons) {
                TextButton(onClick = { onRate(false, Reason.WRONG) }) { Text(stringResource(R.string.rating_wrong)) }
                TextButton(onClick = { onRate(false, Reason.LONG) }) { Text(stringResource(R.string.rating_long)) }
                TextButton(onClick = { onRate(false, Reason.MISSED) }) { Text(stringResource(R.string.rating_missed)) }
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

/** The contacts app opens with the details filled in; nothing is written by Anvo, so no permission is needed. */
private fun openContact(context: android.content.Context, c: com.personal.assistant.files.CardScan.Contact): Boolean {
    val intent = android.content.Intent(android.provider.ContactsContract.Intents.Insert.ACTION).setType(android.provider.ContactsContract.RawContacts.CONTENT_TYPE)
    fun put(key: String, value: String) {
        if (value.isNotBlank()) intent.putExtra(key, value.trim())
    }
    put(android.provider.ContactsContract.Intents.Insert.NAME, c.name)
    put(android.provider.ContactsContract.Intents.Insert.PHONE, c.phone)
    put(android.provider.ContactsContract.Intents.Insert.SECONDARY_PHONE, c.secondPhone)
    put(android.provider.ContactsContract.Intents.Insert.EMAIL, c.email)
    put(android.provider.ContactsContract.Intents.Insert.COMPANY, c.company)
    put(android.provider.ContactsContract.Intents.Insert.JOB_TITLE, c.title)
    put(android.provider.ContactsContract.Intents.Insert.POSTAL, c.address)
    put(android.provider.ContactsContract.Intents.Insert.NOTES, c.website)
    return try {
        context.startActivity(intent)
        true
    } catch (e: RuntimeException) {
        false
    }
}
