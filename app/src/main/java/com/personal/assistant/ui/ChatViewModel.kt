package com.personal.assistant.ui

import com.personal.assistant.net.OnlineRequest
import com.personal.assistant.net.Plan
import com.personal.assistant.net.Services
import com.personal.assistant.net.Online
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.assistant.actions.ActionExecutor
import com.personal.assistant.actions.ActionResult
import com.personal.assistant.actions.AppShortcut
import com.personal.assistant.actions.DeviceCommand
import com.personal.assistant.actions.DeviceFlow
import com.personal.assistant.actions.DeviceOutcome
import com.personal.assistant.actions.FlowOutcome
import com.personal.assistant.actions.InstalledAppsSource
import com.personal.assistant.actions.LaunchResult
import com.personal.assistant.actions.LookupOutcome
import com.personal.assistant.actions.PhoneNumbers
import com.personal.assistant.actions.WhatsAppFlow
import com.personal.assistant.actions.WhatsAppLauncher
import com.personal.assistant.actions.WhatsAppRequest
import com.personal.assistant.ai.AgentClient
import com.personal.assistant.ai.AgentResult
import com.personal.assistant.ai.ConfirmationGate
import com.personal.assistant.ai.DefaultRuleRouter
import com.personal.assistant.ai.LlmMessage
import com.personal.assistant.ai.LLMBackend
import com.personal.assistant.ai.NoModelBackend
import com.personal.assistant.ai.Role
import com.personal.assistant.ai.RuleRouter
import com.personal.assistant.ai.Source
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.contacts.ContactSource
import com.personal.assistant.data.ChatLog
import com.personal.assistant.data.Conversations
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.lang.LanguageDetector
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.features.Features
import com.personal.assistant.notify.NotificationSource
import com.personal.assistant.tasks.TaskScheduler
import com.personal.assistant.tasks.TaskStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the ViewModel needs from Android. Created once by MainActivity. */
class ChatDeps(
    val settings: SettingsStore,
    val contacts: ContactSource,
    val whatsapp: WhatsAppLauncher,
    val device: ActionExecutor,
    val apps: InstalledAppsSource,
    /** The model behind the rules: LocalModels.backend in the app. */
    val backend: LLMBackend = NoModelBackend(),
    /** policy.confirm_all_model_tool_calls of assets/models.json. */
    val confirmModelCalls: Boolean = true,
    /** Null, or switched off in Settings: nothing is kept. */
    val log: Conversations? = null,
    /** A message as the text the user saw, for the log. */
    val render: (ChatMessage) -> String = { (it.body as? MessageBody.Plain)?.text.orEmpty() },
    val memory: PersonalMemory? = null,
    val notifications: NotificationSource? = null,
    val notes: PersonalMemory? = null,
    val tasks: TaskStore? = null,
    val scheduler: TaskScheduler? = null,
    val features: Features? = null,
    val online: Online? = null,
    val services: Services? = null,
    /** A short title from the model, or null when it cannot give one. */
    val titler: (suspend (List<ChatLog.Entry>) -> String?)? = null,
    /** The model's reply while it is being written. */
    val partial: StateFlow<String>? = null
)

class ChatViewModel : ViewModel() {
    private var agent = AgentClient(DefaultRuleRouter, NoModelBackend())
    private var nextId = 0L
    private val shownNotices = mutableSetOf<String>()
    private var flow: WhatsAppFlow? = null
    private var deviceFlow: DeviceFlow? = null
    /** A direct call that waits for the CALL_PHONE answer. */
    private var waitingCall: DeviceCommand.Dial? = null
    private var deps: ChatDeps? = null

    /** Where the action of the current request came from; the answers that follow carry it as a badge. */
    private var requestSource: Source? = null

    /** Language of the last user command ("ar" or "en"); null when it has no letters, then the interface language is used. */
    private var replyLang: String? = null

    /** Language of the card shown above the input (same as the command that produced it). */
    var pendingLang by mutableStateOf<String?>(null)
        private set

    /** A request that waits for the READ_CONTACTS answer. */
    private sealed interface Waiting {
        data class Send(val request: WhatsAppRequest) : Waiting
        data class Lookup(val query: String) : Waiting
        data class Device(val call: ToolCall) : Waiting
    }
    private var waiting: Waiting? = null

    val messages = mutableStateListOf<ChatMessage>()
    var busy by mutableStateOf(false)
        private set

