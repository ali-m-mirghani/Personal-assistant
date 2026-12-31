package com.personal.assistant.ai

import com.personal.assistant.lang.TextNormalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * "Schedule lunch on Friday from 1 to 2 pm at Nile Cafe" becomes a calendar event without a model: the small
 * models get the date wrong. Anything not clearly read (no day, no time, a time that could be morning or
 * evening) returns null. The event is still only created after the card is confirmed.
 */
object CalendarRules {
    private const val I = "(?i)"
    private val trigger = Regex(I + "^(?:please\\s+)?(add|schedule|create|put|book)\\s+(.+)$")
    private val triggerAr = Regex("^(?:من فضلك\\s+)?(?:أضف|اضف|ضيف|أنشئ|انشئ|سجل|سجّل|حط|حطلي|ضيفلي)\\s+(.+)$")
    private val nounAr = Regex("موعد|اجتماع|حدث|مقابل|ميعاد|معاد")
    private val eventWord = Regex(I + "\\b(event|meeting|appointment|calendar)\\b")

    private val days = listOf(
        DayOfWeek.MONDAY to "monday|الاثنين|الإثنين|الأثنين|الاتنين", DayOfWeek.TUESDAY to "tuesday|الثلاثاء|التلات",
        DayOfWeek.WEDNESDAY to "wednesday|الأربعاء|الاربعاء|الاربع", DayOfWeek.THURSDAY to "thursday|الخميس",
        DayOfWeek.FRIDAY to "friday|الجمعة|الجمعه", DayOfWeek.SATURDAY to "saturday|السبت",
        DayOfWeek.SUNDAY to "sunday|الأحد|الاحد|الحد",
    )
    private const val EDGE_L = "(?<![\\p{L}])"
    private const val EDGE_R = "(?![\\p{L}])"
    private val relative = listOf(
        2L to "بعد غد[اً]*|بعد بكرة|بعد بكره|the day after tomorrow",
        1L to "tomorrow|غداً|غدًا|غدا|غد|بكرة|بكره",
        0L to "today|tonight|اليوم|النهارده|النهاردة",
    )

    private const val CLOCK = "\\d{1,2}(?:[:.]\\d{2})?"
    private const val HALF = "(?:am|pm|صباحاً|صباحا|الصبح|مساءً|مساء|عصراً|عصرا|العصر|ظهراً|ظهرا|الظهر|ليلاً|ليلا|بالليل)"
    private val range = Regex(
        I + "(?:(?:\\bfrom|من)\\s+)?(?:(?:الساعة|الساعه)\\s+)?($CLOCK)\\s*($HALF)?\\s*(?:\\bto\\b|\\buntil\\b|-|إلى|الى|حتى|لحد|\\sل)\\s*(?:(?:الساعة|الساعه)\\s+)?($CLOCK)\\s*($HALF)?$EDGE_R"
    )
    private val single = Regex(I + "(?:\\bat|(?:الساعة|الساعه))\\s+($CLOCK)\\s*($HALF)?$EDGE_R")

