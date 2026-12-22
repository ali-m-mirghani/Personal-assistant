package com.personal.assistant.ui

import com.personal.assistant.actions.IsoTime
import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.features.Features
import com.personal.assistant.features.Outcome
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.ai.ToolRouter
import com.personal.assistant.ai.ToolSchemas
import com.personal.assistant.ai.ToolValidation
import com.personal.assistant.lang.TextNormalizer
import com.personal.assistant.memory.MemoryCommand
import com.personal.assistant.memory.MemoryRules
import com.personal.assistant.memory.NoteRules
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.notify.NotificationCommand
import com.personal.assistant.notify.NotificationFormatter
import com.personal.assistant.notify.NotificationItem
import com.personal.assistant.notify.NotificationRules
import com.personal.assistant.notify.NotificationSource
import com.personal.assistant.tasks.Task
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
    private val features: Features? = null
) {
    sealed interface Step {
        data class Answer(val body: MessageBody) : Step
        data class Confirm(val card: PendingAction.ConfirmLocal) : Step
    }

    private val router = ToolRouter(ToolSchemas.all + LocalToolSchemas.all)

    /** Tools of the model that run here rather than on the phone's apps. */
    fun handles(name: String): Boolean = name in setOf("schedule_task", "read_notifications", "remember_fact")

    /** Null when [text] is not one of the fixed phrases. Nothing sensitive happens here. */
    fun plan(text: String): Step? =
        planTask(text) ?: planNotification(text) ?: planFeature(text) ?: planMemory(text)

    private fun planFeature(text: String): Step? = when (val o = features?.plan(text)) {
        is Outcome.Say -> Step.Answer(MessageBody.Local(o.text))
        is Outcome.Ask -> propose(o.call, o.detail)
        null -> null
    }

    /** Text shared from another app: kept as a note after the card, never treated as a command. */
    fun shared(text: String): Step =
        propose(ToolCall("save_shared", mapOf("text" to text.take(2000))), text.take(2000))

    private fun planTask(text: String): Step? {
        val store = tasks ?: return null
        return when (val c = TaskRules.parse(text, clock()) ?: return null) {
            is TaskCommand.Add -> {
                val args = mapOf("title" to c.title, "start_iso" to c.at.toLocalDateTime().toString())
                if (c.everyDays == 0) propose(ToolCall("schedule_task", args))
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
            val key = NoteRules.parseQuestion(text) ?: return null
            val value = book.nameOf(key) ?: store.nameOf(key) ?: return null
            return Step.Answer(MessageBody.FactAnswer(key, value))
        }
        return when (command) {
            is MemoryCommand.Remember -> Step.Answer(
                if (store.remember(command.alias, command.name)) MessageBody.Remembered(command.alias, command.name)
                else MessageBody.UnexpectedError
            )
            is MemoryCommand.Forget -> {
                val value = store.nameOf(command.alias) ?: notes?.nameOf(command.alias)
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
                val a = memory?.forget(alias) == true
                val b = notes?.forget(alias) == true
                MessageBody.Forgotten(alias, a || b)
            }
            "remember_fact" -> saveFact(arg("key"), arg("value"))
            "schedule_task" -> schedule(arg("title"), arg("start_iso"))
            "schedule_repeating" -> schedule(arg("title"), arg("start_iso"), arg("every").toIntOrNull() ?: 1)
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
            else -> features?.run(call)?.let { MessageBody.Local(it) } ?: MessageBody.UnexpectedError
        }
    }

    private fun saveFact(key: String, value: String): MessageBody {
        val book = notes ?: return MessageBody.UnexpectedError
        val clean = Regex("[\t\r\n]+")
        return if (book.remember(key.replace(clean, " "), value.replace(clean, " "))) MessageBody.FactSaved(key, value)
        else MessageBody.UnexpectedError
    }

    private fun schedule(title: String, iso: String, everyDays: Int = 0): MessageBody {
        val store = tasks ?: return MessageBody.UnexpectedError
        val alarm = scheduler ?: return MessageBody.UnexpectedError
        val at = IsoTime.parse(iso) ?: return MessageBody.InvalidTime
        if (at <= clock().toInstant().toEpochMilli()) return MessageBody.InvalidTime
        val task = store.add(at, title, everyDays) ?: return MessageBody.UnexpectedError
        alarm.schedule(task)
        val allowed = alarm.canNotify()
        if (!allowed) alarm.openNotificationSettings()
        return MessageBody.TaskScheduled(line(task), allowed)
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

    private fun line(task: Task): String = task.title + (if (task.everyDays > 0) " ↻" else "") + " — " +
        Instant.ofEpochMilli(task.atMillis).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
}