    /** The search icon of the input box: while on, every message is a web search. */
    var searchMode by mutableStateOf(false)

    /** The preview or contact-choice card waiting for the user. */
    var pending by mutableStateOf<PendingAction?>(null)
        private set

    /** True while the screen should show the READ_CONTACTS permission dialog. */
    var contactsPermissionRequest by mutableStateOf(false)
        private set

    /** True while the screen should show the CALL_PHONE permission dialog. */
    var callPermissionRequest by mutableStateOf(false)
        private set

    /** Id of the last assistant message already handled by speech output. */
    var lastSpokenId: Long = -1L

    fun attach(d: ChatDeps) {
        if (deps != null) return
        deps = d
        showSaved()
        val rules = RuleRouter { text -> DefaultRuleRouter.match(text) ?: AppShortcut.match(text) { d.apps.launchableApps() } }
        agent = AgentClient(rules, d.backend)
        flow = WhatsAppFlow(d.settings, d.contacts)
        deviceFlow = DeviceFlow(d.settings, d.contacts, d.apps, directCall = { d.settings.directCall })
    }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || busy) return
        pending = null
        waiting = null
        waitingCall = null
        replyLang = LanguageDetector.detect(t, "").ifEmpty { null }
        requestSource = null
        pendingLang = replyLang
        val history = messages.mapNotNull { m ->
            val plain = m.body as? MessageBody.Plain ?: return@mapNotNull null
            LlmMessage(if (m.fromUser) Role.USER else Role.ASSISTANT, plain.text)
        }.takeLast(6)
        post(ChatMessage(nextId++, true, MessageBody.Plain(t)))
        val online = deps?.online
        if (searchMode && online != null) {
            fetch { online.run(OnlineRequest.Search(t, replyLang == "ar")) }
            return
        }
        when (val step = local().plan(t)) {
            is LocalActions.Step.Answer -> {
                addAssistant(step.body)
                return
            }
            is LocalActions.Step.Confirm -> {
                pending = step.card
                return
            }
            null -> Unit
        }
        val request = online?.parse(t)
        if (online != null && request != null) {
            fetch { online.run(request) }
            return
        }
        when (val plan = deps?.services?.plan(t)) {
            is Plan.Fetch -> {
                fetch(plan.run)
                return
            }
            is Plan.Say -> {
                addAssistant(MessageBody.Web(plan.text))
                return
            }
            is Plan.Ask -> {
                when (val step = local().propose(plan.call, plan.detail)) {
                    is LocalActions.Step.Confirm -> pending = step.card
                    is LocalActions.Step.Answer -> addAssistant(step.body)
                }
                return
            }
            null -> Unit
        }
        busy = true
        viewModelScope.launch {
            try {
                when (val result = agent.handle(t, history)) {
                    is AgentResult.ToolProposal -> handleProposal(result.call, result.source, t)
                    is AgentResult.Reply ->
                        post(ChatMessage(nextId++, false, result.toBody(), replyLang, Source.MODEL))
                    else -> post(ChatMessage(nextId++, false, result.toBody(), replyLang))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addAssistant(MessageBody.UnexpectedError)
            } finally {
                busy = false
            }
        }
    }

    /** Network work off the main thread; the answer is shown only, never spoken or given to the model. */
    private fun fetch(run: () -> String) {
        busy = true
        viewModelScope.launch {
            try {
                addAssistant(MessageBody.Web(withContext(Dispatchers.IO) { run() }))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addAssistant(MessageBody.UnexpectedError)
            } finally {
                busy = false
            }
        }
    }

    private fun local() = LocalActions(
        deps?.memory, deps?.notifications, deps?.notes, deps?.tasks, deps?.scheduler, features = deps?.features
    )

    val partialReply: StateFlow<String> get() = deps?.partial ?: noPartial
    private val noPartial = MutableStateFlow("")

    private fun showSaved() {
        val d = deps ?: return
        if (!d.settings.saveHistory) return
        d.log?.load()?.forEach { messages.add(ChatMessage(nextId++, it.fromUser, MessageBody.Plain(it.text))) }
        lastSpokenId = nextId - 1 // old answers are not read aloud again
    }

    private fun resetScreen() {
        messages.clear()
        pending = null
        waiting = null
        waitingCall = null
        shownNotices.clear()
    }

    /** The saved conversations, newest first. */
    fun chats(query: String = ""): List<Conversations.Summary> =
        deps?.takeIf { it.settings.saveHistory }?.log?.list(query).orEmpty()

    fun renameChat(id: String, title: String) {
        val clean = title.replace(Regex("\\s+"), " ").trim().take(40)
        if (clean.isNotEmpty()) deps?.log?.setTitle(id, clean)
    }

    /** After a restore: show what is on disk now. */
    fun reloadChats() {
        deps?.log?.reload()
        resetScreen()
        showSaved()
    }

    // While an answer is on its way the conversation stays, so it cannot land in another one.

    /** A new conversation; the earlier one stays saved. */
    fun newChat() {
        if (busy) return
        resetScreen()
        deps?.log?.startNew()
    }

    fun openChat(id: String) {
        if (busy) return
        resetScreen()
        deps?.log?.open(id)
        showSaved()
    }

    fun deleteChat(id: String) {
        if (busy) return
        val log = deps?.log ?: return
        if (id == log.currentId) resetScreen()
        log.delete(id)
    }

    /** Text from the share sheet of another app. */
    fun offerShared(text: String) {
        when (val step = local().shared(text)) {
            is LocalActions.Step.Confirm -> pending = step.card
            is LocalActions.Step.Answer -> addAssistant(step.body)
        }
    }

    /** Set by the home screen widget; the chat screen starts the microphone once and clears it. */
    var listenRequest by mutableStateOf(false)

    /** "mom" becomes the remembered contact name; the preview card then shows that name. */
    private fun withRememberedName(call: ToolCall): ToolCall {
        val key = if (call.name == "lookup_contact") "query" else "recipient_query"
        val name = (call.args[key] as? String)?.let { deps?.memory?.resolve(it) } ?: return call
        return call.copy(args = call.args + (key to name))
    }

    private fun withRememberedName(req: WhatsAppRequest): WhatsAppRequest {
        val memory = deps?.memory ?: return req
        // A cut of the sentence that is a remembered word wins over longer cuts.
        val known = req.splits.mapNotNull { s -> memory.resolve(s.recipient)?.let { s.copy(recipient = it) } }
        if (known.isEmpty()) return req
        return req.copy(recipientQuery = known.first().recipient, splits = known)
    }

    private suspend fun handleProposal(call: ToolCall, source: Source, userText: String, confirmed: Boolean = false) {
        requestSource = source
        val f = flow
        val df = deviceFlow
        if (ConfirmationGate.needsModelPreview(call.name, source, deps?.confirmModelCalls != false, confirmed)) {
            pending = PendingAction.ConfirmModelCall(call, userText)
            return
        }
        val local = local()
        when {
            local.handles(call.name) ->
                if (confirmed) addAssistant(local.run(call))
                else when (val step = local.propose(call)) {
                    is LocalActions.Step.Confirm -> pending = step.card
                    is LocalActions.Step.Answer -> addAssistant(step.body)
                }
            f != null && call.name == "send_whatsapp_message" ->
                runSend(f, withRememberedName(f.requestFrom(call, source == Source.RULE, userText)))
            f != null && call.name == "lookup_contact" ->
                runLookup(f, withRememberedName(call).args["query"] as? String ?: "")
            df != null && df.handles(call.name) -> runDevice(df, withRememberedName(call))
            else -> addAssistant(
                MessageBody.ToolProposed("${call.name}(${call.args.entries.joinToString { "${it.key}=${it.value}" }})")
            )
        }
    }

    private suspend fun runSend(f: WhatsAppFlow, req: WhatsAppRequest) {
        when (val o = withContext(Dispatchers.IO) { f.start(req) }) {
            is FlowOutcome.Confirm -> pending = PendingAction.ConfirmWhatsApp(o.recipientName, o.international, o.body, o.business)
            is FlowOutcome.Choose -> pending = PendingAction.ChooseContact(o.options, o.body, o.business, o.onlyTransliterated)
            is FlowOutcome.NotFound -> addAssistant(MessageBody.ContactNotFound(o.query))
            FlowOutcome.SelfNumberMissing -> addAssistant(MessageBody.SelfNumberMissing)
            FlowOutcome.InvalidNumber -> addAssistant(MessageBody.InvalidNumber)
            FlowOutcome.NeedPermission -> {
                waiting = Waiting.Send(req)
                contactsPermissionRequest = true
            }
        }
    }

    private suspend fun runDevice(f: DeviceFlow, call: ToolCall) {
        when (val o = withContext(Dispatchers.IO) { f.plan(call) }) {
            null -> addAssistant(MessageBody.NotUnderstood)
            is DeviceOutcome.Confirm -> pending = PendingAction.ConfirmDevice(o.command)
            is DeviceOutcome.Run ->
                if (ConfirmationGate.mayRunUnconfirmed(o.command)) executeCommand(o.command)
                else pending = PendingAction.ConfirmDevice(o.command)
            is DeviceOutcome.ChooseCall -> pending = PendingAction.ChooseContact(
                o.options, "", false, o.onlyTransliterated, forCall = true
            )
            is DeviceOutcome.ContactNotFound -> addAssistant(MessageBody.ContactNotFound(o.query))
            is DeviceOutcome.AppNotFound -> addAssistant(MessageBody.AppNotFound(o.name))
            DeviceOutcome.NeedContactsPermission -> {
                waiting = Waiting.Device(call)
                contactsPermissionRequest = true
            }
            DeviceOutcome.InvalidNumber -> addAssistant(MessageBody.InvalidNumber)
            DeviceOutcome.InvalidTime -> addAssistant(MessageBody.InvalidTime)
        }
    }

    /** Starts the phone's own app. A direct call first needs the CALL_PHONE permission, asked only now. */
    private fun executeCommand(command: DeviceCommand) {
        val d = deps ?: return
        if (command is DeviceCommand.Dial && command.direct && !d.device.hasCallPermission()) {
            waitingCall = command
            callPermissionRequest = true
            return
        }
        addAssistant(d.device.execute(command).toBody(command))
    }

    fun callPermissionRequestShown() {
        callPermissionRequest = false
    }

    /** Granted: the call is placed. Denied: the dialer opens with the number instead (reported as a fallback). */
    fun onCallPermissionResult(granted: Boolean) {
        val c = waitingCall ?: return
        waitingCall = null
        val d = deps ?: return
        addAssistant(d.device.execute(c).toBody(c))
    }

    private fun ActionResult.toBody(command: DeviceCommand): MessageBody = when (this) {
        is ActionResult.Success -> {
            val direct = command is DeviceCommand.Dial && command.direct && !fallback
            MessageBody.DeviceDone(command.kind, fallback, direct, describe(command), numberOf(command))
        }
        is ActionResult.Failure -> MessageBody.DeviceFailed(command.kind, reason)
    }

    private fun describe(command: DeviceCommand): String = when (command) {
        is DeviceCommand.Dial -> command.name ?: PhoneNumbers.display(command.international)
        is DeviceCommand.SetAlarm -> command.label
        is DeviceCommand.SetTimer -> command.label
        is DeviceCommand.OpenApp -> command.label
        is DeviceCommand.OpenSettingsPanel -> command.panel
        is DeviceCommand.Navigate -> command.destination
        is DeviceCommand.CreateEvent -> command.title
    }

    private fun numberOf(command: DeviceCommand): Int = when (command) {
        is DeviceCommand.SetAlarm -> command.hour * 60 + command.minute
        is DeviceCommand.SetTimer -> command.seconds
        else -> 0
    }

    private suspend fun runLookup(f: WhatsAppFlow, query: String) {
        when (val o = withContext(Dispatchers.IO) { f.lookup(query) }) {
            is LookupOutcome.Found -> addAssistant(
                MessageBody.ContactsFound(o.entries.map { "${it.displayName}: ${it.number}" })
            )
            is LookupOutcome.NotFound -> addAssistant(MessageBody.ContactNotFound(o.query))
            LookupOutcome.NeedPermission -> {
                waiting = Waiting.Lookup(query)
                contactsPermissionRequest = true
            }
        }
    }

    /** Called by the screen right before it shows the system dialog, so a recreated screen does not ask twice. */
    fun contactsPermissionRequestShown() {
        contactsPermissionRequest = false
    }

    fun onContactsPermissionResult(granted: Boolean) {
        val w = waiting ?: return
        waiting = null
        val f = flow
        val df = deviceFlow
        if (!granted || f == null || df == null) {
            addAssistant(MessageBody.ContactsDenied)
            return
        }
        busy = true
        viewModelScope.launch {
            try {
                when (w) {
                    is Waiting.Send -> runSend(f, w.request)
                    is Waiting.Lookup -> runLookup(f, w.query)
                    is Waiting.Device -> runDevice(df, w.call)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addAssistant(MessageBody.UnexpectedError)
            } finally {
                busy = false
            }
        }
    }

    /** The user picked one of the contacts. The preview still follows, so nothing opens yet. */
    fun chooseContact(index: Int) {
        val p = pending as? PendingAction.ChooseContact ?: return
        val c = p.options.getOrNull(index) ?: return
        if (p.forCall) {
            val f = deviceFlow ?: return
            pending = PendingAction.ConfirmDevice(f.dialFor(c))
        } else {
            pending = PendingAction.ConfirmWhatsApp(c.name, c.international, p.body, p.business)
        }
    }

    /** The user confirmed the preview. WhatsApp opens with the same text; the user presses Send there. */
    fun confirmPending() {
        when (val p = pending) {
            is PendingAction.ConfirmWhatsApp -> {
                val d = deps ?: return
                pending = null
                val result = d.whatsapp.openWhatsAppChat(p.international, p.body, p.business)
                addAssistant(
                    when (result) {
                        LaunchResult.OPENED_APP -> MessageBody.WhatsAppOpened(inBrowser = false)
                        LaunchResult.OPENED_BROWSER -> MessageBody.WhatsAppOpened(inBrowser = true)
                        LaunchResult.FAILED -> MessageBody.WhatsAppFailed
                    }
                )
            }
            is PendingAction.ConfirmDevice -> {
                pending = null
                executeCommand(p.command)
            }
            is PendingAction.ConfirmModelCall -> {
                pending = null
                busy = true
                viewModelScope.launch {
                    try {
                        handleProposal(p.call, Source.MODEL, p.userText, confirmed = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        addAssistant(MessageBody.UnexpectedError)
                    } finally {
                        busy = false
                    }
                }
            }
            is PendingAction.ConfirmLocal -> {
                pending = null
                val services = deps?.services
                if (p.call.name == Services.ACTION && services != null) fetch { services.execute(p.call) }
                else addAssistant(local().run(p.call))
            }
            else -> Unit
        }
    }

    fun cancelPending() {
        if (pending == null) return
        pending = null
        addAssistant(MessageBody.ActionCancelled)
    }

    fun addNotice(kind: NoticeKind, lang: String = "") {
        messages.add(ChatMessage(nextId++, false, MessageBody.Notice(kind, lang)))
    }

    /** Shows a notice only once per kind and language during this session. */
    fun addNoticeOnce(kind: NoticeKind, lang: String = "") {
        if (shownNotices.add("$kind:$lang")) addNotice(kind, lang)
    }

    private fun addAssistant(body: MessageBody, source: Source? = null) {
        post(ChatMessage(nextId++, false, body, replyLang, source ?: requestSource))
    }

    private fun post(message: ChatMessage) {
        messages.add(message)
        val d = deps ?: return
        // Contact results and notifications hold other people's data, so they are never written down.
        if (d.settings.saveHistory && message.body !is MessageBody.ContactsFound && message.body !is MessageBody.Web &&
            message.body !is MessageBody.NotificationList
        ) {
            d.log?.append(message.fromUser, d.render(message))
            if (!message.fromUser) nameChat()
        }
    }

    private val naming = mutableSetOf<String>()

    /** Names the open conversation once, after its first answer. Skipped silently without a model. */
    private fun nameChat() {
        val log = deps?.log ?: return
        val titler = deps?.titler ?: return
        val id = log.currentId
        if (log.hasTitle(id) || !naming.add(id)) return
        viewModelScope.launch {
            try {
                titler(log.entries(id))?.let { if (!log.hasTitle(id)) log.setTitle(id, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // a title is a nicety; the first message is shown instead
            } finally {
                naming.remove(id)
            }
        }
    }

    private fun AgentResult.toBody(): MessageBody = when (this) {
        is AgentResult.Reply -> MessageBody.Plain(text)
        is AgentResult.ToolProposal ->
            MessageBody.ToolProposed("${call.name}(${call.args.entries.joinToString { "${it.key}=${it.value}" }})")
        AgentResult.NoModel -> MessageBody.NoModel
        is AgentResult.ModelUnavailable -> MessageBody.ModelUnavailable(issue)
        AgentResult.NotUnderstood -> MessageBody.NotUnderstood
        AgentResult.BackendError -> MessageBody.BackendError
    }
}
