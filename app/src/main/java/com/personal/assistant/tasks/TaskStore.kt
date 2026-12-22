package com.personal.assistant.tasks

import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZonedDateTime

/** [everyDays]: 0 once, 1 daily, 7 weekly. */
data class Task(val id: Int, val atMillis: Long, val title: String, val everyDays: Int = 0)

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
            if (p.size >= 3 && id != null && at != null) Task(id, at, p[2], p.getOrNull(3)?.toIntOrNull() ?: 0) else null
        }.sortedBy { it.atMillis }
    } catch (e: IOException) {
        emptyList()
    }

    /** Null when the list is full or cannot be written. */
    fun add(atMillis: Long, title: String, everyDays: Int = 0): Task? {
        val tasks = all()
        if (tasks.size >= maxTasks) return null
        val task = Task((tasks.maxOfOrNull { it.id } ?: 0) + 1, atMillis, title.replace(Regex("[\t\r\n]+"), " "), everyDays)
        return if (save(tasks + task)) task else null
    }

    /** Moves a repeating task to its next time after [now]. */
    fun next(task: Task, now: ZonedDateTime): Task? {
        var at = Instant.ofEpochMilli(task.atMillis).atZone(now.zone)
        if (task.everyDays <= 0) return null
        while (!at.isAfter(now)) at = at.plusDays(task.everyDays.toLong())
        val moved = task.copy(atMillis = at.toInstant().toEpochMilli())
        return if (save(all().filter { it.id != task.id } + moved)) moved else null
    }

    fun remove(id: Int): Boolean = save(all().filter { it.id != id })

    private fun save(tasks: List<Task>): Boolean = try {
        file.writeText(tasks.joinToString("") { "${it.id}\t${it.atMillis}\t${it.title}\t${it.everyDays}\n" }, Charsets.UTF_8)
        true
    } catch (e: IOException) {
        false
    }
}
