package com.personal.assistant.desktop

import com.personal.assistant.ai.ReminderRules
import com.personal.assistant.lang.LanguageDetector
import com.personal.assistant.tasks.Recurrence
import com.personal.assistant.tasks.Task
import com.personal.assistant.tasks.TaskCommand
import com.personal.assistant.tasks.TaskRules
import com.personal.assistant.tasks.TaskStore
import com.personal.assistant.tasks.TaskSync
import java.io.File
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Reminders on the computer, read by the phone's own rules. They ring only while Anvo is open. */
class Reminders(file: File, private val clock: () -> ZonedDateTime = { ZonedDateTime.now() }) {
    private val store = TaskStore(file.also { it.absoluteFile.parentFile.mkdirs() })
    private val shape = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private var deleting = listOf<Int>()
    private val yes = setOf("نعم", "yes")

    /** The reply when [input] is about reminders, null when it is something else. */
    @Synchronized
    fun handle(input: String): String? {
        val text = input.trim()
        val asked = deleting
        deleting = emptyList()
        if (asked.isNotEmpty() && text.lowercase() in yes) {
            val gone = asked.count { store.remove(it) }
            return "حذفت $gone."
        }
        val ar = LanguageDetector.detect(text, if (Lang.english) "en" else "ar") == "ar"
        val now = clock()
        return when (val command = TaskRules.parse(text, now)) {
            is TaskCommand.Add -> add(command.title, command.at, command.everyDays, ar)
            TaskCommand.ListAll -> list(store.all(), ar)
            is TaskCommand.Delete -> askToDelete(command.query, ar)
            null -> relative(text, now, ar)
        }
    }

    /** Forgets a delete that waits for "yes". */
    fun cancel() {
        deleting = emptyList()
    }

    // The window and the phone's requests come on different threads, and both rewrite the one file.
    @Synchronized
    fun all(): List<Task> = store.all()

    /** What the phone may copy from here. */
    fun shared(): List<Task> = all().mapNotNull { TaskSync.travels(it, clock()) }

    /** Adds what the phone sent and is not here yet; returns how many. */
    @Synchronized
    fun receive(items: List<Any?>): Int {
        val now = clock()
        val sent = items.take(TaskSync.BATCH).mapNotNull { TaskSync.read(it, now) }
        return TaskSync.missing(sent, store.all()).count { store.add(it) != null }
    }

    @Synchronized
    fun remove(id: Int) {
        store.remove(id)
    }

    /** What is due: a single one is then dropped, a repeating one moved to its next time. */
    @Synchronized
    fun due(): List<Task> {
        val now = clock()
        val ready = store.all().filter { it.atMillis <= now.toInstant().toEpochMilli() }
        ready.forEach { if (!it.repeats || store.next(it, now) == null) store.remove(it.id) }
        return ready
    }

    fun time(task: Task): String = Instant.ofEpochMilli(task.atMillis).atZone(clock().zone).format(shape)

    /** "in ten minutes" and "at five", which the phone hands to its clock app. */
    private fun relative(text: String, now: ZonedDateTime, ar: Boolean): String? {
        val call = ReminderRules.match(text) ?: return null
        val title = call.args["label"] as? String ?: return null
        // Repeating days of an alarm are not kept here: better not to accept than to ring once only.
        if (call.args["days"] != null) return if (ar) "التكرار بهذه الصيغة غير مدعوم على الحاسوب." else "That repeat is not supported here."
        val seconds = (call.args["seconds"] as? Number)?.toLong()
        val at = if (seconds != null) now.plusSeconds(seconds) else {
            val hour = (call.args["hour"] as? Number)?.toInt() ?: return null
            val minute = (call.args["minute"] as? Number)?.toInt() ?: 0
            val today = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
            if (today.isAfter(now)) today else today.plusDays(1)
        }
        return add(title, at, 0, ar)
    }

    private fun add(title: String, at: ZonedDateTime, everyDays: Int, ar: Boolean): String {
        val first = at
        // "today at nine" after nine would ring at once.
        if (!first.isAfter(clock())) return if (ar) "هذا الوقت فات." else "That time has passed."
        store.add(first.toInstant().toEpochMilli(), title, everyDays)
            ?: return if (ar) "تعذر حفظ التذكير." else "Could not save the reminder."
        val repeat = when (everyDays) {
            1 -> if (ar) " (كل يوم)" else " (daily)"
            7 -> if (ar) " (كل أسبوع)" else " (weekly)"
            else -> ""
        }
        val head = if (ar) "سأذكّرك" else "I will remind you"
        return "$head ${first.format(shape)}$repeat: $title\n" +
            if (ar) "ينبّه فقط وAnvo مفتوح على الحاسوب." else "It rings only while Anvo is open here."
    }

    private fun list(tasks: List<Task>, ar: Boolean): String =
        if (tasks.isEmpty()) (if (ar) "لا تذكيرات." else "No reminders.")
        else tasks.joinToString("\n") { "${time(it)}  ${it.title}" }

    private fun askToDelete(query: String, ar: Boolean): String {
        val found = store.all().filter { query.isEmpty() || it.title.contains(query, ignoreCase = true) }
        if (found.isEmpty()) return if (ar) "لا يوجد ما يطابق." else "Nothing matches."
        deleting = found.map { it.id }
        val question = if (ar) "أحذف هذه؟ اكتب «نعم»." else "Delete these? Type \"yes\"."
        return list(found, ar) + "\n" + question
    }
}
