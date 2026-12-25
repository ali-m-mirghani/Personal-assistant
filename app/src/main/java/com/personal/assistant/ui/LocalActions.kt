package com.personal.assistant.ui

import com.personal.assistant.lang.Marks
import com.personal.assistant.contacts.People
import com.personal.assistant.actions.IsoTime
import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.features.Features
import com.personal.assistant.features.Outcome
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.ai.ToolRouter
import com.personal.assistant.ai.ToolSchemas
import com.personal.assistant.ai.ToolValidation
import com.personal.assistant.lang.TextNormalizer
import com.personal.assistant.learning.LearningDesk
import com.personal.assistant.memory.MemoryCommand
import com.personal.assistant.memory.MemoryDesk
import com.personal.assistant.memory.MemoryRules
import com.personal.assistant.memory.NoteRules
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.notify.NotificationCommand
import com.personal.assistant.notify.NotificationFormatter
import com.personal.assistant.notify.NotificationItem
import com.personal.assistant.notify.NotificationRules
import com.personal.assistant.notify.NotificationSource
import com.personal.assistant.tasks.Task
import com.personal.assistant.tasks.TaskKind
import com.personal.assistant.tasks.Recurrence
import com.personal.assistant.tasks.SmartCommand
import com.personal.assistant.tasks.SmartReminders
import com.personal.assistant.tasks.TaskCommand
import com.personal.assistant.tasks.TaskRules
import com.personal.assistant.tasks.TaskScheduler
import com.personal.assistant.tasks.TaskStore
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Memory, tasks and notifications: ToolRouter first, then a card for everything sensitive. */
class LocalActions(
    private val memory: PersonalMemory?,
    private val notifications: NotificationSource?,
    private val notes: PersonalMemory? = null,
    private val tasks: TaskStore? = null,
    private val scheduler: TaskScheduler? = null,
    private val clock: () -> ZonedDateTime = { ZonedDateTime.now() },
    private val features: Features? = null,
    /** A private chat writes nothing to memory. */
    private val privateChat: Boolean = false,
    private val people: People? = null,
    /** Told how to take back something that was just added. */
    private val onUndo: (() -> Unit) -> Unit = {},
    private val desk: MemoryDesk? = null,
    /** False while memory is paused or off for this chat: nothing saved is used. */
    private val recall: Boolean = true,
    private val learning: LearningDesk? = null
) {
    sealed interface Step {
        data class Answer(val body: MessageBody) : Step
        data class Confirm(val card: PendingAction.ConfirmLocal) : Step
        /** A scheduled WhatsApp message: the contact is still to be found and previewed. */
        data class Schedule(val recipient: String, val body: String, val at: Long) : Step
    }

    private val router = ToolRouter(ToolSchemas.all + LocalToolSchemas.all)

    /** Tools of the model that run here rather than on the phone's apps. */
    fun handles(name: String): Boolean = name in setOf("schedule_task", "read_notifications", "remember_fact")

    /** Null when [text] is not one of the fixed phrases. Nothing sensitive happens here. */
    fun plan(text: String): Step? =
        planDesk(text) ?: planLearning(text) ?: planTask(text) ?: planNotification(text) ?: planFeature(text) ?: planMemory(text)

    private fun planDesk(text: String): Step? = when (val o = desk?.plan(text)) {
        is Outcome.Say -> Step.Answer(if (o.personal) MessageBody.Personal(o.text) else MessageBody.Local(o.text))
        is Outcome.Ask -> propose(o.call, o.detail)
        null -> null
    }

    private fun planLearning(text: String): Step? = when (val o = learning?.plan(text)) {
        is Outcome.Say -> Step.Answer(if (o.personal) MessageBody.Personal(o.text) else MessageBody.Local(o.text))
        is Outcome.Ask -> propose(o.call, o.detail)
        null -> null
    }

    private fun planFeature(text: String): Step? = when (val o = features?.plan(text, privateChat).also { offerFeatureUndo() }) {
        is Outcome.Say -> Step.Answer(if (o.personal) MessageBody.Personal(o.text) else MessageBody.Local(o.text))
        is Outcome.Ask -> propose(o.call, o.detail)
        null -> null
    }

    /** Text shared from another app: kept as a note after the card, never treated as a command. */
    fun shared(text: String): Step =
        propose(ToolCall("save_shared", mapOf("text" to text.take(2000))), text.take(2000))

    private fun planTask(text: String): Step? {
        val store = tasks ?: return null
        when (val s = SmartReminders.parse(text, clock())) {
            is SmartCommand.Message -> return Step.Schedule(s.recipient, s.body, s.at.toInstant().toEpochMilli())
            is SmartCommand.Add -> return planSmart(s, text)
            null -> Unit
        }
        return when (val c = TaskRules.parse(text, clock()) ?: return null) {
            is TaskCommand.Add -> {
                val args = mapOf("title" to c.title, "start_iso" to c.at.toLocalDateTime().toString())
                if (SmartReminders.kindOf(c.title, c.everyDays > 0) == TaskKind.MEDICINE) {
                    planSmart(SmartCommand.Add(Task(0, 0, c.title, c.everyDays, TaskKind.MEDICINE), c.at), text)
                } else if (c.everyDays == 0) propose(ToolCall("schedule_task", args))
                else propose(
                    ToolCall("schedule_repeating", args + ("every" to c.everyDays.toString())),
                    "${c.title}\n${c.at.toLocalDateTime()} ↻ ${c.everyDays}d"
                )
            }
            TaskCommand.ListAll -> Step.Answer(MessageBody.TaskList(store.all().map { line(it) }))
            is TaskCommand.Delete -> {
                val found = matching(store, c.query)
                if (found.isEmpty()) Step.Answer(MessageBody.TasksDeleted(0))
                else propose(
                    ToolCall(LocalToolSchemas.DELETE_TASKS, if (c.query.isEmpty()) emptyMap() else mapOf("query" to c.query)),
                    found.joinToString("\n") { line(it) }
                )
            }
        }
    }

    private fun planSmart(s: SmartCommand.Add, text: String): Step {
        val ar = text.any { it in '\u0600'..'\u06FF' }
        var task = s.draft
        val now = clock()
        val at = if (task.prayer < 0) s.at!!.toInstant().toEpochMilli() else {
            val city = features?.savedCity() ?: return Step.Answer(MessageBody.Local(
                if (ar) "حدد مدينتك أولاً، مثلاً: مدينتي الخرطوم" else "Set your city first, e.g. my city is Khartoum"
            ))
            val times = Recurrence.prayerTimes(city, features?.savedMethod() ?: city.method)
            val from = if (s.day == 0) now else now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            Recurrence.prayer(task.prayer, task.offset, times, from)
                ?: return Step.Answer(MessageBody.InvalidTime)
        }
        task = task.copy(atMillis = at)
        val every = when {
            task.monthDay > 0 -> if (ar) "كل شهر يوم ${task.monthDay} (آخر الشهر إن كان أقصر)"
                else "monthly on day ${task.monthDay} (last day if the month is shorter)"
            task.everyDays == 1 -> if (ar) "كل يوم" else "daily"
            task.everyDays == 7 -> if (ar) "كل أسبوع" else "weekly"
            else -> ""
        }
        val args = mapOf(
            "title" to task.title, "at" to at.toString(), "every" to task.everyDays.toString(), "kind" to task.kind.name,
            "month_day" to task.monthDay.toString(), "prayer" to task.prayer.toString(), "offset" to task.offset.toString()
        )
        return propose(ToolCall(LocalToolSchemas.SCHEDULE_SMART, args), listOf(task.title, stamp(at), every)
            .filter { it.isNotEmpty() }.joinToString("\n"))
    }

    /** Only after the message card was confirmed. */
    fun scheduleMessage(recipient: String, phone: String, body: String, at: Long, ar: Boolean): MessageBody {
        val title = (if (ar) "رسالة إلى " else "Message to ") + recipient
        return add(Task(0, at, title, kind = TaskKind.MESSAGE, phone = phone, body = body))
    }

    private fun add(draft: Task): MessageBody {
        val store = tasks ?: return MessageBody.UnexpectedError
        val alarm = scheduler ?: return MessageBody.UnexpectedError
        if (draft.atMillis <= clock().toInstant().toEpochMilli()) return MessageBody.InvalidTime
        val task = store.add(draft) ?: return MessageBody.UnexpectedError
        alarm.schedule(task)
        onUndo { alarm.cancel(task); store.remove(task.id) }
        val allowed = alarm.canNotify()
        if (!allowed) alarm.openNotificationSettings()
        return MessageBody.TaskScheduled(line(task), allowed)
    }

    private fun planNotification(text: String): Step? {
        val source = notifications ?: return null
        return when (val c = NotificationRules.parse(text) ?: return null) {
            is NotificationCommand.Read -> propose(
                ToolCall("read_notifications", mapOf("mode" to "list") +
                    if (c.app.isEmpty()) emptyMap() else mapOf("app_name" to c.app))
            )
            NotificationCommand.Summary -> propose(ToolCall("read_notifications", mapOf("mode" to "summary")))
            NotificationCommand.Clear -> propose(ToolCall(LocalToolSchemas.CLEAR_NOTIFICATIONS, emptyMap()))
            is NotificationCommand.Reply -> {
                val items = current(source) ?: return Step.Answer(accessProblem(source))
                val wanted = TextNormalizer.normalize(c.to)
                val target = items.filter { it.canReply }.sortedByDescending { it.time }
                    .firstOrNull { TextNormalizer.normalize(it.title).contains(wanted) }
                    ?: return Step.Answer(MessageBody.ReplyFailed)
                propose(
                    ToolCall(LocalToolSchemas.REPLY, mapOf("key" to target.key, "text" to c.text)),
                    "${target.app} — ${target.title}\n${c.text}"
                )
            }
        }
    }

    private fun planMemory(text: String): Step? {
        val store = memory ?: return null
        val command = MemoryRules.parse(text)
        if (command == null) {
            val book = notes ?: return null
            NoteRules.parseSave(text)?.let { (key, value) -> return Step.Answer(saveFact(key, value)) }
            if (!recall) return null
            val key = NoteRules.parseQuestion(text) ?: return null
            val value = book.nameOf(key) ?: store.nameOf(key) ?: return null
            return Step.Answer(MessageBody.FactAnswer(key, value))
        }
        return when (command) {
            is MemoryCommand.Remember -> Step.Answer(remember(store, command.alias, command.name))
            is MemoryCommand.Forget -> {
                val value = store.nameOf(command.alias) ?: notes?.nameOf(command.alias)
                    ?: people?.chosen(command.alias)
                    ?: return Step.Answer(MessageBody.Forgotten(command.alias, false))
                propose(ToolCall(LocalToolSchemas.FORGET, mapOf("alias" to command.alias)), "${command.alias}: $value")
            }
            MemoryCommand.ListAll -> Step.Answer(
                MessageBody.MemoryList((store.all() + notes?.all().orEmpty()).map { "${it.alias}: ${it.name}" })
            )
        }
    }

    /** The card for a validated call. */
    fun propose(call: ToolCall, detail: String = ""): Step {
        val valid = router.validate(call) as? ToolValidation.Valid ?: return Step.Answer(MessageBody.NotUnderstood)
        val shown = detail.ifEmpty { valid.call.args.values.joinToString("\n") { it.toString() } }
        return Step.Confirm(PendingAction.ConfirmLocal(valid.call, shown))
    }

    /** Only for a call whose card the user confirmed. */
    fun run(call: ToolCall): MessageBody {
        fun arg(name: String) = call.args[name] as? String ?: ""
        return when (call.name) {
            LocalToolSchemas.FORGET -> {
                val alias = arg("alias")
                // A choice may be kept under the name the word stands for.
                memory?.nameOf(alias)?.let { people?.forget(it) }
                val a = memory?.forget(alias) == true
                val b = notes?.forget(alias) == true
                val c = people?.forget(alias) == true
                MessageBody.Forgotten(alias, a || b || c)
            }
            "remember_fact" -> saveFact(arg("key"), arg("value"))
            "schedule_task" -> schedule(arg("title"), arg("start_iso"))
            "schedule_repeating" -> schedule(arg("title"), arg("start_iso"), arg("every").toIntOrNull() ?: 1)
            LocalToolSchemas.SCHEDULE_SMART -> {
                fun number(name: String, or: Int) = arg(name).toIntOrNull() ?: or
                add(Task(
                    0, arg("at").toLongOrNull() ?: return MessageBody.InvalidTime, arg("title"), number("every", 0),
                    TaskKind.values().firstOrNull { it.name == arg("kind") } ?: TaskKind.REMINDER,
                    number("month_day", 0), number("prayer", -1), number("offset", 0)
                ))
            }
            LocalToolSchemas.DELETE_TASKS -> {
                val store = tasks ?: return MessageBody.UnexpectedError
                val found = matching(store, arg("query"))
                MessageBody.TasksDeleted(found.count { scheduler?.cancel(it); store.remove(it.id) })
            }
            "read_notifications" -> read(arg("mode"), arg("app_name"))
            LocalToolSchemas.CLEAR_NOTIFICATIONS -> {
                val source = notifications ?: return MessageBody.UnexpectedError
                if (!source.hasAccess()) accessProblem(source)
                else if (source.clear()) MessageBody.NotificationsCleared
                else MessageBody.NotificationsNotReady
            }
            LocalToolSchemas.REPLY ->
                if (notifications?.reply(arg("key"), arg("text")) == true) MessageBody.ReplySent
                else MessageBody.ReplyFailed
            LocalToolSchemas.FORGET_ABOUT, LocalToolSchemas.IMPORT_MEMORY,
            LocalToolSchemas.CLEAR_MEMORY, LocalToolSchemas.CLEAR_SENSITIVE ->
                MessageBody.Local(if (desk?.run(call) == true) Marks.done else Marks.failed)
            LocalToolSchemas.LEARN_PHRASE, LocalToolSchemas.CLEAR_LEARNED,
            LocalToolSchemas.EXPORT_MISSED, LocalToolSchemas.SHARE_CRASH ->
                MessageBody.Local(if (learning?.run(call) == true) Marks.done else Marks.failed)
            else -> features?.run(call).also { offerFeatureUndo() }?.let { MessageBody.Local(it) }
                ?: MessageBody.UnexpectedError
        }
    }

    private fun saveFact(key: String, value: String): MessageBody {
        val book = notes ?: return MessageBody.UnexpectedError
        if (privateChat) return MessageBody.PrivateNotSaved
        refused("$key $value")?.let { return it }
        val clean = Regex("[\t\r\n]+")
        val alias = key.replace(clean, " ")
        val before = book.nameOf(alias)
        if (!book.remember(alias, value.replace(clean, " "))) return MessageBody.UnexpectedError
        onUndo { restore(book, alias, before) }
        return MessageBody.FactSaved(key, value)
    }

    private fun remember(store: PersonalMemory, alias: String, name: String): MessageBody {
        if (privateChat) return MessageBody.PrivateNotSaved
        refused("$alias $name")?.let { return it }
        val before = store.nameOf(alias)
        if (!store.remember(alias, name)) return MessageBody.UnexpectedError
        onUndo { restore(store, alias, before) }
        return MessageBody.Remembered(alias, name)
    }

    private fun refused(text: String): MessageBody? =
        desk?.refusal(text, text.any { it in '\u0600'..'\u06FF' })?.let { MessageBody.Local(it) }

    private fun restore(store: PersonalMemory, alias: String, before: String?) {
        if (before == null) store.forget(alias) else store.remember(alias, before)
    }

    private fun offerFeatureUndo() {
        features?.takeUndo()?.let(onUndo)
    }

    private fun schedule(title: String, iso: String, everyDays: Int = 0): MessageBody {
        val at = IsoTime.parse(iso) ?: return MessageBody.InvalidTime
        return add(Task(0, at, title, everyDays))
    }

    private fun read(mode: String, app: String): MessageBody {
        val source = notifications ?: return MessageBody.UnexpectedError
        val items = current(source) ?: return accessProblem(source)
        val wanted = NotificationFormatter.ofApp(items, app)
        return MessageBody.NotificationList(
            if (mode == "summary") NotificationFormatter.summary(wanted) else NotificationFormatter.lines(wanted)
        )
    }

    private fun current(source: NotificationSource): List<NotificationItem>? =
        if (source.hasAccess()) source.current() else null

    private fun accessProblem(source: NotificationSource): MessageBody {
        if (source.hasAccess()) return MessageBody.NotificationsNotReady
        source.openAccessSettings()
        return MessageBody.NotificationsNoAccess
    }

    private fun matching(store: TaskStore, query: String): List<Task> {
        val q = TextNormalizer.normalize(query)
        return store.all().filter { q.isEmpty() || TextNormalizer.normalize(it.title).contains(q) }
    }

    private fun line(task: Task): String = task.title + (if (task.repeats) " ↻" else "") + " — " +
        stamp(task.atMillis)

    private fun stamp(at: Long): String = Instant.ofEpochMilli(at).atZone(clock().zone)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
}
