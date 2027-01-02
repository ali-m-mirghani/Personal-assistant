package com.personal.assistant.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.personal.assistant.ui.AnvoMark
import com.personal.assistant.ui.Glyph
import com.personal.assistant.ui.LineIcon
import com.personal.assistant.ui.MarkState
import java.awt.Dimension
import java.awt.Toolkit
import com.personal.assistant.memory.MemoryContext
import com.personal.assistant.skills.Skills
import java.io.File
import java.time.LocalTime
import java.util.Properties
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun version(): String {
    val stream = Line::class.java.getResourceAsStream("/version.properties") ?: return ""
    return stream.use { Properties().apply { load(it) } }.getProperty("VERSION_NAME", "")
}

private val home = File(System.getProperty("user.home"))
private val chatFolder = File(home, ".anvo/chats")
private val oldChat = File(home, ".anvo/chat.json")
private val themeFile = File(home, ".anvo/theme.txt")
private val actionLog = File(home, ".anvo/actions.log")
private val speakMark = File(home, ".anvo/speak.txt")

fun main() = application {
    val mind = remember { Mind() }
    val frame = rememberWindowState(size = DpSize(1100.dp, 750.dp))
    var theme by remember { mutableStateOf(runCatching { themeFile.readText().trim() }.getOrDefault("auto")) }
    Window(onCloseRequest = { Speech.stop(); mind.close(); exitApplication() }, state = frame, title = "Anvo ${version()}") {
        LaunchedEffect(Unit) { this@Window.window.minimumSize = Dimension(900, 600) }
        val dark = when (theme) {
            "light" -> false
            "dark" -> true
            else -> isSystemInDarkTheme()
        }
        AnvoTheme(dark) {
            CompositionLocalProvider(LocalLayoutDirection provides if (Lang.english) LayoutDirection.Ltr else LayoutDirection.Rtl) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Screen(
                        mind, theme,
                        onTheme = { choice ->
                            theme = choice
                            runCatching { themeFile.parentFile.mkdirs(); themeFile.writeText(choice) }
                        },
                        stepAside = { away -> frame.isMinimized = away },
                    )
                }
            }
        }
    }
}

