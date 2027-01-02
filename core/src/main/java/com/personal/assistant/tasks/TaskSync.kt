package com.personal.assistant.tasks

import java.time.ZonedDateTime

/**
 * Plain reminders copied between the phone and the computer. Only additions travel, never deletions.
 * Medicines, follow-ups, scheduled messages and prayer reminders stay where they were made.
 */
object TaskSync {
    /** Longest title that travels, and how many go in one request (the computer reads a small body). */
    const val TITLE = 200
    const val BATCH = 10
    private const val DAY = 86_400_000L
    private const val FAR = 3_660 * DAY

    /** [task] as it may travel: a repeating one moved to its next time, null for what stays. */
    fun travels(task: Task, now: ZonedDateTime): Task? {
        if (task.kind != TaskKind.REMINDER || task.prayer >= 0) return null
        if (task.title.isBlank() || task.title.length > TITLE) return null
        if (task.atMillis > now.toInstant().toEpochMilli()) return task
        return task.copy(atMillis = Recurrence.next(task, now) ?: return null)
    }

    fun wire(task: Task): Map<String, Any> = mapOf(
        "at" to task.atMillis, "title" to task.title, "every" to task.everyDays,
        "day" to task.monthDay, "offset" to task.offset,
    )

    /** One item as received, or null when it is not a reminder this side would have made. */
    fun read(item: Any?, now: ZonedDateTime): Task? {
        val map = item as? Map<*, *> ?: return null
        fun number(key: String) = (map[key] as? Number)?.toLong()
        val at = number("at") ?: return null
        val title = (map["title"] as? String)?.replace(Regex("[\t\r\n]+"), " ")?.trim() ?: return null
        val every = number("every") ?: 0
        val day = number("day") ?: 0
        val offset = number("offset") ?: 0
        if (at <= 0 || at > now.toInstant().toEpochMilli() + FAR) return null
        if (every !in 0L..366L || day !in 0L..31L || offset !in 0L..1439L) return null
        return travels(Task(0, at, title, every.toInt(), monthDay = day.toInt(), offset = offset.toInt()), now)
    }

    fun same(a: Task, b: Task): Boolean = a.title.trim() == b.title.trim() && a.everyDays == b.everyDays &&
        a.monthDay == b.monthDay && when {
            a.monthDay > 0 -> a.offset == b.offset
            // Any two times of one repeating reminder are whole periods apart.
            a.everyDays > 0 -> Math.floorMod(a.atMillis - b.atMillis, a.everyDays * DAY) / 60_000 == 0L
            else -> a.atMillis / 60_000 == b.atMillis / 60_000
        }

    /** What [theirs] holds that [mine] does not. */
    fun missing(theirs: List<Task>, mine: List<Task>): List<Task> =
        theirs.fold(emptyList()) { out, task -> if ((mine + out).any { same(it, task) }) out else out + task }
}
