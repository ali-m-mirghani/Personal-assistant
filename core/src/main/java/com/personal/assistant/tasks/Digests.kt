package com.personal.assistant.tasks

import java.time.DayOfWeek
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

enum class Digest { MORNING, WEEKLY, MONTHLY }

/** The texts and times of the missed list and the summaries (ideas 4, 57, 59, 74). Pure. */
object Digests {
    /** An unanswered reminder counts as missed after this long. */
    const val GRACE = 60 * 60_000L
    private const val WEEKLY_MINUTE = 18 * 60
    private const val MONTHLY_MINUTE = 10 * 60

    /** Morning: daily. Weekly: Friday evening. Monthly: the 1st. A time inside quiet hours waits for their end. */
    fun nextTime(
        kind: Digest, after: ZonedDateTime, morningMinute: Int, quiet: (Int) -> Boolean = { false }, quietTo: Int = 7
    ): ZonedDateTime {
        val minute = when (kind) {
            Digest.MORNING -> morningMinute
            Digest.WEEKLY -> WEEKLY_MINUTE
            Digest.MONTHLY -> MONTHLY_MINUTE
        }
        var date = after.toLocalDate().minusDays(1)
        while (true) {
            val fits = when (kind) {
                Digest.MORNING -> true
                Digest.WEEKLY -> date.dayOfWeek == DayOfWeek.FRIDAY
                Digest.MONTHLY -> date.dayOfMonth == 1
            }
            if (fits) {
                var at = date.atTime(minute / 60, minute % 60).atZone(after.zone)
                if (quiet(at.hour)) {
                    var end = at.toLocalDate().atTime(quietTo, 0).atZone(after.zone)
                    if (!end.isAfter(at)) end = at.toLocalDate().plusDays(1).atTime(quietTo, 0).atZone(after.zone)
                    at = end
                }
                if (at.isAfter(after)) return at
            }
            date = date.plusDays(1)
        }
    }

    private fun stamp(millis: Long, zone: ZoneId): String {
        val t = Instant.ofEpochMilli(millis).atZone(zone)
        return "%d-%02d %02d:%02d".format(java.util.Locale.US, t.monthValue, t.dayOfMonth, t.hour, t.minute)
    }

    fun missed(entries: List<LogEntry>, now: ZonedDateTime, ar: Boolean): String {
        val from = now.minusDays(7).toInstant().toEpochMilli()
        val to = now.toInstant().toEpochMilli() - GRACE
        val found = entries.filter { it.state == LogState.OPEN && it.firedAt in from..to }.takeLast(20)
        if (found.isEmpty()) return if (ar) "لم يفتك شيء في آخر 7 أيام." else "Nothing missed in the last 7 days."
        return (listOf(if (ar) "بلا تأكيد في آخر 7 أيام:" else "Not confirmed in the last 7 days:") +
            found.map { "• ${it.title} — ${stamp(it.firedAt, now.zone)}" }).joinToString("\n")
    }

    /** [rows] are the lines of expenses.txt. */
    private fun spent(rows: List<String>, from: Long, to: Long): String {
        var sum = java.math.BigDecimal.ZERO
        for (row in rows) {
            val p = row.split('\t')
            val at = p.getOrNull(0)?.toLongOrNull() ?: continue
            if (at in from until to) sum += p.getOrNull(1)?.toBigDecimalOrNull() ?: continue
        }
        return if (sum.signum() == 0) "0" else sum.stripTrailingZeros().toPlainString()
    }

    fun weekly(entries: List<LogEntry>, expenses: List<String>, now: ZonedDateTime, ar: Boolean): String {
        val from = now.minusDays(7).toInstant().toEpochMilli()
        val end = now.toInstant().toEpochMilli()
        val done = entries.filter { it.state == LogState.DONE && it.doneAt in from..end }
        val late = entries.count { it.state == LogState.OPEN && it.firedAt in from..(end - GRACE) }
        val out = arrayListOf(if (ar) "مراجعة آخر 7 أيام" else "Last 7 days")
        out.add((if (ar) "أنجزت: " else "Done: ") + done.size)
        done.takeLast(10).forEach { out.add("• ${it.title}") }
        out.add((if (ar) "لم تؤكده: " else "Not confirmed: ") + late)
        out.add((if (ar) "صرفت هذا الأسبوع: " else "Spent this week: ") + spent(expenses, from, end + 1))
        return out.joinToString("\n")
    }

    /** [counts]: how many messages of each kind, no text of them. */
    fun monthly(
        month: YearMonth, counts: Map<String, Int>, entries: List<LogEntry>, expenses: List<String>,
        zone: ZoneId, ar: Boolean
    ): String {
        val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val done = entries.count { it.state == LogState.DONE && it.doneAt in from until to }
        return listOf(
            (if (ar) "ملخص شهر " else "Summary of ") + month,
            (if (ar) "الأوامر: " else "Commands: ") + (counts["command"] ?: 0),
            (if (ar) "أسئلة المحادثة: " else "Chat questions: ") + (counts["chat"] ?: 0),
            (if (ar) "تذكيرات أنجزتها: " else "Reminders done: ") + done,
            (if (ar) "صرفت في الشهر: " else "Spent in the month: ") + spent(expenses, from, to)
        ).joinToString("\n")
    }

    fun morning(date: String, events: List<String>, tasks: List<Task>, now: ZonedDateTime, ar: Boolean): String {
        val today = tasks.filter { Instant.ofEpochMilli(it.atMillis).atZone(now.zone).toLocalDate() == now.toLocalDate() }
        val out = arrayListOf((if (ar) "اليوم " else "Today is ") + date)
        if (events.isNotEmpty()) {
            out.add(if (ar) "المواعيد:" else "Events:")
            out.addAll(events)
        }
        if (today.isNotEmpty()) {
            out.add(if (ar) "مهام اليوم:" else "Today’s tasks:")
            today.forEach { out.add("• ${it.title}") }
        }
        if (out.size == 1) out.add(if (ar) "لا مواعيد ولا مهام." else "No events or tasks.")
        return out.joinToString("\n")
    }
}