@Composable
private fun Screen(mind: Mind, theme: String, onTheme: (String) -> Unit, stepAside: (Boolean) -> Unit) {
    // The last screenshot, until dismissed.
    var shot by remember { mutableStateOf<ImageBitmap?>(null) }
    var attached by remember { mutableStateOf<Attachment?>(null) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    // A command running, apart from the model answering: either can finish first.
    var running by remember { mutableStateOf(false) }
    var chat by remember {
        Chats.adopt(oldChat, chatFolder)
        mutableStateOf(Chats.all(chatFolder).firstOrNull()?.file ?: Chats.fresh(chatFolder))
    }
    val lines = remember { mutableStateListOf<Line>().apply { addAll(ChatStore.load(chat)) } }
    var chats by remember { mutableStateOf(Chats.all(chatFolder)) }
    var page by remember { mutableStateOf(Place.CHAT) }
    val apps = remember { Action.installedApps() }
    // The request on the card, or running. Only one at a time.
    var request by remember { mutableStateOf<Request?>(null) }
    var waitingState by remember { mutableStateOf("") }

    val stop = remember { AtomicBoolean() }
    val reminders = remember { Reminders(File(home, ".anvo/tasks.tsv")) }
    val facts = remember { Facts(File(home, ".anvo/memory.tsv")) }
    val skills = remember { Skills(File(home, ".anvo/skills")) }
    val projects = remember { ProjectStore(File(home, ".anvo/projects")) }
    // One for each project, kept so that "forget …" and its "yes" meet in the same one.
    val projectFacts = remember { HashMap<String, Facts>() }
    fun memoryOf(id: String) = projectFacts.getOrPut(id) { Facts(projects.memory(id)) }

    fun save() {
        if (lines.isEmpty()) return
        ChatStore.save(chat, lines)
        chats = Chats.all(chatFolder)
    }

    fun add(line: Line) {
        lines.add(line)
        save()
    }

    var speaking by remember { mutableStateOf(speakMark.isFile) }
    // Said once: Windows without an Arabic voice would repeat it after every answer.
    var voiceMissingSaid by remember { mutableStateOf(false) }

    // Answers and reminders only: what a command returns can be a whole file.
    fun aloud(text: String) {
        if (!speaking) return
        Speech.say(text) {
            SwingUtilities.invokeLater {
                if (!voiceMissingSaid) {
                    voiceMissingSaid = true
                    add(Line(false, tr("لا يوجد في ويندوز صوت عربي يمكن لـ Anvo استعماله. يمكنك إضافته من: الإعدادات، الوقت واللغة، الكلام.", "Windows has no Arabic voice Anvo can use. Add one in Settings, Time & language, Speech.")))
                }
            }
        }
    }

    fun reply(text: String) {
        add(Line(false, text))
        aloud(text)
    }

    fun setSpeaking(on: Boolean) {
        speaking = on
        if (!on) Speech.stop()
        runCatching { speakMark.parentFile.mkdirs(); if (on) speakMark.writeText("") else speakMark.delete() }
    }

    fun open(file: File) {
        Speech.stop()
        chat = file
        lines.clear()
        lines.addAll(ChatStore.load(file))
        mind.recall(Chats.turns(lines))
        facts.cancel()
        projectFacts.values.forEach { it.cancel() }
        shot = null
        attached = null
        page = Place.CHAT
    }

    val approvals = remember {
        Approvals(
            who = { mind.who },
            stepAside = { away -> SwingUtilities.invokeLater { stepAside(away) } },
            log = actionLog,
            changed = { asked ->
                // Read now: the request moves on while this waits for the window's thread.
                val state = asked.state
                SwingUtilities.invokeLater {
                    request = asked.takeIf { state == "waiting" || state == "running" || state == "approved" }
                    waitingState = state
                    running = state == "running" && asked.action !is Action.Phone
                    val from = if (asked.remote) tr("من الهاتف: ${asked.action.exact}\n", "From the phone: ${asked.action.exact}\n") else ""
                    when (state) {
                        "done" -> {
                            add(Line(false, from + asked.result))
                            val action = asked.action
                            if (action is Action.Screenshot) {
                                shot = runCatching { ImageIO.read(action.file).toComposeImageBitmap() }.getOrNull()
                            }
                        }
                        "refused" -> add(Line(false, from + tr("لم أنفّذ شيئاً.", "Nothing was done.")))
                        "expired" -> add(Line(false, from + tr("انتهت المهلة، ولم أنفّذ شيئاً.", "Timed out. Nothing was done.")))
                        "approved" -> add(Line(false, tr("بانتظار الهاتف…", "Waiting for the phone…")))
                        "running" -> if (asked.action.needsScreen) shot = null
                    }
                }
            },
        )
    }
    LaunchedEffect(Unit) {
        mind.remote = RemoteApi({ mind.controlKey.takeIf { mind.control } }, approvals, reminders, facts, { mind.who != Who.COMPUTER }) { Action.parse(it, home, apps) }
        mind.loadSaved()
    }
    // Reminders, including those that fell due while Anvo was closed.
    LaunchedEffect(Unit) {
        while (true) {
            // Not while a command is using the screen: the window must not come in front of it.
            if (!running) {
                val due = reminders.due()
                if (due.isNotEmpty()) {
                    due.forEach { add(Line(false, "⏰ ${reminders.time(it)}  ${it.title}")) }
                    page = Place.CHAT
                    aloud(due.joinToString("\n") { it.title })
                    stepAside(false)
                    Toolkit.getDefaultToolkit().beep()
                }
            }
            delay(10_000)
        }
    }
    // A request from the phone that nobody answers must leave the card.
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            approvals.expire()
        }
    }

    fun send(text: String) {
        Speech.stop()
        page = Place.CHAT
        add(Line(true, text))
        val project = projects.of(chat)
        // A project's chat remembers into the project.
        val here = project?.let { memoryOf(it.id) } ?: facts
        // Skill commands first: their phrases are exact.
        var prompt = text
        var guide = ""
        when (val command = Skills.command(text)) {
            null -> {}
            is Skills.Command.Use -> {
                val skill = skills.find(command.name)
                if (skill == null || !skill.enabled) {
                    reply(tr("لا مهارة مفعّلة بهذا الاسم. راجع صفحة المهارات.", "No enabled skill with that name. See the Skills page."))
                    return
                }
                if (project != null && skill.id !in project.skills) {
                    reply(tr("المهارة غير مفعّلة لهذا المشروع. فعّلها من صفحة المشاريع.", "The skill is not on for this project. Switch it on on the Projects page."))
                    return
                }
                if (!mind.ready) {
                    reply(Answers.noModel(command.request))
                    return
                }
                prompt = command.request
                guide = Skills.guidance(skill, prompt)
            }
            Skills.Command.Listing -> {
                val all = skills.all()
                reply(
                    if (all.isEmpty()) tr("لا مهارات بعد. استوردها من صفحة المهارات.", "No skills yet. Import them on the Skills page.")
                    else all.joinToString("\n") { "${it.name}: ${it.description}" + if (it.enabled) "" else tr(" (موقوفة)", " (off)") }
                )
                return
            }
            is Skills.Command.Enable -> {
                val skill = skills.find(command.name)
                if (skill != null) skills.enable(skill.id, command.on)
                reply(
                    if (skill == null) tr("لا مهارة بهذا الاسم.", "No skill with that name.")
                    else if (command.on) tr("فعّلت «${skill.name}».", "Enabled “${skill.name}”.")
                    else tr("أوقفت «${skill.name}».", "Disabled “${skill.name}”.")
                )
                return
            }
            is Skills.Command.Show -> {
                reply(skills.find(command.name)?.let { "${it.name}\n${it.description}\n\n${it.body}" } ?: tr("لا مهارة بهذا الاسم.", "No skill with that name."))
                return
            }
            // Adding and deleting are done on the page, where the skill is seen first.
            Skills.Command.Import, is Skills.Command.Delete -> {
                page = Place.SKILLS
                return
            }
            is Skills.Command.Make -> {
                reply(tr("صنع المهارات متاح على الهاتف فقط حالياً.", "Making skills is on the phone only for now."))
                return
            }
        }
        // A command is one line. Several lines are something written or pasted, and only the model reads them.
        val one = guide.isEmpty() && '\n' !in text
        if (one) {
            // First, as its phrases are exact: "delete task x" must not be read as a file.
            val about = reminders.handle(text)
            if (about != null) {
                here.cancel()
                reply(about)
                return
            }
            val remembered = here.handle(text)
            if (remembered != null) {
                reply(remembered)
                return
            }
            val action = Action.parse(text, home, apps)
            if (action is Action.Phone && !mind.control) {
                add(Line(false, tr("فعّل «التحكم من الهاتف» أولاً.", "Turn on “Control from the phone” first.")))
                return
            }
            if (action != null) {
                if (approvals.offer(action, remote = false) == null) add(Line(false, tr("انتظر حتى ينتهي الأمر الجاري.", "Wait for the current command to finish.")))
                return
            }
        } else {
            reminders.cancel()
            here.cancel()
        }
        val known = if (one) Answers.known(text) else null
        if (known != null || !mind.ready) {
            reply(known ?: Answers.noModel(text))
            return
        }
        busy = true
        stop.set(false)
        // The answer's place, filled as it is written; other lines can only be added after it.
        val at = lines.size
        lines.add(Line(false, "…"))
        // As on the phone: a project knows its own, and the general too when linked.
        val general = if (project == null || project.linked) facts.lines() else emptyList()
        val own = project?.let { here.lines() }
            ?: projects.all().filter { it.linked }.flatMap { memoryOf(it.id).lines() }
        val background = MemoryContext.build((general + own).distinct(), emptyList(), prompt) + attached?.background(prompt).orEmpty() + guide +
            ProjectStore.guidance(project) +
            // One file's room at a time: an attached file comes before the project's.
            project?.takeIf { attached == null }?.let { knowledge(projects.files(it.id), prompt) }.orEmpty()
        scope.launch {
            var finished = false
            val answer = mind.ask(prompt, background, { part ->
                SwingUtilities.invokeLater { if (!finished) lines[at] = Line(false, part, rich = true) }
            }, stop::get)
            finished = true
            lines[at] = Line(false, answer, rich = true)
            save()
            aloud(answer)
            busy = false
        }
    }

    val working = busy || running
    Row(Modifier.fillMaxSize()) {
        Side(
            page, chats, chat, working,
            onNew = { open(Chats.fresh(chatFolder)) },
            onPlace = { page = it },
            onChat = { open(it) },
            onDelete = { file ->
                file.delete()
                chats = Chats.all(chatFolder)
                if (file == chat) open(Chats.fresh(chatFolder))
            },
        )
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 820.dp).fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
                StatusPill(mind) { page = Place.SETTINGS }
                if (page == Place.CHAT) projects.of(chat)?.let {
                    Text(tr("المشروع: ", "Project: ") + it.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                val rest = Modifier.weight(1f).fillMaxWidth()
                when (page) {
                    Place.CHAT ->
                        if (lines.isEmpty()) NewHome(rest, ::send)
                        else Talk(lines, busy && lines.lastOrNull()?.text == "…", rest)
                    Place.MEMORY -> MemoryPage(facts, rest)
                    Place.REMINDERS -> RemindersPage(reminders, rest)
                    Place.COMMANDS -> CommandsPage(rest, ::send)
                    Place.CONNECTORS -> ConnectorsPage(rest) { mcp, tool, arguments ->
                        val action = Action.Connector(mcp.service.name, tool.name, Json.write(arguments)) { mcp.call(tool, arguments) }
                        // To the chat, where the card and then the answer appear.
                        page = Place.CHAT
                        if (approvals.offer(action, remote = false) == null) add(Line(false, tr("انتظر حتى ينتهي الأمر الجاري.", "Wait for the current command to finish.")))
                    }
                    Place.SKILLS -> SkillsPage(skills, rest)
                    Place.PROJECTS -> ProjectsPage(projects, skills, ::memoryOf, working, rest) { id ->
                        val fresh = Chats.fresh(chatFolder)
                        projects.join(id, fresh)
                        open(fresh)
                    }
                    Place.SETTINGS -> SettingsPage(mind, working, theme, onTheme, speaking, ::setSpeaking, version(), rest)
                }
                if (page == Place.CHAT) shot?.let { image ->
                    ScreenPicture(image, onPick = { x, y -> if (!running) approvals.offer(Action.Click(x, y), remote = false) }, onClose = { shot = null })
                }
                // On every page: a request from the phone must not go unseen.
                request?.takeIf { waitingState == "waiting" }?.let { waiting ->
                    Approval(waiting, approvals.may(Device.COMPUTER, waiting)) { yes -> approvals.decide(waiting.id, yes, Device.COMPUTER) }
                }
                if (page == Place.CHAT) {
                    attached?.let { FileChip(it) { attached = null } }
                    Composer(working, if (busy) ({ stop.set(true) }) else null, ::send, onProblem = { add(Line(false, it)) }, onAttach = {
                        pickTextFile()?.let { file ->
                            when (val result = Attachment.read(file)) {
                                is Attachment.Result.Read -> attached = result.file
                                is Attachment.Result.Refused -> add(Line(false, result.why))
                            }
                        }
                    })
                }
            }
        }
    }
}

