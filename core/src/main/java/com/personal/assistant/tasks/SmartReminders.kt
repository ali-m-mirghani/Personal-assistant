package com.personal.assistant.tasks

import com.personal.assistant.ai.ReminderRules
import com.personal.assistant.ai.TimeRules
import com.personal.assistant.lang.TextNormalizer
import java.time.ZonedDateTime

sealed interface SmartCommand {
    /** [at] is null for a prayer reminder: the caller reads it from the saved city. */
    data class Add(val draft: Task, val at: ZonedDateTime?, val day: Int = 0) : SmartCommand
    data class Message(val recipient: String, val body: String, val at: ZonedDateTime) : SmartCommand
}

/** Reminder phrases beyond [TaskRules] (ideas 7, 8, 37, 57). Tried first; null leaves the text to the others. */
object SmartReminders {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private const val AR = "^[ذد]ك[ّ]?رني\\s+"
    private const val TO = "\\s+(?:أن|ان|إن)\\s+"
    private const val DAY = "(اليوم|غدا|غداً|بكرة|بكره|today|tomorrow)"
    private const val PRAYER = "(?:ال)?(فجر|شروق|ظهر|عصر|مغرب|عشاء|fajr|sunrise|dhuhr|asr|maghrib|isha)"
    private val prayers = mapOf(
        "فجر" to 0, "شروق" to 1, "ظهر" to 2, "عصر" to 3, "مغرب" to 4, "عشاء" to 5,
        "fajr" to 0, "sunrise" to 1, "dhuhr" to 2, "asr" to 3, "maghrib" to 4, "isha" to 5
    )

    private val prayerAr = rx(
        "$AR(?:(كل\\s+يوم|يومي[اًا]+|غدا|غداً|بكرة)\\s+)?(قبل|بعد)\\s+(?:(?:صلاة|أذان|اذان)\\s+)?$PRAYER" +
            "(?:\\s+(?!(?:أن|ان|إن)\\s)(.+?))??(?:\\s+(كل\\s+يوم|يوميا|يومياً))?$TO(.+)$"
    )
    private val prayerEn = rx(
        "^remind me\\s+(?:(every\\s*day|daily|tomorrow)\\s+)?(?:(\\d{1,3})\\s*min(?:ute)?s?\\s+)?(before|after|at)\\s+$PRAYER" +
            "(?:\\s+(every\\s*day|daily|tomorrow))?\\s+to\\s+(.+)$"
    )
    private val monthAr = rx(
        "$AR(?:(?:يوم\\s+(\\d{1,2})\\s+(?:من\\s+)?كل\\s+شهر)|(?:كل\\s+شهر\\s+(?:في\\s+)?يوم\\s+(\\d{1,2})))" +
            "(?:\\s+(?:الساعة|الساعه)\\s+(.+?))?$TO(.+)$"
    )
    private val monthEn = rx(
        "^remind me\\s+(?:every month on (?:the |day )?(\\d{1,2})(?:st|nd|rd|th)?|on day (\\d{1,2}) of every month)" +
            "(?:\\s+at\\s+(.+?))?\\s+to\\s+(.+)$"
    )
    private val followAr = rx("$AR(?:إن|ان|إذا|اذا|لو)\\s+(?:لم|ما)\\s+(.+?)(?:\\s+$DAY)?(?:\\s+(?:الساعة|الساعه)\\s+(.+))?$")
    private val followEn = rx("^remind me if i (?:haven't|have not|don't|do not|didn't)\\s+(.+?)(?:\\s+$DAY)?(?:\\s+at\\s+(.+))?$")
    private val message = rx(
        "^(?:جدول رسالة|رسالة مجدولة|schedule (?:a )?message)\\s+(?:إلى|الى|to)\\s+(.+?)(?:\\s+$DAY)?" +
            "\\s+(?:الساعة|الساعه|at)\\s+(.+?)\\s*[:：]\\s+(.+)$"
    )
    private val medicine = rx("^(?:موعد دواء|دواء|medicine)\\s+(.+?)\\s+(?:(?:كل يوم|daily)\\s+)?(?:الساعة|الساعه|at)\\s+(.+)$")
    private val medicineWords = rx("دواء|الدواء|دوائي|علاجي|العلاج|حبوب|الحبة|medicine|medication|\\bmeds?\\b|\\bpills?\\b")

    fun kindOf(title: String, repeats: Boolean) =
        if (repeats && medicineWords.containsMatchIn(title)) TaskKind.MEDICINE else TaskKind.REMINDER

    private fun draft(title: String, everyDays: Int = 0, kind: TaskKind = kindOf(title, everyDays > 0)) =
        Task(0, 0, title.trim(), everyDays, kind)

    private fun tomorrow(word: String) = word.lowercase() == "tomorrow" || word.startsWith("غد") || word.startsWith("بكر")

