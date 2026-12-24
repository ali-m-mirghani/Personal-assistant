package com.personal.assistant.features

import com.personal.assistant.lang.TextNormalizer
import com.personal.assistant.ai.TimeRules
import java.time.Instant
import java.time.ZonedDateTime

data class CalendarItem(val id: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean, val recurring: Boolean)

interface CalendarEditor {
    fun hasRead(): Boolean
    fun hasWrite(): Boolean
    fun find(fromMillis: Long, toMillis: Long): List<CalendarItem>
    fun delete(id: Long): Boolean
    fun move(id: Long, begin: Long, end: Long): Boolean
}

/** Idea 95: delete or move one upcoming event, always behind a card. */
class CalendarEdit(private val calendar: CalendarEditor, private val clock: () -> ZonedDateTime = { ZonedDateTime.now() }) {
    sealed interface Command {
        data class Say(val text: String) : Command
        /** [begin] is null for a delete. */
        data class Ask(val item: CalendarItem, val begin: Long?) : Command
    }

    fun plan(text: String): Command? {
        val t = text.trim().trimEnd('.', '!', '؟', '?')
        val move = moveRx.matchEntire(t)
        val match = move ?: deleteRx.matchEntire(t) ?: return null
        val ar = t.any { it in '\u0600'..'\u06FF' }
        fun say(a: String, e: String) = Command.Say(if (ar) a else e)
        if (!calendar.hasRead()) return say("فعّل إذن التقويم من صفحة الأذونات.", "Allow calendar access first.")
        val now = clock()
        val query = TextNormalizer.normalize(match.groupValues[1])
        val found = calendar.find(now.toInstant().toEpochMilli(), now.plusDays(90).toInstant().toEpochMilli())
            .filter { TextNormalizer.normalize(it.title).contains(query) }
            .distinctBy { it.id }
        if (found.isEmpty()) return say("لا يوجد موعد قادم بهذا الاسم.", "No upcoming event by that name.")
        if (found.size > 1) {
            val names = found.take(5).joinToString("\n") { "• " + it.title }
            return say("أكثر من موعد يطابق، اكتب الاسم أدق:\n$names", "Several events match, be more exact:\n$names")
        }
        val item = found[0]
        if (item.recurring) return say("الموعد متكرر، عدّله من تطبيق التقويم.", "That event repeats; edit it in the calendar app.")
        if (move == null) return Command.Ask(item, null)
        if (item.allDay) return say("موعد يوم كامل، عدّله من تطبيق التقويم.", "That is an all-day event; edit it in the calendar app.")
        val time = TimeRules.parseClock(move.groupValues[3].trim())
            ?: return say("لم أفهم الوقت.", "I did not get the time.")
        val old = Instant.ofEpochMilli(item.begin).atZone(now.zone)
        val day = when (TextNormalizer.normalize(move.groupValues[2])) {
            "" -> old
            "today", TextNormalizer.normalize("اليوم") -> now
            "tomorrow", TextNormalizer.normalize("غدا") -> now.plusDays(1)
            else -> now.plusDays(2)
        }
        val at = day.withHour(time.first).withMinute(time.second).withSecond(0).withNano(0)
        if (!at.isAfter(now)) return say("هذا الوقت مضى.", "That time has passed.")
        return Command.Ask(item, at.toInstant().toEpochMilli())
    }

    private companion object {
        val deleteRx = Regex("^(?:احذف موعد|الغ موعد|ألغ موعد|delete event|cancel event)\\s+(.+)$", RegexOption.IGNORE_CASE)
        val moveRx = Regex(
            "^(?:انقل موعد|أجل موعد|أجّل موعد|move event)\\s+(.+?)\\s+(?:إلى|الى|to)\\s+" +
                "(?:(اليوم|غدا|غداً|بعد غد|today|tomorrow|day after tomorrow)\\s+)?(?:الساعة\\s+|at\\s+)?(.+)$",
            RegexOption.IGNORE_CASE
        )
    }
}