/** The parts of the project's files that share a word with the question, as one attached file. */
private fun knowledge(files: List<File>, question: String): String {
    val wanted = question.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).map { it.removePrefix("ال") }.filter { it.length >= 3 }
    val matching = files.mapNotNull { (Attachment.read(it) as? Attachment.Result.Read)?.file }
        .filter { file -> wanted.any { it in file.text.lowercase() } }
    if (matching.isEmpty()) return ""
    val joined = matching.joinToString("\n") { "${it.name}:\n${it.text}" }
    return Attachment("project files", joined).background(question)
}

private enum class Place { CHAT, MEMORY, REMINDERS, COMMANDS, CONNECTORS, SETTINGS, SKILLS, PROJECTS }

/** The side list of the phone, always open here: new chat, places, earlier chats, settings at the bottom. */
@Composable
private fun Side(
    page: Place,
    chats: List<Chats.Entry>,
    current: File,
    busy: Boolean,
    onNew: () -> Unit,
    onPlace: (Place) -> Unit,
    onChat: (File) -> Unit,
    onDelete: (File) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() > 0.5f
    var deleting by remember { mutableStateOf<File?>(null) }
    Surface(Modifier.width(280.dp).fillMaxHeight(), color = colors.surface) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 16.dp)) {
            Text(
                "ANVO",
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = Cinzel, letterSpacing = 8.sp),
                modifier = Modifier.padding(start = 16.dp, bottom = 12.dp),
            )
            PillButton(tr("محادثة جديدة", "New chat"), enabled = !busy, onClick = onNew)
            Spacer(Modifier.height(8.dp))
            DotItem(Color(if (light) 0xFFC2185B else 0xFFFF5C97), tr("ذاكرتي", "My memory"), page == Place.MEMORY) { onPlace(Place.MEMORY) }
            DotItem(Color(if (light) 0xFF1F6FC4 else 0xFF7DB7FF), tr("تذكيراتي", "My reminders"), page == Place.REMINDERS) { onPlace(Place.REMINDERS) }
            DotItem(colors.tertiary, tr("الأوامر", "Commands"), page == Place.COMMANDS) { onPlace(Place.COMMANDS) }
            DotItem(colors.primary, tr("الموصلات", "Connectors"), page == Place.CONNECTORS) { onPlace(Place.CONNECTORS) }
            DotItem(colors.secondary, tr("المهارات", "Skills"), page == Place.SKILLS) { onPlace(Place.SKILLS) }
            DotItem(colors.tertiary, tr("المشاريع", "Projects"), page == Place.PROJECTS) { onPlace(Place.PROJECTS) }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                items(chats) { entry ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                            .background(if (entry.file == current && page == Place.CHAT) colors.secondaryContainer else Color.Transparent)
                            .clickable(enabled = !busy) { onChat(entry.file) }.padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            entry.title, Modifier.weight(1f).padding(vertical = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                        )
                        TextButton(
                            enabled = !busy,
                            onClick = { if (deleting == entry.file) onDelete(entry.file) else deleting = entry.file },
                        ) { Text(if (deleting == entry.file) tr("احذف؟", "Delete?") else "✕") }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.secondaryContainer)
                    .clickable { onPlace(Place.SETTINGS) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LineIcon(Glyph.PERSON, colors.tertiary)
                Text(tr("الإعدادات", "Settings"), Modifier.weight(1f).padding(horizontal = 12.dp))
                LineIcon(Glyph.CHEVRON, colors.onSurfaceVariant, Modifier.size(18.dp), directional = true)
            }
        }
    }
}

