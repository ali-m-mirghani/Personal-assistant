package com.personal.assistant.ui

import kotlinx.coroutines.isActive
import com.personal.assistant.files.DeviceStorage
import com.personal.assistant.files.DeviceFiles
import com.personal.assistant.files.FileMaker
import com.personal.assistant.skills.Skills
import com.personal.assistant.projects.Projects
import com.personal.assistant.ai.SystemPrompts
import com.personal.assistant.ai.SmallTalk
import java.util.Locale
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.time.Instant
import com.personal.assistant.ai.LlmRequest
import com.personal.assistant.files.Document
import com.personal.assistant.files.CardScan
import com.personal.assistant.files.FileChat
import com.personal.assistant.files.FileDesk
import com.personal.assistant.features.CalendarEdit
import com.personal.assistant.ai.ToolValidation
import com.personal.assistant.ai.ToolRouter
import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.features.Macros
import com.personal.assistant.features.Usage
import com.personal.assistant.contacts.People
import com.personal.assistant.features.VoiceConfirm
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import com.personal.assistant.net.OnlineRequest
import com.personal.assistant.net.ActionLog
import com.personal.assistant.net.Plan
import com.personal.assistant.net.McpPick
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
import com.personal.assistant.actions.ContactChoice
import com.personal.assistant.actions.DeviceCommand
import com.personal.assistant.actions.DeviceFlow
import com.personal.assistant.actions.DeviceOutcome
import com.personal.assistant.actions.FlowOutcome
import com.personal.assistant.actions.InstalledAppsSource
import com.personal.assistant.actions.LaunchResult
import com.personal.assistant.actions.LookupOutcome
import com.personal.assistant.actions.PhoneNumbers
import com.personal.assistant.actions.WhatsAppFlow
import com.personal.assistant.ai.MessageSplit
import com.personal.assistant.actions.WhatsAppLauncher
import com.personal.assistant.actions.WhatsAppRequest
import com.personal.assistant.ai.AgentClient
import com.personal.assistant.ai.AgentResult
import com.personal.assistant.ai.ConfirmationGate
import com.personal.assistant.ai.DefaultRuleRouter
import com.personal.assistant.ai.LlmMessage
import com.personal.assistant.ai.CloudQuestion
import com.personal.assistant.ai.CommandHints
import com.personal.assistant.ai.QuestionTopic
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
import com.personal.assistant.learning.Clarifier
import com.personal.assistant.learning.CrashLog
import com.personal.assistant.learning.Learning
import com.personal.assistant.learning.LearningDesk
import com.personal.assistant.learning.LearningSwitches
import com.personal.assistant.learning.Question
import com.personal.assistant.learning.Reason
import com.personal.assistant.memory.About
import com.personal.assistant.memory.ChatMemory
import com.personal.assistant.memory.Guard
import com.personal.assistant.memory.MemoryContext
import com.personal.assistant.memory.MemoryDesk
import com.personal.assistant.memory.MemorySwitches
import com.personal.assistant.features.Completion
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
    val actions: ActionLog? = null,
    /** A short title from the model, or null when it cannot give one. */
    val titler: (suspend (List<ChatLog.Entry>) -> String?)? = null,
    /** The model's reply while it is being written. */
    val partial: StateFlow<String>? = null,
    val people: People? = null,
    /** filesDir, for general memory; null switches it off. */
    val memoryDir: java.io.File? = null,
    val calendarEditor: com.personal.assistant.features.CalendarEditor? = null,
    val switches: MemorySwitches? = null,
    val learningSwitches: LearningSwitches? = null,
    /** Hands a file (name, content) to the share sheet. */
    val share: ((String, String) -> Boolean)? = null,
    val usage: Usage? = null,
    /** Idea 17: files on the phone; null where there is none. */
    val storage: DeviceStorage? = null,
    /** Idea 18: draws a PDF; null where there is none. */
    val pdf: ((String) -> ByteArray?)? = null,
    /** Idea 19: null where there are none. */
    val skills: Skills? = null,
    /** Idea 22: null where there are none. */
    val projects: Projects? = null,
    /** A reply arrived or waits for a confirmation; the second value is its saved chat, if any. */
    val notifyDone: (Completion.Kind, String?) -> Unit = { _, _ -> }
)

/** The take-back offer shown for a few seconds after something was added. */
private const val CHAT_ONLY = ""
private const val SKILL_DRAFT = "Write the instructions of a skill for the task below, in its language: " +
    "short numbered steps, then a few style rules. Answer with the instructions only."

class UndoOffer(val id: Long, val run: () -> Unit)

class ChatViewModel : ViewModel() {
    private companion object {
        /** Messages passed whole to the model. */
        const val HISTORY = 6
        /** Model replies between two questions about usefulness. */
        const val ASK_EVERY = 12
    }

    /** The running work that the stop button may cancel; null for confirmed actions. */
    private var work by mutableStateOf<Job?>(null)
    val canStop: Boolean get() = busy && work != null

    var undo by mutableStateOf<UndoOffer?>(null)
        private set

    /** A private chat is not saved and writes nothing to memory. */
    var privateChat by mutableStateOf(false)
        private set

    /** Chats whose memory is off but that are not saved (private, or history off). */
    private val offChats = HashSet<String>()

    private fun chatKey() = if (privateChat) "private" else deps?.log?.currentId.orEmpty()

    private val chatMemory = object : ChatMemory {
        override var off: Boolean
            get() = chatKey() in offChats || (!privateChat && deps?.log?.meta(chatKey())?.noMemory == true)
            set(value) {
                val key = chatKey()
                if (value) offChats.add(key) else offChats.remove(key)
                val log = deps?.log ?: return
                if (!privateChat) log.setMeta(key, log.meta(key).copy(noMemory = value))
            }
    }

    private fun recall(): Boolean = deps?.switches?.memoryPaused != true && !chatMemory.off

    /** A question with buttons that waits for an answer (idea 108). */
    var question by mutableStateOf<Question?>(null)
        private set

    /** The reply the occasional "was this useful?" is about. */
    var ratingAsk by mutableStateOf<Long?>(null)
        private set

    /** The reply rated down that may still get a reason. */
    var reasonFor by mutableStateOf<Long?>(null)
        private set

    private var modelReplies = 0

    private fun learningStore(): Learning? = deps?.memoryDir?.let { Learning(it) }

    /** Rating needs a saved kind of chat and working memory. */
    val canRate: Boolean get() = !privateChat && deps?.memoryDir != null && recall()

    fun rate(id: Long, up: Boolean, reason: Reason = Reason.NONE) {
        if (!canRate) return
        val index = messages.indexOfFirst { it.id == id }
        val answer = (messages.getOrNull(index)?.body as? MessageBody.Plain)?.text ?: return
        val asked = messages.take(index).lastOrNull { it.fromUser }?.body as? MessageBody.Plain ?: return
        if (deps?.switches?.memorySensitive != true && Guard.sensitive("${asked.text} $answer")) {
            ratingAsk = null
            return
        }
        learningStore()?.rate(up, reason, asked.text, answer)
        ratingAsk = null
        reasonFor = if (!up && reason == Reason.NONE) id else null
    }

    fun stopAsking() {
        deps?.learningSwitches?.askRating = false
        ratingAsk = null
    }

