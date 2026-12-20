package com.personal.assistant.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.assistant.actions.FlowOutcome
import com.personal.assistant.actions.LaunchResult
import com.personal.assistant.actions.LookupOutcome
import com.personal.assistant.actions.WhatsAppFlow
import com.personal.assistant.actions.WhatsAppLauncher
import com.personal.assistant.actions.WhatsAppRequest
import com.personal.assistant.ai.AgentClient
import com.personal.assistant.ai.AgentResult
import com.personal.assistant.ai.BasicRuleRouter
import com.personal.assistant.ai.LlmMessage
import com.personal.assistant.ai.NoModelBackend
import com.personal.assistant.ai.Role
import com.personal.assistant.ai.Source
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.contacts.ContactSource
import com.personal.assistant.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the ViewModel needs from Android. Created once by MainActivity. */
class ChatDeps(
    val settings: SettingsStore,
    val contacts: ContactSource,
    val whatsapp: WhatsAppLauncher
)

class ChatViewModel : ViewModel() {
    private val agent = AgentClient(BasicRuleRouter, NoModelBackend())
    private var nextId = 0L
    private val shownNotices = mutableSetOf<String>()
    private var flow: WhatsAppFlow? = null
    private var deps: ChatDeps? = null

    /** A request that waits for the READ_CONTACTS answer. */
    private sealed interface Waiting {
        data class Send(val request: WhatsAppRequest) : Waiting
        data class Lookup(val query: String) : Waiting
    }
    private var waiting: Waiting? = null

    val messages = mutableStateListOf<ChatMessage>()
    var busy by mutableStateOf(false)
        private set

    /** The preview or contact-choice card waiting for the user. */
    var pending by mutableStateOf<PendingAction?>(null)
        private set

    /** True while the screen should show the READ_CONTACTS permission dialog. */
    var contactsPermissionRequest by mutableStateOf(false)
        private set

    /** Id of the last assistant message already handled by speech output. */
    var lastSpokenId: Long = -1L

    fun attach(d: ChatDeps) {
        if (deps != null) return
        deps = d
        flow = WhatsAppFlow(d.settings, d.contacts)
    }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || busy) return
        pending = null
        waiting = null
        val history = messages.mapNotNull { m ->
            val plain = m.body as? MessageBody.Plain ?: return@mapNotNull null
            LlmMessage(if (m.fromUser) Role.USER else Role.ASSISTANT, plain.text)
        }.takeLast(6)
        messages.add(ChatMessage(nextId++, true, MessageBody.Plain(t)))
        busy = true
        viewModelScope.launch {
            try {
                when (val result = agent.handle(t, history)) {
                    is AgentResult.ToolProposal -> handleProposal(result.call, result.source, t)
                    else -> messages.add(ChatMessage(nextId++, false, result.toBody()))
                }
            } finally {
                busy = false
            }
        }
    }

    private suspend fun handleProposal(call: ToolCall, source: Source, userText: String) {
        val f = flow
        when {
            f != null && call.name == "send_whatsapp_message" ->
                runSend(f, f.requestFrom(call, source == Source.RULE, userText))
            f != null && call.name == "lookup_contact" ->
                runLookup(f, call.args["query"] as? String ?: "")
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
        if (!granted || f == null) {
            addAssistant(MessageBody.ContactsDenied)
            return
        }
        busy = true
        viewModelScope.launch {
            try {
                when (w) {
                    is Waiting.Send -> runSend(f, w.request)
                    is Waiting.Lookup -> runLookup(f, w.query)
                }
            } finally {
                busy = false
            }
        }
    }

    /** The user picked one of the contacts. The preview still follows, so nothing opens yet. */
    fun chooseContact(index: Int) {
        val p = pending as? PendingAction.ChooseContact ?: return
        val c = p.options.getOrNull(index) ?: return
        pending = PendingAction.ConfirmWhatsApp(c.name, c.international, p.body, p.business)
    }

    /** The user confirmed the preview. WhatsApp opens with the same text; the user presses Send there. */
    fun confirmPending() {
        val p = pending as? PendingAction.ConfirmWhatsApp ?: return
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

    private fun addAssistant(body: MessageBody) {
        messages.add(ChatMessage(nextId++, false, body))
    }

    private fun AgentResult.toBody(): MessageBody = when (this) {
        is AgentResult.Reply -> MessageBody.Plain(text)
        is AgentResult.ToolProposal ->
            MessageBody.ToolProposed("${call.name}(${call.args.entries.joinToString { "${it.key}=${it.value}" }})")
        AgentResult.NoModel -> MessageBody.NoModel
        AgentResult.NotUnderstood -> MessageBody.NotUnderstood
        AgentResult.BackendError -> MessageBody.BackendError
    }
}