/** Where the answers are worked out, as on the phone's top bar. */
@Composable
private fun StatusPill(mind: Mind, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(RoundedCornerShape(16.dp)).background(colors.secondaryContainer).clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (mind.ready) OnDevice else colors.outline))
            Spacer(Modifier.width(8.dp))
            Text(
                if (mind.ready) tr("على هذا الحاسوب · ${mind.status}", "On this computer · ${mind.status}") else mind.status.lineSequence().first(),
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The empty chat: the flower, the greeting, and ways to start. */
@Composable
private fun NewHome(modifier: Modifier, onSend: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() > 0.5f
    val greeting = remember(Lang.english) { if (LocalTime.now().hour in 4..11) tr("صباح الخير", "Good morning") else tr("مساء الخير", "Good evening") }
    Column(modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(12.dp))
        BreathingFlower(200.dp)
        Text(greeting, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
        Text(tr("بماذا نبدأ؟", "Where shall we start?"), color = colors.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        val shape = RoundedCornerShape(24.dp)
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(shape)
                .background(Brush.linearGradient(if (light) listOf(Color(0xFFFFDCEB), Color(0xFFF4E6FA)) else listOf(Color(0xFF4A0F33), Color(0xFF1C0C22))))
                .border(1.dp, if (light) Color(0xFFEDB8D3) else Color(0xFF5A1F45), shape)
                .clickable { onSend(tr("التاريخ", "date")) }.padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Text(tr("يومك", "Your day"), style = MaterialTheme.typography.labelMedium, color = if (light) Color(0xFFA80F56) else Color(0xFFFF9BC0))
            Text(tr("تاريخ اليوم", "Today’s date"), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StartCard(Glyph.CHECK, colors.tertiary, tr("مهامي", "my tasks"), Modifier.weight(1f)) { onSend(tr("مهامي", "my tasks")) }
            StartCard(Glyph.SUN, if (light) Color(0xFF1F6FC4) else Color(0xFF7DB7FF), tr("صلاة بغداد", "prayer baghdad"), Modifier.weight(1f)) { onSend(tr("صلاة بغداد", "prayer baghdad")) }
            StartCard(Glyph.CUBE, colors.primary, tr("ماذا تتذكر", "what do you remember"), Modifier.weight(1f)) { onSend(tr("ماذا تتذكر", "what do you remember")) }
        }
    }
}

@Composable
private fun ScreenPicture(image: ImageBitmap, onPick: (Int, Int) -> Unit, onClose: () -> Unit) {
    var shown by remember { mutableStateOf(IntSize.Zero) }
    // A screen is read left to right whatever the window's language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                image,
                contentDescription = tr("صورة الشاشة", "screenshot"),
                modifier = Modifier.heightIn(max = 300.dp)
                    .aspectRatio(image.width.toFloat() / image.height, matchHeightConstraintsFirst = true)
                    .onSizeChanged { shown = it }
                    .pointerInput(image) {
                        detectTapGestures { at ->
                            if (shown.width > 0 && shown.height > 0) {
                                onPick((at.x * image.width / shown.width).toInt(), (at.y * image.height / shown.height).toInt())
                            }
                        }
                    },
            )
            TextButton(onClick = onClose) { Text(tr("إخفاء الصورة", "Hide picture")) }
        }
    }
}