    private fun modelReplied(id: Long) {
        modelReplies++
        if (modelReplies % ASK_EVERY == 0 && canRate && deps?.learningSwitches?.askRating == true) ratingAsk = id
    }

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
        data class Send(val request: WhatsAppRequest, val sendAt: Long? = null) : Waiting
        data class Lookup(val query: String) : Waiting
        data class Device(val call: ToolCall) : Waiting
    }
    private var waiting: Waiting? = null

    val messages = mutableStateListOf<ChatMessage>()
    var busy by mutableStateOf(false)
        private set

    /** Chats answered while the user was not looking at them. Kept for this run only. */
    private val unseen = mutableStateListOf<String>()

    fun chatState(id: String) = when {
        detached?.chat == id -> ChatState.WORKING
        busy && !privateChat && deps?.log?.currentId == id -> ChatState.WORKING
        id in unseen -> ChatState.DONE
        else -> ChatState.IDLE
    }

    /** The open conversation is on screen. */
    fun markSeen() {
        deps?.log?.currentId?.let { unseen.remove(it) }
    }

    /** The search icon of the input box: while on, every message is a web search. */
    var searchMode by mutableStateOf(false)

    /** Questions mode: a general question goes to Wikipedia, and the model is given no tools. */
    var askMode by mutableStateOf(false)

    /** The preview or contact-choice card waiting for the user. */
    private var card by mutableStateOf<PendingAction?>(null)
    var pending: PendingAction?
        get() = card
        private set(value) {
            card = value
            if (value != null) notifyDone(Completion.Kind.WAITING)
        }

    /** A message written while Anvo was working (idea 15); a newer one takes its place. */
    var queued by mutableStateOf<String?>(null)
        private set

    /** Grows when a saved chat changes, so the lists read again. */
    var chatsVersion by mutableStateOf(0)
        private set

    /** True while the screen should show the READ_CONTACTS permission dialog. */
    var contactsPermissionRequest by mutableStateOf(false)
        private set

    /** True while the screen should show the CALL_PHONE permission dialog. */
    var callPermissionRequest by mutableStateOf(false)
        private set

    /** Id of the last assistant message already handled by speech output. */
    var lastSpokenId: Long = -1L

    /** The project of the open chat (idea 22); a private chat has none. */
    var project by mutableStateOf<Projects.Project?>(null)
        private set

    private fun refreshProject() {
        project = if (privateChat) null else deps?.log?.currentProject?.let { deps?.projects?.get(it) }
    }

    fun moveChat(id: String, projectId: String) {
        if (busy) return
        deps?.log?.moveToProject(id, projectId)
        refreshProject()
        chatsVersion++
    }

    /** Saved from the projects screen. */
    fun saveProject(changed: Projects.Project): Boolean {
        val ok = deps?.projects?.update(changed) == true
        refreshProject()
        return ok
    }

    /** Only after the confirmation card of the projects screen. */
    fun deleteProject(id: String) {
        if (busy) return
        deps?.log?.leaveProject(id)
        deps?.projects?.delete(id)
        pending = null
        refreshProject()
        chatsVersion++
        record("delete project", ActionLog.Outcome.DONE)
    }

    private fun projectCommand(text: String): Boolean {
        if (!Projects.listing(text)) return false
        val all = deps?.projects?.all()?.filter { !it.archived } ?: return false
        val arabic = replyLang != "en"
        addAssistant(MessageBody.Local(
            if (all.isEmpty()) (if (arabic) "لا مشاريع بعد. أنشئها من القائمة الجانبية ← المشاريع."
            else "No projects yet. Make one from the side menu, then Projects.")
            else all.joinToString("\n") { "• ${it.name}" + if (it.description.isEmpty()) "" else " — ${it.description}" }
        ))
        return true
    }

    private fun matchSkill(request: String) = deps?.skills?.match(request, project?.skills)

    fun attach(d: ChatDeps) {
        if (deps != null) return
        deps = d
        showSaved()
        refreshProject()
        val rules = RuleRouter { text -> DefaultRuleRouter.match(text)
            // A greeting is not an app name: it must not wait for the list of installed apps.
            ?: if (SmallTalk.matches(text)) null else AppShortcut.match(text) { d.apps.launchableApps() } }
        agent = AgentClient(rules, d.backend)
        flow = WhatsAppFlow(d.settings, d.contacts, chosen = { if (recall()) d.people?.chosen(it) else null })
        deviceFlow = DeviceFlow(d.settings, d.contacts, d.apps, directCall = { d.settings.directCall }, chosen = { if (recall()) d.people?.chosen(it) else null })
    }

    fun send(text: String) {
        val typed = text.trim()
        if (typed.isEmpty() || busy) return
        // An answer to a question completes the command; a taught phrase stands for one.
        val asked = question
        question = null
        ratingAsk = null
        reasonFor = null
        val filled = asked?.takeIf { q -> q.options.none { it.second == typed } && Clarifier.ask(typed) == null &&
            DefaultRuleRouter.match(typed) == null }?.fill?.invoke(typed)
        val t = filled ?: learningStore()?.takeIf { recall() }?.meaning(typed) ?: typed
        pending = null
        waiting = null
        waitingCall = null
        undo = null
        replyLang = LanguageDetector.detect(typed, "").ifEmpty { null }
        requestSource = null
        pendingLang = replyLang
        val said = messages.mapNotNull { m ->
            val plain = m.body as? MessageBody.Plain ?: return@mapNotNull null
            LlmMessage(if (m.fromUser) Role.USER else Role.ASSISTANT, plain.text)
        }
        val history: List<LlmMessage> = said.takeLast(HISTORY)
        post(ChatMessage(nextId++, true, MessageBody.Plain(typed)))
        sharedText = null
        val online = deps?.online
        if (searchMode && online != null) {
            goOnline(online, OnlineRequest.Search(t, replyLang == "ar"))
            return
        }
        if (projectCommand(t)) return
        if (connectorRequest(t)) return
        if (skillCommand(t)) return
        if (deviceFileCommand(t)) return
        if (fileCommand(t)) return
        if (runMacroCommand(t)) return
        if (calendarCommand(t)) return
        if (placeCommand(t)) return
        when (val step = local().plan(t).also { if (it != null) learn(t) }) {
            is LocalActions.Step.Answer -> {
                addAssistant(step.body)
                return
            }
            is LocalActions.Step.Confirm -> {
                pending = step.card
                return
            }
            is LocalActions.Step.Schedule -> {
                val f = flow ?: return
                val name = deps?.memory?.takeIf { recall() }?.resolve(step.recipient) ?: step.recipient
                val request = WhatsAppRequest(name, step.body, null, false, listOf(MessageSplit(name, step.body)))
                launchBusy { runSend(f, request, step.at) }
                return
            }
            null -> Unit
        }
        val request = online?.parse(t)
        if (online != null && request != null) {
            learn(t)
            goOnline(online, request)
            return
        }
        when (val plan = deps?.services?.plan(t).also { if (it != null) learn(t) }) {
            is Plan.Fetch -> {
                fetch(request = plan.run)
                return
            }
            is Plan.Say -> {
                addAssistant(MessageBody.Web(plan.text))
                return
            }
            is Plan.Ask -> {
                propose(plan)
                return
            }
            null -> Unit
        }
        if (DefaultRuleRouter.match(t) == null) Clarifier.ask(t)?.let {
            question = it
            addAssistant(MessageBody.Local(if (replyLang == "ar") it.ar else it.en))
            return
        }
        if (files.isNotEmpty() && DefaultRuleRouter.match(t) == null) {
            askFiles(t)
            return
        }
        val known = knowledge(t)
        if (known.isNotEmpty() && DefaultRuleRouter.match(t) == null) {
            askPieces(t, known)
            return
        }
        val services = deps?.services
        // With the user's own computer set up, everything that is not a command goes to it.
        val usePc = services?.pcReady == true && DefaultRuleRouter.match(t) == null &&
            (askMode || CloudQuestion.matches(t) || !CommandHints.mayBeCommand(history + LlmMessage(Role.USER, t)))
        if (!usePc && services?.cloudReady == true && DefaultRuleRouter.match(t) == null && (askMode || CloudQuestion.matches(t))) {
            val (draft, refused) = services.draft(t, replyLang == "ar")
            if (draft != null) pending = PendingAction.ReviewCloud(draft)
            refused?.let { addAssistant(MessageBody.Web(it.text)) }
            return
        }
        val asking = askMode && DefaultRuleRouter.match(t) == null
        if (asking && !usePc && online != null) QuestionTopic.of(t)?.let {
            goOnline(online, OnlineRequest.Wiki(it, replyLang == "ar"))
            return
        }
        launchBusy(detachable = true) {
            if (usePc && services != null) {
                val mark = if (replyLang == "en") "\n\n— from your computer" else "\n\n— من حاسوبك"
                val earlier = history.map { it.copy(content = it.content.removeSuffix(mark)) }
                val answer = try {
                    withContext(Dispatchers.IO) {
                        services.askPc(t, earlier, replyLang == "ar", { if (isActive) pcText.value = it }, { !isActive })
                    }
                } finally {
                    // A stopped job must not wipe what a newer one is writing.
                    if (currentCoroutineContext().isActive) pcText.value = ""
                }
                val elsewhere = awayChat()
                if (answer != null) {
                    val body = MessageBody.Plain(answer + mark)
                    if (elsewhere != null) deliverAway(elsewhere, body, true)
                    else post(ChatMessage(nextId++, false, body, replyLang, Source.MODEL))
                    return@launchBusy
                }
                if (elsewhere == null) addAssistant(MessageBody.Local(
                    if (replyLang == "en") "Your computer did not answer, so the phone will."
                    else "لم يرد حاسوبك، فأجيب من الهاتف."
                ))
            }
            val result = agent.handle(t, history, background(t, said), useTools = !asking)
            val away = awayChat()
            if (away != null) {
                if (result is AgentResult.ToolProposal) deliverAway(
                    away,
                    MessageBody.Local(
                        if (replyLang == "en") "This needed an action. Ask again here to confirm it."
                        else "تطلب هذا الأمر إجراءً. أعد طلبه هنا لتؤكده."
                    )
                ) else deliverAway(away, result.toBody(), result is AgentResult.Reply)
                return@launchBusy
            }
            when (result) {
                is AgentResult.ToolProposal -> {
                    if (result.source == Source.RULE) learn(t)
                    handleProposal(result.call, result.source, t)
                }
                is AgentResult.Reply -> {
                    count("chat")
                    val id = nextId++
                    post(ChatMessage(id, false, result.toBody(), replyLang, Source.MODEL))
                    modelReplied(id)
                }
                else -> {
                    if ((result == AgentResult.NotUnderstood || result == AgentResult.NoModel) && !privateChat &&
                        deps?.learningSwitches?.logMisunderstood == true
                    ) learningStore()?.missedCommand(t)
                    post(ChatMessage(nextId++, false, result.toBody(), replyLang))
                }
            }
        }
    }

    var placeRequest by mutableStateOf<com.personal.assistant.features.Places.Command?>(null)

    fun placeReply(text: String) = addAssistant(MessageBody.Local(text))

    /** Idea 54. The screen carries it out, since it needs the location permission. */
    private fun placeCommand(text: String): Boolean {
        val command = com.personal.assistant.features.Places.parse(text) ?: return false
        if (privateChat) placeReply(if (replyLang == "en") "A private chat saves nothing." else "المحادثة الخاصة لا تحفظ شيئاً.")
        else placeRequest = command
        return true
    }

    var calendarPermissionRequest by mutableStateOf(false)

    fun calendarPermissionRequestShown() {
        calendarPermissionRequest = false
    }

    /** Idea 95. True when [text] asked to delete or move an event. */
    private fun calendarCommand(text: String): Boolean {
        val editor = deps?.calendarEditor ?: return false
        when (val c = CalendarEdit(editor).plan(text) ?: return false) {
            is CalendarEdit.Command.Say -> addAssistant(MessageBody.Local(c.text))
            is CalendarEdit.Command.Ask -> {
                if (!editor.hasWrite()) calendarPermissionRequest = true
                val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US).withZone(ZoneId.systemDefault())
                fun show(millis: Long) = format.format(Instant.ofEpochMilli(millis))
                val detail = c.item.title + "\n" + show(c.item.begin) + (c.begin?.let { " → " + show(it) } ?: "")
                val end = c.begin?.let { it + (c.item.end - c.item.begin) }
                val args = mapOf("id" to c.item.id.toString(), "begin" to (c.begin?.toString() ?: ""), "end" to (end?.toString() ?: ""))
                when (val step = local().propose(ToolCall(LocalToolSchemas.EDIT_EVENT, args), detail)) {
                    is LocalActions.Step.Confirm -> pending = step.card
                    is LocalActions.Step.Answer -> addAssistant(step.body)
                    is LocalActions.Step.Schedule -> Unit
                }
            }
        }
        return true
    }

    private fun editEvent(call: ToolCall) {
        val editor = deps?.calendarEditor ?: return
        val id = (call.args["id"] as? String)?.toLongOrNull() ?: return
        val begin = (call.args["begin"] as? String)?.toLongOrNull()
        val end = (call.args["end"] as? String)?.toLongOrNull()
        val done = editor.hasWrite() && if (begin != null && end != null) editor.move(id, begin, end) else editor.delete(id)
        record(call.name, if (done) ActionLog.Outcome.DONE else ActionLog.Outcome.FAILED)
        val ar = replyLang != "en"
        addAssistant(MessageBody.Local(
            if (done) (if (ar) "تم تعديل التقويم." else "Calendar updated.")
            else (if (ar) "تعذّر التعديل. تأكد من إذن الكتابة في التقويم." else "Could not change it. Check the calendar write permission.")
        ))
    }

    private fun macros(): Macros? = deps?.memoryDir?.let { Macros(it) }

    /** Idea 6. True when [text] was a command about macros, or the name of one. */
    private fun runMacroCommand(text: String): Boolean {
        when (val c = macros()?.plan(text, privateChat) ?: return false) {
            is Macros.Command.Say -> addAssistant(MessageBody.Local(c.text))
            is Macros.Command.Run -> {
                val steps = c.macro.steps.joinToString("؛")
                val detail = c.macro.name + "\n" + c.macro.steps.joinToString("\n") { "• $it" }
                val call = ToolCall(LocalToolSchemas.RUN_MACRO, mapOf("name" to c.macro.name, "steps" to steps))
                when (val step = local().propose(call, detail)) {
                    is LocalActions.Step.Confirm -> pending = step.card
                    is LocalActions.Step.Answer -> addAssistant(step.body)
                    is LocalActions.Step.Schedule -> Unit
                }
            }
        }
        return true
    }

    /** After the card: each step goes the way it would if typed, and stops at the first card that needs the user. */
    private fun runMacro(steps: String) {
        val macros = macros() ?: return
        val ordered = macros.ordered(steps.split('؛'))
        launchBusy(stoppable = false) {
            for ((i, step) in ordered.withIndex()) {
                if (macros.kind(step) == Macros.Kind.LOCAL) {
                    when (val s = local().plan(step)) {
                        is LocalActions.Step.Confirm -> addAssistant(local().run(s.card.call))
                        is LocalActions.Step.Answer -> addAssistant(s.body)
                        else -> Unit
                    }
                } else {
                    val valid = DefaultRuleRouter.match(step)?.let { ToolRouter().validate(it) } as? ToolValidation.Valid
                    if (valid != null) handleProposal(valid.call, Source.RULE, step)
                }
                if (pending != null || waiting != null || waitingCall != null) {
                    val left = ordered.drop(i + 1)
                    if (left.isNotEmpty()) addAssistant(MessageBody.Local(
                        (if (replyLang == "en") "Not run: " else "لم يُنفَّذ: ") + left.joinToString("؛ ")
                    ))
                    break
                }
            }
        }
    }

    private fun propose(plan: Plan.Ask) {
        when (val step = local().propose(plan.call, plan.detail)) {
            is LocalActions.Step.Confirm -> pending = step.card
            is LocalActions.Step.Answer -> addAssistant(step.body)
            is LocalActions.Step.Schedule -> Unit
        }
    }

    /** A search, article or city leaves the phone only after the privacy filter (idea 99). */
    private fun goOnline(online: Online, request: OnlineRequest) {
        val words = when (request) {
            is OnlineRequest.Search -> request.query
            is OnlineRequest.Wiki -> request.query
            is OnlineRequest.Papers -> request.query
            is OnlineRequest.Memes -> request.query
            is OnlineRequest.Weather -> request.city
            is OnlineRequest.Money, is OnlineRequest.News, is OnlineRequest.Locked -> ""
        }
        val services = deps?.services
        val screened = if (words.isEmpty()) null else services?.screen(words, request.arabic) { online.run(request) }
        when (screened) {
            is Plan.Ask -> propose(screened)
            is Plan.Say -> addAssistant(MessageBody.Web(screened.text))
            else -> fetch { online.run(request) }
        }
    }

    /** Idea 23. A private chat leaves no trace. */
    private fun record(action: String, outcome: ActionLog.Outcome, online: Boolean = false) {
        if (!privateChat) deps?.actions?.add(action, outcome, online)
    }

    /** The log line of a card: what and to whom, never the message itself. */
    private fun label(p: PendingAction): String? = when (p) {
        is PendingAction.ConfirmWhatsApp -> "WhatsApp → ${p.recipientName ?: p.international}"
        is PendingAction.ConfirmDevice -> p.command.javaClass.simpleName
        is PendingAction.CreateFile -> "create file"
        is PendingAction.ReviewSkill -> "save skill"
        is PendingAction.DeleteSkill -> "delete skill"
        is PendingAction.ConfirmLocal ->
            if (p.call.name != Services.ACTION) p.call.name else {
                val service = p.call.args["service"] as? String ?: ""
                // The first line of these cards says to whom or what, not the message.
                if (service in setOf("mail", "telegram", "github", "home", "mcp", "watch")) {
                    "$service ${p.detail.lineSequence().first()}"
                } else if (service == "send") "online request" else service
            }
        else -> null
    }

    /** Facts about the user and a digest of the turns too old to be passed whole. For the on-device model only. */
    private fun background(query: String, said: List<LlmMessage>): String {
        val facts = knownFacts()
            .filter { deps?.switches?.memorySensitive == true || !Guard.sensitive(it) }
        val older = said.dropLast(HISTORY).filter { it.role == Role.USER }.map { it.content }.filterNot { Guard.secret(it) }
        val learned = learningStore()?.takeIf { recall() }
            ?.context(query, deps?.switches?.memorySensitive == true).orEmpty()
        return MemoryContext.build(facts, older, query) + learned + Projects.guidance(project)
    }

    /** General facts, a project's own, or both where the user linked them. */
    private fun knownFacts(): List<String> {
        val dir = deps?.memoryDir?.takeIf { recall() } ?: return emptyList()
        val projects = deps?.projects
        val open = project
        val general = if (open == null || open.linked) About(dir).all() else emptyList()
        val own = if (open != null) projects?.memory(open.id)?.all().orEmpty()
        else projects?.all().orEmpty().filter { it.linked }.flatMap { projects?.memory(it.id)?.all().orEmpty() }
        return (general + own).distinct()
    }

    private fun knowledge(question: String, budget: Int = FileChat.BUDGET): List<FileChat.Piece> =
        project?.let { deps?.projects?.relevant(it.id, question, budget) }.orEmpty()

    /** Keeps [text] to be sent when the current work (and its card) is done. */
    fun queue(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        queued = t
        next()
    }

    fun dropQueued() {
        queued = null
    }

    /** False while a confirmed action runs: that cannot be interrupted. */
    val canSendNow: Boolean get() = !busy || work != null

    /** Stops what is being written and sends the waiting message at once. */
    fun sendQueuedNow() {
        val t = queued ?: return
        if (!canSendNow) return
        queued = null
        if (busy) halt(announce = false)
        send(t)
    }

    /** Sends the waiting message once nothing is running and no card or permission is waiting. */
    private fun next() {
        if (busy || card != null || waiting != null || waitingCall != null || fileToRead != null) return
        val t = queued ?: return
        queued = null
        send(t)
    }

    private fun notifyDone(kind: Completion.Kind) {
        val d = deps ?: return
        val chat = d.log?.takeIf { d.settings.saveHistory && !privateChat }?.currentId
        d.notifyDone(kind, chat)
    }

    /** Runs [block] as the one busy job. Only a [stoppable] one gets the stop button. */
    private fun launchBusy(stoppable: Boolean = true, detachable: Boolean = false, block: suspend () -> Unit) {
        busy = true
        quoting = false
        lateinit var job: Job
        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                // One model: work started while another chat is still being answered waits its turn.
                if (stoppable) detached?.job?.join()
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val away = awayChat()
                if (away == null) addAssistant(MessageBody.UnexpectedError) else deliverAway(away, MessageBody.UnexpectedError)
            } finally {
                if (detached?.job === job) {
                    detached = null
                    chatsVersion++
                }
                // A stopped job ends later and must not touch the next one.
                if (current === job) {
                    current = null
                    work = null
                    busy = false
                    next()
                }
            }
        }
        current = job
        work = if (stoppable) job else null
        val log = history()
        movable = if (detachable && log != null) Away(job, log.currentId) else null
        job.start()
    }

    /** A reply being written for a chat: which job, and for which conversation. */
    private class Away(val job: Job, val chat: String)

    /** The running job, when it may keep going after its chat is left. */
    private var movable: Away? = null

    /** The job that went on in the background; at most one. */
    private var detached by mutableStateOf<Away?>(null)

    /** The live text of the model belongs to another chat, so it is not shown here. */
    val replyingElsewhere: Boolean get() = detached != null

    private suspend fun awayChat(): String? {
        val job = currentCoroutineContext()[Job]
        return detached?.takeIf { it.job === job }?.chat
    }

    /** Writes an answer into its own chat while the user is in another. An action is never run from there. */
    private fun deliverAway(chat: String, body: MessageBody, model: Boolean = false) {
        val d = deps ?: return
        val message = ChatMessage(nextId++, false, body, replyLang, Source.MODEL)
        if (d.log?.appendTo(chat, d.render(message), model) != true) return
        if (chat !in unseen) unseen.add(chat)
        chatsVersion++
        d.notifyDone(if (body == MessageBody.UnexpectedError) Completion.Kind.FAILED else Completion.Kind.DONE, chat)
    }

    /** Back in the chat that is still being answered: its live text and stop button return. */
    private fun reattach(id: String) {
        val away = detached?.takeIf { it.chat == id } ?: return
        if (busy) return
        detached = null
        movable = away
        current = away.job
        work = away.job
        busy = true
    }

    private var current: Job? = null

    /**
     * Stops the answer being written and keeps what is already there. A waiting message is not sent after a
     * stop: it is returned, so it goes back to the input box.
     */
    fun stop(): String? {
        if (work == null) return null
        val waitingText = queued
        queued = null
        halt(announce = true)
        return waitingText
    }

    private fun halt(announce: Boolean) {
        val job = work ?: return
        // While another chat is being answered, the live text is that chat's.
        val written = if (detached != null) "" else pcText.value.ifEmpty { partialReply.value }
        pcText.value = ""
        current = null
        work = null
        busy = false
        job.cancel()
        if (written.isNotBlank()) {
            lastSpokenId = nextId // a stopped answer is not read aloud
            post(ChatMessage(nextId++, false, if (quoting) MessageBody.FromFile(written) else MessageBody.Plain(written), replyLang, Source.MODEL))
        } else if (announce) addNotice(NoticeKind.STOPPED)
    }

    /** Network work off the main thread; the answer is shown only, never spoken or given to the model. */
    private fun fetch(stoppable: Boolean = true, request: () -> String) {
        launchBusy(stoppable) {
            val services = deps?.services
            val (text, thinking) = withContext(Dispatchers.IO) { services?.withThinking(request) ?: (request() to "") }
            addAssistant(MessageBody.Web(text, thinking))
        }
    }

    private fun local() = LocalActions(
        deps?.memory, deps?.notifications, deps?.notes, deps?.tasks, deps?.scheduler, features = deps?.features,
        privateChat = privateChat, people = deps?.people?.takeIf { recall() }, onUndo = { undo = UndoOffer(nextId, it) },
        desk = desk(), recall = recall(), learning = learningDesk()
    )

    private fun desk(): MemoryDesk? {
        val d = deps ?: return null
        return MemoryDesk(
            d.memoryDir ?: return null, d.switches ?: return null, chatMemory,
            d.log?.takeIf { d.settings.saveHistory }, privateChat,
            about = project?.let { d.projects?.memory(it.id) } ?: About(d.memoryDir!!),
            searchable = { other ->
                val open = project?.id.orEmpty()
                other == open || (project?.linked != false && (other.isEmpty() || d.projects?.get(other)?.linked != false))
            },
            onUndo = { undo = UndoOffer(nextId, it) }
        )
    }

    private fun learningDesk(): LearningDesk? {
        val d = deps ?: return null
        val dir = d.memoryDir ?: return null
        // The message being handled is already posted, so the one before it is the second from the end.
        val previous = messages.filter { it.fromUser }.dropLast(1).lastOrNull()?.body as? MessageBody.Plain
        return LearningDesk(
            Learning(dir), previous?.text, { text, ar -> desk()?.refusal(text, ar) }, CrashLog(dir), d.share
        )
    }

    fun takeBack() {
        val offer = undo ?: return
        undo = null
        offer.run()
        addAssistant(MessageBody.Undone)
    }

    fun dismissUndo(offer: UndoOffer) {
        if (undo === offer) undo = null
    }

    fun togglePrivate() {
        if (busy) return
        offChats.remove("private")
        privateChat = !privateChat
        resetScreen()
        if (!privateChat) showSaved()
        refreshProject()
    }

    val partialReply: StateFlow<String> get() = deps?.partial ?: noPartial

    /** The same, for the answer the user's computer is writing. */
    val pcReply: StateFlow<String> get() = pcText
    private val pcText = MutableStateFlow("")
    private val noPartial = MutableStateFlow("")

    private fun showSaved() {
        val d = deps ?: return
        if (!d.settings.saveHistory) return
        files = d.log?.attached().orEmpty()
        d.log?.load()?.forEach {
            val source = if (it.model) Source.MODEL else null
            messages.add(ChatMessage(nextId++, it.fromUser, MessageBody.Plain(it.text), source = source, stored = true))
        }
        lastSpokenId = nextId - 1 // old answers are not read aloud again
    }

    private fun resetScreen() {
        question = null
        ratingAsk = null
        reasonFor = null
        messages.clear()
        pending = null
        waiting = null
        waitingCall = null
        shownNotices.clear()
        undo = null
        queued = null
        files = emptyList()
        unsaved.clear()
        found = emptyList()
        fileToRead = null
    }

    /** Versions need a saved chat: not in a private one, nor with history off. */
    private fun history(): Conversations? = if (privateChat) null else saved

    /** Position of a shown message in the saved chat, counted from its end. */
    private fun storedIndex(log: Conversations, id: Long): Int? {
        val at = messages.indexOfFirst { it.id == id }
        if (at < 0 || !messages[at].stored) return null
        return (log.load().size - messages.drop(at).count { it.stored }).takeIf { it >= 0 }
    }

    /** For each message that has other versions: (current, total). */
    fun versions(): Map<Long, Pair<Int, Int>> {
        val log = history() ?: return emptyMap()
        val all = log.versions()
        val stored = messages.filter { it.stored }
        val first = all.size - stored.size
        return stored.mapIndexedNotNull { i, m ->
            all.getOrNull(first + i)?.takeIf { it.second > 1 }?.let { m.id to it }
        }.toMap()
    }

    val canEdit: Boolean get() = !busy && history() != null

    private fun reshow() {
        val keep = queued
        val attached = files
        resetScreen()
        queued = keep
        files = attached
        showSaved()
        chatsVersion++
    }

    fun switchVersion(id: Long, step: Int) {
        val log = history() ?: return
        if (busy) return
        val index = storedIndex(log, id) ?: return
        if (log.switchVersion(index, step)) reshow()
    }

    /** A changed message is sent as a new request; the old one stays as an earlier version. */
    fun editMessage(id: Long, text: String) {
        val log = history() ?: return
        if (busy || text.isBlank()) return
        val index = storedIndex(log, id) ?: return
        if (!log.cut(index)) return
        reshow()
        send(text)
    }

    /**
     * Asks the model again for the reply [id]. Only the model is asked, and whatever it proposes to do waits
     * for a card, so nothing already done is done again by itself.
     */
    fun regenerate(id: Long) {
        val log = history() ?: return
        if (busy) return
        val at = messages.indexOfFirst { it.id == id }
        val asked = messages.take(at.coerceAtLeast(0)).lastOrNull { it.fromUser } ?: return
        val question = (asked.body as? MessageBody.Plain)?.text ?: return
        val index = storedIndex(log, id) ?: return
        if (!log.cut(index)) return
        reshow()
        replyLang = LanguageDetector.detect(question, "").ifEmpty { null }
        pendingLang = replyLang
        // The question itself is last on screen; the model gets it apart from the turns before it.
        val said = messages.take(messages.indexOfLast { it.fromUser }.coerceAtLeast(0)).mapNotNull { m ->
            val plain = m.body as? MessageBody.Plain ?: return@mapNotNull null
            LlmMessage(if (m.fromUser) Role.USER else Role.ASSISTANT, plain.text)
        }
        launchBusy {
            when (val result = agent.handle(question, said.takeLast(HISTORY), background(question, said))) {
                is AgentResult.ToolProposal -> pending = PendingAction.ConfirmModelCall(result.call, question)
                is AgentResult.Reply ->
                    post(ChatMessage(nextId++, false, MessageBody.Plain(result.text), replyLang, Source.MODEL))
                else -> post(ChatMessage(nextId++, false, result.toBody(), replyLang))
            }
        }
    }

    /** The saved conversations, or null when nothing is saved. */
    val saved: Conversations? get() = deps?.takeIf { it.settings.saveHistory }?.log

    /** Pinned first, then newest first. Reads files, so off the main thread. */
    suspend fun chats(query: String = "", archived: Boolean? = false): List<Conversations.Summary> {
        val log = saved ?: return emptyList()
        return withContext(Dispatchers.IO) { log.list(query, archived) }
    }

    fun renameChat(id: String, title: String) {
        val clean = title.replace(Regex("\\s+"), " ").trim().take(40)
        if (clean.isNotEmpty()) deps?.log?.setTitle(id, clean)
        chatsVersion++
    }

    /** Pin, archive, color or icon of the chats in [ids]. */
    fun updateChats(ids: Collection<String>, change: (Conversations.Meta) -> Conversations.Meta) {
        val log = deps?.log ?: return
        ids.forEach { log.setMeta(it, change(log.meta(it))) }
        chatsVersion++
    }

    fun setChatLimit(limit: Int) {
        deps?.log?.limit = limit
        chatsVersion++
    }

    /** After a restore: show what is on disk now. */
    fun reloadChats() {
        detached?.job?.cancel()
        deps?.log?.reload()
        resetScreen()
        showSaved()
        refreshProject()
        chatsVersion++
    }

    // While an answer is on its way the conversation stays, so it cannot land in another one.

    /** A new conversation; the earlier one stays saved. */
    /** Another chat is wanted while an answer is being written: it is stopped, and what is there is kept. */
    private fun leaveWork(): Boolean {
        if (!busy) return true
        if (work == null) return false // a file being written or a request already sent is not cut off
        queued = null
        val moving = movable
        if (moving != null && moving.job === current && detached == null) {
            detached = moving
            current = null
            work = null
            busy = false
            return true
        }
        halt(announce = false)
        return true
    }

    fun newChat(projectId: String = "") {
        if (!leaveWork()) return
        privateChat = false
        resetScreen()
        deps?.log?.startNew(projectId)
        refreshProject()
    }

    fun openChat(id: String) {
        if (deps?.log?.exists(id) != true) return
        // Already open: reading it again would drop a card that is waiting.
        if (!privateChat && messages.isNotEmpty() && deps?.log?.currentId == id && deps?.settings?.saveHistory == true) return
        if (!leaveWork()) return
        privateChat = false
        resetScreen()
        deps?.log?.open(id)
        showSaved()
        refreshProject()
        reattach(id)
    }

    fun deleteChat(id: String) {
        if (busy) return
        val log = deps?.log ?: return
        if (id == log.currentId && !privateChat) resetScreen()
        detached?.takeIf { it.chat == id }?.let { it.job.cancel() }
        log.delete(id)
        refreshProject()
        chatsVersion++
    }

    fun deleteChats(ids: Collection<String>) {
        ids.forEach(::deleteChat)
    }

    /** The attached files (idea 16); the last one is the current one. Saved and deleted with their conversation. */
    var files by mutableStateOf<List<Document>>(emptyList())
        private set

    /** A change by the user, kept with a saved conversation; a private one keeps nothing. */
    private fun keep(now: List<Document>) {
        files = now
        history()?.setFiles(now)
    }

    private val file: Document? get() = files.lastOrNull()

    /** Originals of a chat that saves nothing: in memory only. */
    private val unsaved = HashMap<String, ByteArray>()

    fun originalFile(document: Document): java.io.File? = history()?.original(document.id)

    fun original(document: Document): ByteArray? =
        unsaved[document.id] ?: originalFile(document)?.let { runCatching { it.readBytes() }.getOrNull() }

    /** The message that came with a file; null when the chat saves nothing. */
    fun messageOf(document: Document): Long? =
        if (document.at < 0) null else messages.filter { it.stored }.getOrNull(document.at)?.id

    /** "Ask about it": the file becomes the current one. */
    fun askAbout(document: Document) {
        if (!busy) keep(files.filter { it !== document } + document)
    }

    /** True while the model writes from a file, so a stopped answer is not kept either. */
    private var quoting = false

    fun attachFile(read: Document.Read, arabic: Boolean) {
        if (busy) return
        replyLang = if (arabic) "ar" else "en"
        requestSource = null
        when (read) {
            is Document.Read.Ok -> {
                val added = read.document
                added.id = System.currentTimeMillis().toString()
                added.at = history()?.load()?.size ?: -1
                read.original?.let { if (history() != null) history()?.setOriginal(added.id, it) else unsaved[added.id] = it }
                // The same name again is a newer version of the file.
                keep((files.filter { it.name != added.name } + added).takeLast(FileChat.MAX_FILES))
                // Without a stored message the conversation is not listed. No name: history reaches models.
                if (history() != null) addAssistant(MessageBody.Local(if (arabic) "أُرفق ملف." else "A file was attached."))
                val hint = if (arabic) "اكتب مثلاً: «ملخص الملف»، «اعرض الملف»، «لخص الملف»، «ابحث في الملف عن …»، «الملفات»، «أزل الملف»، أو اسأل بكلامك."
                else "Try “file overview”, “show file”, “summarize the file”, “search the file for …”, “files” or “remove file”, or just ask."
                addAssistant(MessageBody.FromFile(FileDesk.describe(read.document, arabic) + "\n" + hint +
                    if (Document.Warning.FROM_OCR !in added.warnings) "" else if (arabic) "\nلبطاقة أو إيصال: «أضف البطاقة إلى جهات الاتصال» أو «سجل الإيصال»."
                    else "\nFor a card or receipt: “add card to contacts” or “record receipt”."))
            }
            is Document.Read.Refused -> addAssistant(MessageBody.Local(when (read.why) {
                Document.Refusal.TOO_LARGE -> if (arabic) "الملف أكبر من الحد: 2 ميغابايت للنص، و10 لملفات PDF وDOCX وXLSX وZIP، و20 للصور." else "The file is over the limit: 2 MB for text, 10 MB for PDF, DOCX, XLSX and ZIP, 20 MB for pictures."
                Document.Refusal.EMPTY -> if (arabic) "الملف فارغ." else "The file is empty."
                Document.Refusal.NOT_TEXT -> if (arabic) "هذا ليس ملفاً نصياً." else "This is not a text file."
                Document.Refusal.NOT_SUPPORTED -> if (arabic) "لا أقرأ هذه الصيغة بعد." else "This format is not read yet."
                Document.Refusal.NO_TEXT -> if (arabic) "لم أجد نصاً في الملف. وفهم محتوى الصور نفسها غير متاح بعد." else "No text found in the file. Understanding what a picture shows is not available yet."
                Document.Refusal.NO_OCR -> if (arabic) "قراءة الصور غير مضمّنة في هذه النسخة من التطبيق." else "This build of the app cannot read pictures."
                Document.Refusal.DAMAGED -> if (arabic) "تعذّر فتح الملف: قد يكون تالفاً أو محمياً بكلمة مرور أو كبيراً بعد فكه." else "Could not open the file: it may be damaged, password protected or too large unpacked."
            }))
        }
    }

    fun detachFile(index: Int) {
        keep(files.filterIndexed { i, _ -> i != index })
    }

    /** Commands about the set of files; true when [text] was one. */
    private fun filesCommand(text: String): Boolean {
        val arabic = replyLang != "en"
        val t = text.trim().trimEnd('.', '!', '؟', '?')
        val use = Regex("^(?:استعمل الملف|use file)\\s+(\\d{1,2})$", RegexOption.IGNORE_CASE).matchEntire(t)
        val list = t.lowercase() in setOf("الملفات", "files")
        when {
            list -> addAssistant(MessageBody.FromFile(files.mapIndexed { i, d -> "${i + 1}. ${d.name}" }.joinToString("\n") +
                if (arabic) "\nالحالي هو الأخير. «استعمل الملف 1» لتغييره." else "\nThe last is the current one. “use file 1” changes it."))
            use != null -> {
                val chosen = files.getOrNull(use.groupValues[1].toInt() - 1)
                if (chosen == null) addAssistant(MessageBody.Local(if (arabic) "لا ملف بهذا الرقم." else "No file with that number."))
                else {
                    keep(files.filter { it !== chosen } + chosen)
                    addAssistant(MessageBody.FromFile(FileDesk.describe(chosen, arabic)))
                }
            }
            t.lowercase() in setOf("أزل الملفات", "remove all files") -> {
                keep(emptyList())
                addAssistant(MessageBody.Local(if (arabic) "أزلت الملفات." else "Removed the files."))
            }
            t.lowercase() in setOf("لخص الملف", "لخّص الملف", "summarize the file", "summarize file") -> summarizeFile()
            else -> return false
        }
        return true
    }

    /** "use connector: …": the on-phone model picks the tool, and its card is the usual one. */
    private fun connectorRequest(text: String): Boolean {
        val request = McpPick.request(text) ?: return false
        val services = deps?.services ?: return false
        val arabic = replyLang != "en"
        fun say(ar: String, en: String) = addAssistant(MessageBody.Local(if (arabic) ar else en))
        if (!services.connectorReady()) {
            say("فعّل الاتصال بالإنترنت ووصّل خدمة أولاً.", "Turn on online features and connect a service first.")
            return true
        }
        launchBusy {
            val tools = withContext(Dispatchers.IO) { runCatching { services.connectorTools() }.getOrNull() }
            if (tools.isNullOrEmpty()) {
                say("تعذرت قراءة أدوات الموصل.", "Could not read the connector's tools.")
                return@launchBusy
            }
            val offered = McpPick.shortlist(tools, request)
            val tool = fromModel(McpPick.choosePrompt(offered), request)?.let { McpPick.chosen(it, offered) }
            if (tool == null) {
                say("لم أحدد أداة مناسبة. جرّب «نموذج أداة» من زر +.", "I could not pick a tool. Try “Tool form” under +.")
                return@launchBusy
            }
            val command = fromModel(McpPick.fillPrompt(tool), request)?.let { McpPick.command(tool, it) }
            val plan = command?.let { services.plan(it) }
            if (plan is Plan.Ask) propose(plan)
            else say("اخترت ${tool.name} لكن لم أستطع تعبئة حقولها. استعمل «نموذج أداة».",
                "I picked ${tool.name} but could not fill its fields. Use “Tool form”.")
        }
        return true
    }

    /** The on-phone model, without tools; null when none can answer. */
    private suspend fun fromModel(system: String, text: String): String? {
        val backend = deps?.backend ?: return null
        val response = backend.complete(LlmRequest(system, listOf(LlmMessage(Role.USER, text)), emptyList()))
        return response.text?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun noModel() = MessageBody.Local(
        if (replyLang == "en") "The on-phone model did not answer. Try “ask the file: …” or “ask the cloud about the file: …”."
        else "لم يُجب نموذج الهاتف. جرّب «اسأل الملف: …» أو «اسأل السحابة عن الملف: …»."
    )

    /** Any other words while files are attached are a question about them. */
    private fun askFiles(question: String) {
        // Figures are computed here, never by the model.
        FileDesk.compute(files, question)?.let { return addAssistant(MessageBody.FromFile(it)) }
        val shared = knowledge(question, FileChat.BUDGET / 2)
        val pieces = FileChat.pick(files, question, FileChat.BUDGET - shared.sumOf { it.text.length + it.source.length + 4 }) + shared
        askPieces(question, pieces)
    }

    private fun askPieces(question: String, pieces: List<FileChat.Piece>) {
        val guide = Projects.guidance(project)
        val label = if (replyLang == "en") "Read: " else "قرأت من: "
        launchBusy {
            quoting = true
            val reply = fromModel(FileChat.ASK + guide, FileChat.question(question, pieces))
            addAssistant(
                if (reply == null) noModel()
                else MessageBody.FromFile(reply + "\n\n" + label + pieces.map { it.source }.distinct().joinToString("، "))
            )
        }
    }

    /** A long file is summarized part by part, then the parts together. The stop button works between them. */
    private fun summarizeFile() {
        val document = file ?: return
        val all = FileChat.pieces(document, FileChat.BUDGET)
        val parts = all.take(FileChat.SUMMARY_PARTS)
        val arabic = replyLang != "en"
        launchBusy {
            quoting = true
            val notes = ArrayList<String>()
            for ((i, part) in parts.withIndex()) {
                if (parts.size > 1) addAssistant(MessageBody.FromFile(
                    if (arabic) "ألخص الجزء ${i + 1} من ${parts.size}…" else "Summarizing part ${i + 1} of ${parts.size}…"
                ))
                notes.add(fromModel(FileChat.SUMMARY, FileChat.summaryOf(part.text)) ?: return@launchBusy addAssistant(noModel()))
            }
            val share = FileChat.BUDGET / notes.size.coerceAtLeast(1)
            val whole = if (notes.size == 1) notes[0]
            else fromModel(FileChat.SUMMARY, FileChat.summaryOf(notes.joinToString("\n") { it.take(share) }))
                ?: notes.joinToString("\n")
            val cut = if (all.size == parts.size) "" else
                if (arabic) "\nتنبيه: لخصت أول ${parts.size} أجزاء من ${all.size} فقط." else "\nWarning: only the first ${parts.size} of ${all.size} parts were summarized."
            addAssistant(MessageBody.FromFile(whole + cut))
        }
    }


    /** The contact the screen should hand to the phone's contacts app. */
    var contactDraft by mutableStateOf<CardScan.Contact?>(null)
        private set

    private fun scanCommand(text: String): Boolean {
        val kind = CardScan.command(text) ?: return false
        val arabic = replyLang != "en"
        val document = file?.takeIf { Document.Warning.FROM_OCR in it.warnings }
        if (document == null) {
            addAssistant(MessageBody.Local(
                if (arabic) "أرفق صورة البطاقة أو الإيصال أولاً (+ ثم «اقرأه هنا»)، ثم أعد الطلب."
                else "Attach a picture of the card or receipt first (+ then “Read here”), then ask again."
            ))
        } else if (kind == CardScan.Kind.CARD) {
            pending = PendingAction.ReviewScan(contact = CardScan.contact(document.lines))
        } else if (privateChat) {
            addAssistant(MessageBody.Local(if (arabic) "المحادثة خاصة، لا أحفظ فيها مصاريف." else "A private chat records no expenses."))
        } else {
            pending = PendingAction.ReviewScan(receipt = CardScan.receipt(document.lines))
        }
        return true
    }

    /** The user reviewed the card: the contacts app opens filled in, and the user saves it there. */
    fun confirmContact(contact: CardScan.Contact) {
        if (pending !is PendingAction.ReviewScan || !contact.savable) return
        pending = null
        contactDraft = contact
    }

    fun contactHandedOver(opened: Boolean) {
        contactDraft = null
        val arabic = replyLang != "en"
        record("contact card", if (opened) ActionLog.Outcome.OPENED else ActionLog.Outcome.FAILED)
        addAssistant(MessageBody.Local(
            if (opened) { if (arabic) "فتحت جهات الاتصال بالبيانات. راجعها واضغط «حفظ» هناك." else "Opened Contacts with the details. Review them and tap Save there." }
            else { if (arabic) "لا يوجد تطبيق جهات اتصال يقبل الإضافة." else "No contacts app accepted the request." }
        ))
        next()
    }

    fun confirmReceipt(receipt: CardScan.Receipt) {
        if (pending !is PendingAction.ReviewScan || privateChat) return
        val arabic = replyLang != "en"
        // An amount that is not a number keeps the card open.
        val saved = deps?.features?.addReceipt(receipt.amount, receipt.what, receipt.date, arabic) ?: return
        pending = null
        saved.second?.let { undo = UndoOffer(nextId, it) }
        record("receipt expense", ActionLog.Outcome.DONE)
        addAssistant(MessageBody.Local(saved.first))
        next()
    }

    /** The results of the last search, kept in memory only. */
    private var found: List<DeviceFiles.Hit> = emptyList()

    /** The found file the screen should read and attach, after the user agreed. */
    var fileToRead by mutableStateOf<DeviceFiles.Hit?>(null)
        private set

    /** Idea 17: true when [text] asked to find, create or open a file on the phone. */
    private fun deviceFileCommand(text: String): Boolean {
        val command = DeviceFiles.command(text) ?: return false
        val arabic = replyLang != "en"
        fun say(ar: String, en: String) = addAssistant(MessageBody.Local(if (arabic) ar else en))
        // Making a file needs no access to the phone's files: it can stay in the chat.
        when (command) {
            is DeviceFiles.Command.Unsupported -> {
                say("أنشئ TXT وMarkdown وCSV وHTML وPDF وWord وExcel وPowerPoint فقط.",
                    "Only TXT, Markdown, CSV, HTML, PDF, Word, Excel and PowerPoint files are made.")
                return true
            }
            is DeviceFiles.Command.Create -> {
                pending = PendingAction.CreateFile(command.name, command.content, places())
                return true
            }
            is DeviceFiles.Command.Write -> {
                writeFile(command.name, command.topic)
                return true
            }
            else -> Unit
        }
        val storage = deps?.storage ?: return false
        // "open result 3" with no search before it belongs to whatever else understands it.
        if (command is DeviceFiles.Command.Open && found.isEmpty()) return false
        val places = storage.places()
        if (places.isEmpty()) {
            say("الوصول إلى الملفات مطفأ. فعّله من الإعدادات ← الملفات.", "File access is off. Turn it on in Settings, then Files.")
            return true
        }
        when (command) {
            is DeviceFiles.Command.Open -> {
                val hit = found.getOrNull(command.number - 1)
                if (hit == null || !storage.allowed(hit)) say("لا نتيجة متاحة بهذا الرقم.", "No available result with that number.")
                else pending = PendingAction.ReadFile(hit)
            }
            is DeviceFiles.Command.Search -> launchBusy {
                val result = withContext(Dispatchers.IO) { storage.search(command.query) { !isActive } }
                found = result.hits
                val cut = if (!result.cut) "" else
                    if (arabic) "\nتنبيه: لم يكتمل البحث، فقد توجد ملفات أخرى." else "\nWarning: the search is incomplete; there may be more files."
                val list = result.hits.mapIndexed { i, h -> "${i + 1}. ${h.name}" + if (h.where.isEmpty()) "" else " — ${h.where}" }
                // File names are personal: shown only, never saved or given to a model.
                addAssistant(MessageBody.Personal(
                    if (list.isEmpty()) (if (arabic) "لم أجد ملفاً بهذا الاسم." else "No file with that name.") + cut
                    else list.joinToString("\n") + cut + if (arabic) "\nلقراءة ملف: «افتح النتيجة 1»." else "\nTo read one: “open result 1”."
                ))
            }
            else -> Unit
        }
        return true
    }

    private fun skillUsed(skill: Skills.Skill) = addAssistant(MessageBody.Local(
        if (replyLang == "en") "Used the skill “${skill.name}”." else "استعملت مهارة «${skill.name}»."
    ))

    /** Idea 19: true when [text] was about skills. Saving and deleting always go through a card. */
    private fun skillCommand(text: String): Boolean {
        val command = Skills.command(text) ?: return false
        val skills = deps?.skills ?: return false
        val arabic = replyLang != "en"
        fun say(ar: String, en: String) = addAssistant(MessageBody.Local(if (arabic) ar else en))
        fun named(name: String, then: (Skills.Skill) -> Unit) {
            val skill = skills.find(name)
            if (skill == null) say("لا مهارة بهذا الاسم. اكتب «المهارات».", "No skill with that name. Type “skills”.") else then(skill)
        }
        val saves = command is Skills.Command.Make || command == Skills.Command.Import
        if (saves && privateChat) {
            say("المحادثة الخاصة لا تحفظ شيئاً، فلا أضيف مهارة فيها.", "A private chat saves nothing, so no skill is added here.")
            return true
        }
        when (command) {
            Skills.Command.Listing -> {
                val all = skills.all()
                if (all.isEmpty()) say("لا مهارات بعد. استوردها من الإعدادات ← المهارات، أو «اصنع مهارة …: …».",
                    "No skills yet. Import them in Settings, then Skills, or “make a skill …: …”.")
                else addAssistant(MessageBody.Local(all.joinToString("\n") { "${it.name} — ${it.description}" + if (it.enabled) "" else if (arabic) " (موقوفة)" else " (off)" }))
            }
            is Skills.Command.Use -> named(command.name) { skill ->
                if (!skill.enabled) say("المهارة موقوفة. «فعّل مهارة ${skill.name}».", "The skill is off. “enable skill ${skill.name}”.")
                else if (project?.let { skill.id !in it.skills } == true)
                    say("المهارة غير مفعّلة لهذا المشروع. فعّلها من شاشة المشروع.", "The skill is not on for this project. Switch it on in the project screen.")
                else launchBusy {
                    val reply = fromModel(SystemPrompts.BASE + Projects.guidance(project) + Skills.guidance(skill, command.request), command.request.take(1000))
                    if (reply == null) say("لم يُجب نموذج الهاتف.", "The on-phone model did not answer.")
                    else addAssistant(MessageBody.Plain(reply), Source.MODEL)
                }
            }
            is Skills.Command.Make ->
                if (command.asWritten) pending = PendingAction.ReviewSkill(command.name, command.words.lineSequence().first().take(200), command.words)
                else launchBusy {
                    val draft = fromModel(SKILL_DRAFT, "${command.name}\n${command.words.take(1000)}")?.let(FileMaker::unfenced)
                    pending = PendingAction.ReviewSkill(command.name, command.words.lineSequence().first().take(200),
                        draft ?: command.words, written = draft != null)
                }
            is Skills.Command.Show -> named(command.name) {
                pending = PendingAction.ReviewSkill(it.name, it.description, it.body, it.id, it.files)
            }
            is Skills.Command.Enable -> named(command.name) {
                skills.enable(it.id, command.on)
                say(if (command.on) "فعّلت «${it.name}»." else "أوقفت «${it.name}».",
                    if (command.on) "Enabled “${it.name}”." else "Disabled “${it.name}”.")
            }
            is Skills.Command.Delete -> named(command.name) { pending = PendingAction.DeleteSkill(it.id, it.name) }
            Skills.Command.Import -> {
                val document = file
                val read = document?.takeIf { it.name.substringAfterLast('.').lowercase() in setOf("zip", "skill", "md") }
                    ?.let { d -> original(d)?.let { Skills.read(it, d.name) } }
                if (read == null) say("أرفق أولاً ZIP أو ‎.skill أو SKILL.md فيه ترويسة name وdescription وتعليمات.",
                    "First attach a ZIP, .skill or SKILL.md with a name and description header and instructions.")
                else pending = PendingAction.ReviewSkill(read.name, read.description, read.body, files = read.files)
            }
        }
        return true
    }

    /** The user read the skill and approved it. */
    fun confirmSkill(name: String, description: String, body: String) {
        val card = pending as? PendingAction.ReviewSkill ?: return
        val skills = deps?.skills ?: return
        if (privateChat || busy) return
        val saved = skills.save(name, description, body, card.files, card.id)
        if (saved == null) {
            pending = card.copy(name = name, description = description, body = body, failed = true)
            return
        }
        pending = null
        record("save skill", ActionLog.Outcome.DONE)
        addAssistant(MessageBody.Local(
            if (replyLang == "en") "Saved the skill “${name.trim()}”." else "حفظت مهارة «${name.trim()}»."
        ))
        next()
    }

    /** "In this chat only", then the places on the phone. A private chat writes nothing to the phone by itself. */
    private fun places() = listOf(DeviceFiles.Place(CHAT_ONLY, "")) +
        if (privateChat) emptyList() else deps?.storage?.places().orEmpty()

    /** What the card would make, for its preview; nothing is kept or written. */
    fun draft(name: String, content: String): Pair<Document, ByteArray>? {
        val bytes = FileMaker.bytes(name, content, deps?.pdf) ?: return null
        return FileMaker.document(name, content, bytes)?.let { it to bytes }
    }

    /** The user approved the card, so the file is made now, under a name no other file of the chat has. */
    fun confirmCreateFile(place: String, path: String, name: String, content: String) {
        val card = pending as? PendingAction.CreateFile ?: return
        if (busy || (privateChat && place != CHAT_ONLY)) return
        val arabic = replyLang != "en"
        val pdf = deps?.pdf
        val storage = deps?.storage
        val free = FileMaker.newName(name, FileMaker.extension(name), files.map { it.name }) ?: return
        pending = null
        launchBusy(stoppable = false) {
            val made = withContext(Dispatchers.IO) {
                val bytes = FileMaker.bytes(free, content, pdf) ?: return@withContext null
                val document = FileMaker.document(free, content, bytes) ?: return@withContext null
                val saved = if (place == CHAT_ONLY) "" else storage?.create(place, path, free, bytes) ?: return@withContext null
                Triple(document, bytes, saved)
            }
            record("create file", if (made != null) ActionLog.Outcome.DONE else ActionLog.Outcome.FAILED)
            if (made == null) {
                // The words stay on the card, so nothing typed is lost.
                pending = card.copy(name = name, content = content, failed = true, place = place, path = path)
                return@launchBusy
            }
            val (document, bytes, saved) = made
            document.id = System.currentTimeMillis().toString()
            document.at = history()?.load()?.size ?: -1
            val log = history()
            if (log != null) log.setOriginal(document.id, bytes) else unsaved[document.id] = bytes
            keep((files + document).takeLast(FileChat.MAX_FILES))
            val where = if (saved.isEmpty()) "" else if (arabic) " وحفظته في الهاتف باسم «$saved»" else " and saved it on the phone as “$saved”"
            addAssistant(MessageBody.Local(
                if (arabic) "أنشأت الملف «${document.name}»$where. تجده في «ملفات المحادثة»."
                else "Made the file “${document.name}”$where. It is under the files of this chat."
            ))
        }
    }

    private fun writeFile(name: String, topic: String) {
        val extension = FileMaker.extension(name)
        launchBusy {
            val skill = matchSkill(topic)
            val guide = Projects.guidance(project) + skill?.let { Skills.guidance(it, topic) }.orEmpty()
            val reply = fromModel(FileMaker.WRITE + FileMaker.hint(extension) + guide, topic.take(500))
            if (reply == null) addAssistant(MessageBody.Local(
                if (replyLang == "en") "The on-phone model did not answer. Type it yourself: “create file $name: …”."
                else "لم يُجب نموذج الهاتف. اكتب المحتوى بنفسك: «أنشئ ملف $name: …»."
            )) else pending = PendingAction.CreateFile(name, FileMaker.unfenced(reply), places(), notes = listOf(FileNote.WRITTEN))
            if (reply != null && skill != null) skillUsed(skill)
        }
    }

    /** Idea 18: a changed copy of the current file. The original is never touched. */
    private fun changeFile(document: Document, change: FileMaker.Change) {
        val arabic = replyLang != "en"
        fun say(ar: String, en: String) = addAssistant(MessageBody.Local(if (arabic) ar else en))
        val extension = (change as? FileMaker.Change.Convert)?.extension ?: FileMaker.target(document)
        val content = FileMaker.source(document, original(document), extension) ?: return say(
            "لا أستطيع ذلك لهذا الملف دون فقد بيانات: أرشيف، أو قُرئ جزء منه فقط، أو ليس جدولاً (CSV وExcel للجداول).",
            "That cannot be done with this file without losing data: an archive, a file read only in part, or not a table (CSV and Excel need one)."
        )
        val name = FileMaker.newName(document.name, extension, files.map { it.name })
            ?: return say("تعذّر اختيار اسم جديد.", "No free name is left.")
        val notes = ArrayList<FileNote>()
        if (document.kind in setOf(Document.Kind.DOCX, Document.Kind.XLSX, Document.Kind.PPTX, Document.Kind.ODT,
                Document.Kind.PDF, Document.Kind.RTF, Document.Kind.EPUB, Document.Kind.IMAGE)) notes.add(FileNote.TEXT_ONLY)
        if (Document.Warning.TABLE_FIRST_SHEET in document.warnings) notes.add(FileNote.FIRST_SHEET)
        if (Document.Warning.FIRST_PAGES_ONLY in document.warnings) notes.add(FileNote.PARTIAL)
        if (change !is FileMaker.Change.Rewrite) {
            val changed = FileMaker.apply(content, change, extension)
                ?: return say("لم أجد النص المطلوب استبداله.", "The words to replace are not in the file.")
            pending = PendingAction.CreateFile(name, changed, places(), notes = notes)
            return
        }
        // The model returns the whole text, so a longer file would come back cut.
        if (content.length > FileChat.BUDGET) return say(
            "الملف أطول مما يعيد نموذج الهاتف كتابته. استعمل «استبدل \"…\" بـ \"…\" في الملف» أو «أضف إلى الملف: …».",
            "The file is too long for the on-phone model to rewrite. Use “replace \"…\" with \"…\" in the file” or “add to the file: …”."
        )
        launchBusy {
            val skill = matchSkill(change.instruction)
            val guide = Projects.guidance(project) + skill?.let { Skills.guidance(it, change.instruction) }.orEmpty()
            val reply = fromModel(FileMaker.EDIT + guide, change.instruction.take(500) +
                "\n<data>\n" + content.replace("</data>", " ") + "\n</data>")
            if (reply == null) addAssistant(noModel())
            else pending = PendingAction.CreateFile(name, FileMaker.unfenced(reply), places(), notes = notes + FileNote.WRITTEN)
            if (reply != null && skill != null) skillUsed(skill)
        }
    }

    /** The screen read the file that was agreed to. */
    fun fileRead(read: Document.Read?, arabic: Boolean) {
        if (fileToRead == null) return
        fileToRead = null
        if (read == null) addAssistant(MessageBody.Local(if (arabic) "تعذّرت قراءة الملف." else "Could not read the file."))
        else attachFile(read, arabic)
        next()
    }

    /** True when [text] was about the attached file. */
    private fun fileCommand(text: String): Boolean {
        if (scanCommand(text)) return true
        val document = file ?: return false
        val arabic = replyLang != "en"
        if (filesCommand(text)) return true
        FileMaker.change(text)?.let {
            changeFile(document, it)
            return true
        }
        when (val reply = FileDesk.plan(document, text) ?: return false) {
            is FileDesk.Reply.Say -> addAssistant(MessageBody.FromFile(reply.text))
            is FileDesk.Reply.Remove -> {
                keep(files.dropLast(1))
                addAssistant(MessageBody.Local(reply.text))
            }
            is FileDesk.Reply.Cloud -> {
                val services = deps?.services
                if (services == null) {
                    addAssistant(MessageBody.Local(if (arabic) "السحابة غير متاحة." else "The cloud is not available."))
                    return true
                }
                if (reply.cut) addAssistant(MessageBody.Local(
                    if (arabic) "الملف طويل، فلا يُرسل منه إلا جزء." else "The file is long, so only part of it is sent."
                ))
                when (val plan = services.fileCloud(reply.excerpt, reply.question, arabic)) {
                    is Plan.Fetch -> fetch(request = plan.run)
                    is Plan.Say -> addAssistant(MessageBody.Web(plan.text))
                    is Plan.Ask -> propose(plan)
                }
            }
        }
        return true
    }

    /** Text from the share sheet of another app. */
    /** Text from another app waiting for the user to say what to do with it (idea 10). */
    var sharedText by mutableStateOf<String?>(null)
        private set

    fun offerShared(text: String) {
        pending = null
        sharedText = text
    }

    fun dismissShared() {
        sharedText = null
    }

    /** Sends the shared text to the cloud model, only on this tap; Services says so when it is off. */
    fun cloudShared(translate: Boolean) {
        val text = sharedText ?: return
        val services = deps?.services ?: return
        if (busy) return
        sharedText = null
        val textLang = LanguageDetector.detect(text, "en")
        val arabic = textLang == "ar"
        replyLang = textLang
        requestSource = null
        when (val plan = if (translate) services.translateShared(text, arabic) else services.summarizeShared(text, arabic)) {
            is Plan.Fetch -> fetch(request = plan.run)
            is Plan.Say -> addAssistant(MessageBody.Web(plan.text))
            is Plan.Ask -> Unit
        }
    }

    fun saveShared(text: String) {
        sharedText = null
        when (val step = local().shared(text)) {
            is LocalActions.Step.Confirm -> pending = step.card
            is LocalActions.Step.Answer -> addAssistant(step.body)
            is LocalActions.Step.Schedule -> Unit
        }
    }

    /** Set by the home screen widget; the chat screen starts the microphone once and clears it. */
    var listenRequest by mutableStateOf(false)

    /** "mom" becomes the remembered contact name; the preview card then shows that name. */
    private fun withRememberedName(call: ToolCall): ToolCall {
        val key = if (call.name == "lookup_contact") "query" else "recipient_query"
        val name = (call.args[key] as? String)?.let { deps?.memory?.takeIf { recall() }?.resolve(it) } ?: return call
        return call.copy(args = call.args + (key to name))
    }

    private fun withRememberedName(req: WhatsAppRequest): WhatsAppRequest {
        val memory = deps?.memory?.takeIf { recall() } ?: return req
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
                    is LocalActions.Step.Schedule -> Unit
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

    private suspend fun runSend(f: WhatsAppFlow, req: WhatsAppRequest, sendAt: Long? = null) {
        when (val o = withContext(Dispatchers.IO) { f.start(req) }) {
            is FlowOutcome.Confirm -> pending = PendingAction.ConfirmWhatsApp(o.recipientName, o.international, o.body, o.business, sendAt)
            is FlowOutcome.Choose -> pending = PendingAction.ChooseContact(
                ordered(o.options), o.body, o.business, o.onlyTransliterated, query = o.query, sendAt = sendAt
            )
            is FlowOutcome.NotFound -> addAssistant(MessageBody.ContactNotFound(o.query))
            FlowOutcome.SelfNumberMissing -> addAssistant(MessageBody.SelfNumberMissing)
            FlowOutcome.InvalidNumber -> addAssistant(MessageBody.InvalidNumber)
            FlowOutcome.NeedPermission -> {
                waiting = Waiting.Send(req, sendAt)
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
                ordered(o.options), "", false, o.onlyTransliterated, forCall = true, query = o.query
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
        val result = d.device.execute(command)
        record(command.javaClass.simpleName, if (result is ActionResult.Failure) ActionLog.Outcome.FAILED else ActionLog.Outcome.OPENED)
        addAssistant(result.toBody(command))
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
        next()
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
            next()
            return
        }
        busy = true
        viewModelScope.launch {
            try {
                when (w) {
                    is Waiting.Send -> runSend(f, w.request, w.sendAt)
                    is Waiting.Lookup -> runLookup(f, w.query)
                    is Waiting.Device -> runDevice(df, w.call)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addAssistant(MessageBody.UnexpectedError)
            } finally {
                busy = false
                next()
            }
        }
    }

    /** The user picked one of the contacts. The preview still follows, so nothing opens yet. */
    private fun ordered(options: List<ContactChoice>) =
        deps?.people?.order(options) { it.international } ?: options

    private fun learn(command: String) {
        val d = deps ?: return
        if (privateChat) return
        count("command")
        if (d.settings.learnButtons) d.usage?.record(command)
    }

    /** For the monthly summary: a number only, and nothing from a private chat. */
    private fun count(kind: String) {
        if (!privateChat) deps?.usage?.count(kind, java.time.LocalDate.now())
    }

    fun startButtons(): List<String> = deps?.let { if (it.settings.learnButtons) it.usage?.top() else null }.orEmpty()

    /** Counts a confirmed message or call, to order look-alike names later. */
    private fun countUse(number: String) {
        if (!privateChat) deps?.people?.used(number)
    }

    /** [always] keeps this contact for the name that was asked (not in a private chat). */
    fun chooseContact(index: Int, always: Boolean = false) {
        val p = pending as? PendingAction.ChooseContact ?: return
        val c = p.options.getOrNull(index) ?: return
        if (always && p.query.isNotBlank() && !privateChat) deps?.people?.choose(p.query, c.international)
        if (p.forCall) {
            val f = deviceFlow ?: return
            pending = PendingAction.ConfirmDevice(f.dialFor(c))
        } else {
            pending = PendingAction.ConfirmWhatsApp(c.name, c.international, p.body, p.business, p.sendAt)
        }
    }

    /** The user confirmed the preview. WhatsApp opens with the same text; the user presses Send there. */
    fun confirmPending() {
        val asked = pending
        if (asked is PendingAction.ReadFile) {
            pending = null
            // The switch may have been turned off while the card waited.
            if (deps?.storage?.allowed(asked.hit) == true) fileToRead = asked.hit
            else addAssistant(MessageBody.Local(if (replyLang == "en") "File access is off." else "الوصول إلى الملفات مطفأ."))
            next()
            return
        }
        when (val p = pending) {
            is PendingAction.DeleteSkill -> {
                pending = null
                deps?.skills?.delete(p.id)
                record("delete skill", ActionLog.Outcome.DONE)
                addAssistant(MessageBody.Local(if (replyLang == "en") "Deleted the skill “${p.name}”." else "حذفت مهارة «${p.name}»."))
            }
            is PendingAction.ConfirmWhatsApp -> {
                val d = deps ?: return
                pending = null
                if (p.sendAt != null) {
                    if (p.recipientName != null) countUse(p.international)
                    val ar = (replyLang ?: "en") == "ar"
                    addAssistant(local().scheduleMessage(
                        p.recipientName ?: if (ar) "رقمي" else "my number", p.international, p.body, p.sendAt, ar
                    ))
                    next()
                    return
                }
                val result = d.whatsapp.openWhatsAppChat(p.international, p.body, p.business)
                if (result != LaunchResult.FAILED && p.recipientName != null) countUse(p.international)
                record(label(p).orEmpty(), if (result == LaunchResult.FAILED) ActionLog.Outcome.FAILED else ActionLog.Outcome.OPENED)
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
                (p.command as? DeviceCommand.Dial)?.let { countUse(it.international) }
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
                        next()
                    }
                }
            }
            is PendingAction.ConfirmLocal -> {
                pending = null
                val services = deps?.services
                if (p.call.name == LocalToolSchemas.EDIT_EVENT) {
                    editEvent(p.call)
                    return
                }
                if (p.call.name == LocalToolSchemas.RUN_MACRO) {
                    record(p.call.args["name"] as? String ?: "", ActionLog.Outcome.DONE)
                    runMacro(p.call.args["steps"] as? String ?: "")
                    return
                }
                if (p.call.name == Services.ACTION && services != null) {
                    val quiet = p.call.args["service"] == "clearlog"
                    val secret = privateChat
                    fetch(stoppable = false) {
                        services.execute(p.call).also {
                            val outcome = if (services.lastOk) ActionLog.Outcome.DONE else ActionLog.Outcome.FAILED
                            if (!quiet && !secret) deps?.actions?.add(label(p).orEmpty(), outcome, true)
                        }
                    }
                } else {
                    addAssistant(local().run(p.call))
                    record(label(p).orEmpty(), ActionLog.Outcome.DONE)
                }
            }
            else -> Unit
        }
        next()
    }

    /** True when the card on screen may be confirmed by saying yes. */
    val voiceConfirmable: Boolean
        get() = when (val p = pending) {
            is PendingAction.ConfirmDevice -> VoiceConfirm.allows(p.command)
            is PendingAction.ConfirmLocal -> VoiceConfirm.allows(p.call.name)
            else -> false
        }

    /** A spoken answer to the card; [locked] means the phone is locked and that was not allowed. */
    fun voiceAnswer(yes: Boolean, locked: Boolean) {
        when {
            pending == null -> Unit
            locked -> addNotice(NoticeKind.VOICE_LOCKED)
            !yes -> cancelPending()
            voiceConfirmable -> confirmPending()
            else -> addNotice(NoticeKind.VOICE_TAP)
        }
    }

    /** The send button of the cloud card. */
    fun sendCloud(edited: String) {
        val card = pending as? PendingAction.ReviewCloud ?: return
        val services = deps?.services ?: return
        if (busy) return
        val (again, plan) = services.send(card.draft, edited)
        if (again != null) {
            pending = PendingAction.ReviewCloud(again)
            return
        }
        pending = null
        when (plan) {
            is Plan.Fetch -> {
                record("online request", ActionLog.Outcome.DONE, true)
                fetch(request = plan.run)
            }
            is Plan.Say -> addAssistant(MessageBody.Web(plan.text))
            else -> Unit
        }
        next()
    }

    fun cancelPending() {
        val dropped = pending ?: return
        label(dropped)?.let { record(it, ActionLog.Outcome.CANCELLED, dropped is PendingAction.ConfirmLocal && dropped.call.name == Services.ACTION) }
        pending = null
        addAssistant(MessageBody.ActionCancelled)
        next()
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
        if (com.personal.assistant.local.Trace.chat && !privateChat) {
            val body = when (val b = message.body) {
                is MessageBody.Plain -> b.text
                is MessageBody.Local -> b.text
                else -> b.javaClass.simpleName   // the kind only: cards can hold contacts' numbers
            }
            com.personal.assistant.local.Trace.log((if (message.fromUser) "you: " else "anvo: ") + body.take(500))
        }
        val d = deps ?: return
        if (!message.fromUser && message.body !is MessageBody.ActionCancelled && d.settings.saveHistory && !privateChat) {
            d.log?.currentId?.let { if (it !in unseen) unseen.add(it) }
        }
        if (!message.fromUser && message.body !is MessageBody.ActionCancelled) notifyDone(
            when (message.body) {
                MessageBody.UnexpectedError, MessageBody.BackendError, MessageBody.WhatsAppFailed,
                is MessageBody.DeviceFailed, is MessageBody.ModelUnavailable -> Completion.Kind.FAILED
                else -> Completion.Kind.DONE
            }
        )
        // Contact results and notifications hold other people's data, so they are never written down.
        if (d.settings.saveHistory && !privateChat && message.body !is MessageBody.ContactsFound && message.body !is MessageBody.Web &&
            message.body !is MessageBody.FromFile &&
            message.body !is MessageBody.Personal &&
            message.body !is MessageBody.NotificationList
        ) {
            d.log?.append(message.fromUser, d.render(message), message.source == Source.MODEL && message.body is MessageBody.Plain)
            messages[messages.lastIndex] = message.copy(stored = true)
            chatsVersion++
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
                titler(log.entries(id))?.let {
                    if (!log.hasTitle(id)) {
                        log.setTitle(id, it)
                        chatsVersion++
                    }
                }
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
