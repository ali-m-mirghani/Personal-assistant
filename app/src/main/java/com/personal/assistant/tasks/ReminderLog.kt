package com.personal.assistant.tasks

import com.personal.assistant.data.SafeFile
import java.io.File
import java.io.IOException

enum class LogState { OPEN, DONE, SNOOZED }

/** One reminder that fired. [doneAt] is 0 until the user says it is done. */
data class LogEntry(
    val key: String, val firedAt: Long, val state: LogState, val kind: TaskKind, val title: String,
    val doneAt: Long = 0, val phone: String = "", val body: String = ""
)

/** What fired and what was done with it (ideas 57, 59, 74). The newest [max] entries are kept. */
class ReminderLog(private val file: File, private val max: Int = 500) {
    fun all(): List<LogEntry> = try {
        if (!file.exists()) emptyList() else file.readLines(Charsets.UTF_8).mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 8) return@mapNotNull null
            LogEntry(
                p[0], p[1].toLongOrNull() ?: return@mapNotNull null,
                LogState.values().firstOrNull { it.name == p[2] } ?: return@mapNotNull null,
                TaskKind.values().firstOrNull { it.name == p[3] } ?: TaskKind.REMINDER,
                Field.unescape(p[4]), p[5].toLongOrNull() ?: 0, Field.unescape(p[6]), Field.unescape(p[7])
            )
        }
    } catch (e: IOException) {
        emptyList()
    }

    fun find(key: String) = all().firstOrNull { it.key == key }

    fun fired(task: Task, now: Long): LogEntry {
        val key = "${task.id}@${task.atMillis}"
        find(key)?.let { return it }
        val entry = LogEntry(key, now, LogState.OPEN, task.kind, task.title, 0, task.phone, task.body)
        save(all() + entry)
        return entry
    }

    /** False when the entry is unknown or was already answered. */
    fun answer(key: String, state: LogState, now: Long): Boolean {
        val entries = all()
        if (entries.none { it.key == key && it.state == LogState.OPEN }) return false
        return save(entries.map { if (it.key == key) it.copy(state = state, doneAt = now) else it })
    }

    private fun save(entries: List<LogEntry>): Boolean = try {
        SafeFile.write(file, entries.takeLast(max).joinToString("") {
            listOf(
                it.key, it.firedAt, it.state.name, it.kind.name, Field.escape(it.title), it.doneAt,
                Field.escape(it.phone), Field.escape(it.body)
            ).joinToString("\t") + "\n"
        })
        true
    } catch (e: IOException) {
        false
    }
}