    /** The clock on the named day; with no day, a passed time means tomorrow. */
    private fun whenAt(clock: Pair<Int, Int>, day: String, now: ZonedDateTime): ZonedDateTime {
        val date = now.toLocalDate().plusDays(if (tomorrow(day)) 1 else 0)
        val at = date.atTime(clock.first, clock.second).atZone(now.zone)
        return if (day.isEmpty() && !at.isAfter(now)) date.plusDays(1).atTime(clock.first, clock.second).atZone(now.zone) else at
    }

    /** "بعشر دقائق", "بربع ساعة", "15 دقيقة". Null when it is not an amount. */
    private fun minutes(text: String): Int? {
        if (text.isBlank()) return 0
        val t = TextNormalizer.normalize(TextNormalizer.toWesternDigits(text)).removePrefix("ب").trim()
        Regex("^(\\d{1,3})(?:\\s*(?:دقيقه|دقائق|دقايق))?$").matchEntire(t)?.let { return it.groupValues[1].toInt() }
        val words = mapOf(
            "خمس دقائق" to 5, "عشر دقائق" to 10, "عشره دقائق" to 10, "ربع ساعه" to 15, "عشرين دقيقه" to 20,
            "ثلث ساعه" to 20, "نصف ساعه" to 30, "نص ساعه" to 30, "ساعه" to 60
        )
        return words.entries.firstOrNull { TextNormalizer.normalize(it.key) == t }?.value
    }

    fun parse(text: String, now: ZonedDateTime): SmartCommand? {
        val t = text.trim().trimEnd('.', '!', '؟', '?').replace(Regex("\\s+"), " ")
        val w = TextNormalizer.toWesternDigits(t)
        message.matchEntire(w)?.let { m ->
            val (who, day, time, _) = m.destructured
            val clock = TimeRules.parseClock(time) ?: return null
            // The body keeps the digits as typed.
            val body = t.substring(m.groups[4]!!.range.first)
            return SmartCommand.Message(who, body, whenAt(clock, day, now))
        }
        prayerAr.matchEntire(w)?.let { m ->
            val (word, side, prayer, amount, after, what) = m.destructured
            val n = minutes(amount) ?: return null
            return prayerCommand(word.ifEmpty { after }, side == "قبل", n, prayers.getValue(prayer), what, now)
        }
        prayerEn.matchEntire(w)?.let { m ->
            val (word, amount, side, prayer, after, what) = m.destructured
            val n = amount.toIntOrNull() ?: 0
            return prayerCommand(word.ifEmpty { after }, side.lowercase() == "before", n, prayers.getValue(prayer.lowercase()), what, now)
        }
        (monthAr.matchEntire(w) ?: monthEn.matchEntire(w))?.let { m ->
            val (a, b, time, what) = m.destructured
            val day = a.ifEmpty { b }.toInt()
            if (day !in 1..31) return null
            val clock = if (time.isEmpty()) 9 to 0 else TimeRules.parseClock(time) ?: return null
            val minute = clock.first * 60 + clock.second
            return SmartCommand.Add(
                draft(what).copy(monthDay = day, offset = minute), Recurrence.monthly(day, minute, now)
            )
        }
        (followAr.matchEntire(w) ?: followEn.matchEntire(w))?.let { m ->
            val (what, day, time) = m.destructured
            var at = if (time.isEmpty()) whenAt(20 to 0, day.ifEmpty { "today" }, now)
            else whenAt(TimeRules.parseClock(time) ?: return null, day, now)
            if (time.isEmpty() && !at.isAfter(now)) at = now.plusHours(1)
            val title = (if (t.first() in 'ء'..'ي') "متابعة: " else "Follow up: ") + what
            return SmartCommand.Add(draft(title, kind = TaskKind.FOLLOWUP), at)
        }
        medicine.matchEntire(w)?.let { m ->
            val (name, time) = m.destructured
            val clock = TimeRules.parseClock(time) ?: return null
            val title = (if (t.first() in 'ء'..'ي') "دواء " else "Medicine: ") + name
            return SmartCommand.Add(draft(title, 1, TaskKind.MEDICINE), whenAt(clock, "", now))
        }
        // "In an hour" or "at 5" with no day: a reminder of Anvo, so it gets the done and snooze buttons.
        if (TaskRules.parse(t, now) != null) return null
        val call = ReminderRules.match(t) ?: return null
        val what = call.args["label"] as? String ?: return null
        val at = if (call.name == "set_timer") {
            now.plusSeconds((call.args["seconds"] as? Number)?.toLong() ?: return null)
        } else {
            val hour = (call.args["hour"] as? Number)?.toInt() ?: return null
            whenAt(hour to ((call.args["minute"] as? Number)?.toInt() ?: 0), "", now)
        }
        return SmartCommand.Add(draft(what), at)
    }

    private fun prayerCommand(
        word: String, before: Boolean, minutes: Int, prayer: Int, what: String, now: ZonedDateTime
    ): SmartCommand {
        val daily = word.isNotEmpty() && !tomorrow(word)
        return SmartCommand.Add(
            draft(what, if (daily) 1 else 0).copy(prayer = prayer, offset = if (before) -minutes else minutes),
            null, if (tomorrow(word)) 1 else 0
        )
    }
}