/** What will be done, in full, and the two answers. Nothing happens without the first. */
@Composable
private fun Approval(request: Request, mayApprove: Boolean, decide: (Boolean) -> Unit) {
    val action = request.action
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            if (request.remote) Text(tr("طلب من الهاتف", "Request from the phone"), color = MaterialTheme.colorScheme.primary)
            Text(action.question(), style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
            // Apart from the sentence, so that right-to-left text cannot reorder a path or a command.
            if (action.exact.isNotEmpty()) SelectionContainer {
                Text(
                    action.exact,
                    Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(max = 160.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                )
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mayApprove) Button(onClick = { decide(true) }) { Text(tr("نفّذ", "Run")) } else Text(tr("الموافقة من الهاتف", "Approve on the phone"))
                OutlinedButton(onClick = { decide(false) }) { Text(tr("إلغاء", "Cancel")) }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Composer(busy: Boolean, onStop: (() -> Unit)?, onSend: (String) -> Unit, onProblem: (String) -> Unit, onAttach: () -> Unit) {
    var input by remember { mutableStateOf(TextFieldValue()) }
    val colors = MaterialTheme.colorScheme
    val own = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface, textDirection = TextDirection.Content)

    fun send() {
        val text = input.text.trim()
        if (text.isEmpty() || busy) return
        input = TextFieldValue()
        onSend(text)
    }

    val shape = RoundedCornerShape(30.dp)
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(shape).background(colors.surfaceVariant)
            .border(1.dp, colors.outlineVariant, shape).padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon(
            Glyph.FILE, colors.onSurfaceVariant,
            Modifier.padding(end = 12.dp).size(22.dp).clickable(onClick = onAttach), description = tr("إرفاق ملف", "Attach a file"),
        )
        BasicTextField(
            value = input,
            onValueChange = { input = it },
            maxLines = 6,
            textStyle = own,
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier.weight(1f).padding(end = 8.dp).onPreviewKeyEvent {
                if (it.key != Key.Enter && it.key != Key.NumPadEnter) false
                else {
                    if (it.type == KeyEventType.KeyDown) {
                        if (!it.isShiftPressed) send()
                        else input.selection.let { at ->
                            // Put in by hand: the field does not break a line on Shift+Enter by itself.
                            input = TextFieldValue(input.text.replaceRange(at.min, at.max, "\n"), TextRange(at.min + 1))
                        }
                    }
                    true
                }
            },
            decorationBox = { field ->
                Box {
                    if (input.text.isEmpty()) Text(tr("اكتب هنا — Shift+Enter لسطر جديد", "Type here — Shift+Enter for a new line"), color = colors.onSurfaceVariant)
                    field()
                }
            },
        )
        DictationButton(
            onText = { words ->
                val all = if (input.text.isBlank()) words else input.text.trimEnd() + " " + words
                input = TextFieldValue(all, TextRange(all.length))
            },
            onProblem = onProblem,
        )
        if (onStop != null) RoundAction(true, onStop) { Box(Modifier.size(14.dp).background(Color.White)) }
        else RoundAction(!busy, ::send) { LineIcon(Glyph.PLANE, Color.White, description = tr("إرسال", "Send")) }
    }
}

/** Takes the whole answer, as the model wrote it. */
@Composable
private fun CopyWord(text: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(text) { mutableStateOf(false) }
    Text(
        if (copied) tr("نُسخ", "Copied") else tr("نسخ", "Copy"),
        Modifier.padding(top = 6.dp).clickable {
            clipboard.setText(AnnotatedString(text))
            copied = true
        },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelMedium,
    )
}

/** The file that goes with each question until it is taken off. */
@Composable
private fun FileChip(file: Attachment, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.padding(top = 8.dp).clip(shape).background(colors.surfaceVariant).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            file.name + if (file.long) tr(" — يقرأ النموذج أجزاء منه", " — the model reads parts of it") else "",
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge,
        )
        Text("✕", Modifier.padding(start = 12.dp).clickable(onClick = onRemove), color = colors.onSurfaceVariant)
    }
}

@Composable
private fun Talk(lines: List<Line>, thinking: Boolean, modifier: Modifier) {
    val list = rememberLazyListState()
    // A large offset stops at the end, so a long answer is followed as it grows.
    LaunchedEffect(lines.size, lines.lastOrNull()?.text) { if (lines.isNotEmpty()) list.scrollToItem(lines.lastIndex, 100_000) }
    val colors = MaterialTheme.colorScheme
    // Arabic and English lines each read in their own direction.
    val own = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
    val tail = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 22.dp)
    LazyColumn(modifier, state = list, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(lines) { index, line ->
            if (line.mine) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.widthIn(max = 560.dp).background(BubbleBrush, tail)) {
                    SelectionContainer { Text(line.text, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = Color.White, style = own) }
                }
            } else if (thinking && index == lines.lastIndex) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                AnvoMark(120.dp, state = MarkState.THINKING, prism = true)
            } else if (line.rich) Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Rich(line.text, colors.onBackground, Modifier.fillMaxWidth())
                CopyWord(line.text)
            }
            else SelectionContainer {
                Text(line.text, Modifier.fillMaxWidth().padding(horizontal = 4.dp), color = colors.onBackground, style = own)
            }
        }
    }
}