    fun match(text: String, now: ZonedDateTime = ZonedDateTime.now()): ToolCall? {
        val t = TextNormalizer.toWesternDigits(text).trim().trimEnd('.', '!', '؟', '?').replace(Regex("\\s+"), " ")
        if (t.length > 200) return null
        val english = trigger.matchEntire(t)
        val arabic = if (english == null) triggerAr.matchEntire(t) else null
        var rest = english?.groupValues?.get(2) ?: arabic?.groupValues?.get(1) ?: return null
        if (arabic != null && !nounAr.containsMatchIn(rest)) return null

        // the day
        var date: LocalDate? = null
        val today = now.toLocalDate()
        for ((offset, words) in relative) {
            val m = Regex(I + "$EDGE_L(?:$words)$EDGE_R").find(rest) ?: continue
            date = today.plusDays(offset)
            rest = rest.removeRange(m.range)
            break
        }
        if (date == null) for ((day, words) in days) {
            val m = Regex(I + "$EDGE_L(?:(?:on|next|this|يوم)\\s+)?(?:$words)$EDGE_R(?:\\s+(?:القادم|الجاي))?").find(rest) ?: continue
            // "on Friday" said on a Friday could be today or next week.
            if (today.dayOfWeek == day) return null
            date = today.with(TemporalAdjusters.next(day))
            rest = rest.removeRange(m.range)
            break
        }
        if (date == null) return null

        // the time
        val startMinutes: Int
        val endMinutes: Int
        var after: String
        val r = range.find(rest)
        if (r != null) {
            val (a, ap, b, bp) = r.destructured
            val end = minutes(b, bp.ifEmpty { ap }) ?: return null
            var start = minutes(a, ap.ifEmpty { bp }) ?: return null
            // "11 to 1 pm": the first hour is in the other half of the day.
            if (start >= end && ap.isEmpty()) start -= 12 * 60
            if (start < 0 || start >= end) return null
            startMinutes = start
            endMinutes = end
            after = rest.substring(r.range.last + 1)
            rest = rest.substring(0, r.range.first)
        } else {
            val s = single.find(rest) ?: return null
            startMinutes = minutes(s.groupValues[1], s.groupValues[2]) ?: return null
            endMinutes = startMinutes + 60
            if (endMinutes >= 24 * 60) return null
            after = rest.substring(s.range.last + 1)
            rest = rest.substring(0, s.range.first)
        }

        // the place follows the time, or ends the sentence
        val place = Regex(I + "(?:^|\\s)(?:at|in|في|فى)\\s+(.+)$")
        var location: String? = null
        after = after.trim()
        if (after.isNotEmpty()) {
            val m = place.find(after)
            if (m != null) {
                location = m.groupValues[1].trim()
                after = after.substring(0, m.range.first).trim()
            }
            rest = "$rest $after"
        }

        var title = rest.replace(Regex("\\s+"), " ").trim(' ', ',', '،', ':')
        title = title.replace(Regex(I + "\\s*\\b(?:to|on|in) (?:my |the )?calendar\\b"), "")
            .replace(Regex(I + "^(?:an? |the )?(?:new )?(?:calendar )?event(?: (?:called|titled|for))?(?=\\s|$)"), "")
            .replace(Regex("^(?:حدث|حدثاً|حدثا)(?=\\s|$)"), "")
            .replace(Regex(I + "^\\s*(?:an? |the )"), "")
            .replace(Regex(I + "\\s+(?:on|for|at|in|from)$"), "")
            .replace(Regex("\\s+(?:يوم|من|في|فى)$"), "")
            .replace(Regex("^(\\p{L}{3,}?)(?:اً|ًا)(?=\\s|$)"), "$1")
            .trim(' ', ',', '،', ':')
        // Numbers left over mean a part of the time or date was not read.
        if (title.any { it.isDigit() }) return null
        if (english != null && !eventWord.containsMatchIn(t) && r == null) return null
        if (title.isEmpty()) title = if (arabic != null) "موعد" else "Event"

        val args = LinkedHashMap<String, Any?>()
        args["title"] = title
        args["start_iso"] = iso(date, startMinutes)
        args["end_iso"] = iso(date, endMinutes)
        if (!location.isNullOrEmpty()) args["location"] = location
        return ToolCall("create_calendar_event", args)
    }

    /** Minutes after midnight, or null when the hour could be morning or evening. */
    private fun minutes(clock: String, half: String): Int? {
        val parts = clock.split(':', '.')
        val h = parts[0].toInt()
        val m = parts.getOrNull(1)?.toInt() ?: 0
        if (m > 59 || h > 23) return null
        if (half.isEmpty()) return if (h == 0 || h > 12 || (parts.size > 1 && parts[0].length == 2)) h * 60 + m else null
        if (h < 1 || h > 12) return null
        val w = half.lowercase()
        val morning = w == "am" || w.startsWith("صباح") || w == "الصبح"
        val noon = w.contains("ظهر")
        val night = w.startsWith("ليل") || w == "بالليل"
        val hour = when {
            morning -> h % 12
            noon -> if (h >= 10) h else h + 12
            night -> if (h == 12) 0 else if (h < 5) h else h + 12
            else -> h % 12 + 12
        }
        return hour * 60 + m
    }

    private fun iso(date: LocalDate, minutes: Int) = "%sT%02d:%02d:00".format(java.util.Locale.US, date, minutes / 60, minutes % 60)
}
