package com.personal.assistant.tasks

import com.personal.assistant.data.SafeFile
import java.io.File
import java.io.IOException
import java.time.ZonedDateTime

enum class TaskKind { REMINDER, MEDICINE, FOLLOWUP, MESSAGE }

/**
 * [everyDays]: 0 once, 1 daily, 7 weekly. [monthDay]: day of every month, then [offset] is the minute of the day.
 * [prayer]: index in Prayer.times or -1, then [offset] is minutes from it. [phone] and [body]: a scheduled message.
 */
data class Task(
    val id: Int, val atMillis: Long, val title: String, val everyDays: Int = 0,
    val kind: TaskKind = TaskKind.REMINDER, val monthDay: Int = 0, val prayer: Int = -1, val offset: Int = 0,
    val phone: String = "", val body: String = ""
) {
    val repeats get() = everyDays > 0 || monthDay > 0
}

/** Tabs and line breaks inside a stored field. */
object Field {
    fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "")
    fun unescape(s: String) = Regex("""\\(.)""").replace(s) {
        when (it.groupValues[1]) { "t" -> "\t"; "n" -> "\n"; else -> it.groupValues[1] }
    }
}

/** Android side of scheduled tasks: the alarm that fires and the permission to show it. */
interface TaskScheduler {
    fun schedule(task: Task)
    fun cancel(task: Task)
    fun canNotify(): Boolean
    fun openNotificationSettings()
}

/** Tasks in the app's private storage, one per line. */
class TaskStore(private val file: File, private val maxTasks: Int = 100) {
    fun all(): List<Task> = try {
        if (!file.exists()) emptyList() else file.readLines(Charsets.UTF_8).mapNotNull { line ->
            val p = line.split('\t')
            val id = p.getOrNull(0)?.toIntOrNull()
            val at = p.getOrNull(1)?.toLongOrNull()
            fun number(i: Int, or: Int) = p.getOrNull(i)?.toIntOrNull() ?: or
            if (p.size >= 3 && id != null && at != null) Task(
                id, at, p[2], number(3, 0), TaskKind.values().firstOrNull { it.name == p.getOrNull(4) } ?: TaskKind.REMINDER,
                number(5, 0), number(6, -1), number(7, 0),
                Field.unescape(p.getOrElse(8) { "" }), Field.unescape(p.getOrElse(9) { "" })
            ) else null
        }.sortedBy { it.atMillis }
    } catch (e: IOException) {
        emptyList()
    }

    /** Null when the list is full or cannot be written. */
    fun add(atMillis: Long, title: String, everyDays: Int = 0): Task? = add(Task(0, atMillis, title, everyDays))

    /** Stores [draft] under a new id. */
    fun add(draft: Task): Task? {
        val tasks = all()
        if (tasks.size >= maxTasks) return null
        val task = draft.copy(
            id = (tasks.maxOfOrNull { it.id } ?: 0) + 1, title = draft.title.replace(Regex("[\t\r\n]+"), " ")
        )
        return if (save(tasks + task)) task else null
    }

    fun update(task: Task): Boolean = save(all().filter { it.id != task.id } + task)

    /** Moves a repeating task to its next time after [now]. */
    fun next(task: Task, now: ZonedDateTime, times: Recurrence.PrayerTimes? = null): Task? {
        val moved = task.copy(atMillis = Recurrence.next(task, now, times) ?: return null)
        return if (update(moved)) moved else null
    }

    fun remove(id: Int): Boolean = save(all().filter { it.id != id })

    private fun line(t: Task): String {
        val old = "${t.id}\t${t.atMillis}\t${t.title}\t${t.everyDays}"
        // A plain reminder keeps the old four fields.
        if (t == Task(t.id, t.atMillis, t.title, t.everyDays)) return old + "\n"
        return "$old\t${t.kind.name}\t${t.monthDay}\t${t.prayer}\t${t.offset}\t${Field.escape(t.phone)}\t${Field.escape(t.body)}\n"
    }

    private fun save(tasks: List<Task>): Boolean = try {
        SafeFile.write(file, tasks.joinToString("") { line(it) })
        true
    } catch (e: IOException) {
        false
    }
}
