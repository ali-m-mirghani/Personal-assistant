package com.personal.assistant.tasks

import com.personal.assistant.ai.TimeRules
import com.personal.assistant.lang.TextNormalizer
import java.time.DayOfWeek
import java.time.ZonedDateTime

sealed interface TaskCommand {
    data class Add(val title: String, val at: ZonedDateTime, val everyDays: Int = 0) : TaskCommand
    object ListAll : TaskCommand
    /** An empty query means every task. */
    data class Delete(val query: String) : TaskCommand
}

/** Reminders that name a day, and the list and delete phrases. Without a day and a time: not ours. */
object TaskRules {
    private val listPhrases = setOf("مهامي", "اعرض مهامي", "اعرض المهام", "ما هي مهامي", "my tasks", "show my tasks", "show tasks")
        .map { TextNormalizer.normalize(it) }.toSet()
    private val deleteAll = setOf("احذف كل المهام", "احذف مهامي", "delete all tasks", "delete my tasks")
        .map { TextNormalizer.normalize(it) }.toSet()
    private val deleteOne = Regex("^(?:احذف|الغ|ألغ|delete|cancel)\\s+(?:مهمة|مهمه|task)\\s+(.+)$", RegexOption.IGNORE_CASE)

    private val remind = Regex("^(?:remind me|[ذد]كرني)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val dayEn = Regex(
        "\\b(day after tomorrow|tomorrow|today|(?:on\\s+)?(?:next\\s+)?(?:sunday|monday|tuesday|wednesday|thursday|friday|saturday))\\b",
        RegexOption.IGNORE_CASE
    )
    private val dayAr = Regex(
        "(?<=^|\\s)(بعد غد|بعد بكر[ةه]|غدا|غداً|غد|بكر[ةه]|اليوم|(?:يوم\\s+)?(?:ال)?(?:أحد|احد|اثنين|إثنين|ثلاثاء|أربعاء|اربعاء|خميس|جمعة|جمعه|سبت)(?:\\s+(?:القادم|الجاي))?)(?=\\s|$)"
    )
    /** "every day" or "every friday"; group 1 is the weekday, empty for daily. */
    private val every = Regex(
        "(?<=^|\\s)(?:every\\s*day|daily|يومياً|يوميا|كل\\s+يوم(?!\\s+(?:ال)?(?:أحد|احد|اثنين|إثنين|ثلاثاء|أربعاء|اربعاء|خميس|جمعة|جمعه|سبت))|" +
            "(?:every|كل)\\s+(?:يوم\\s+)?((?:sunday|monday|tuesday|wednesday|thursday|friday|saturday)|(?:ال)?(?:أحد|احد|اثنين|إثنين|ثلاثاء|أربعاء|اربعاء|خميس|جمعة|جمعه|سبت)))(?=\\s|$)",
        RegexOption.IGNORE_CASE
    )
    private val shapes = listOf(
        // regex, time group, title group
        Triple(Regex("^(?:at\\s+)(.+?)\\s+to\\s+(.+)$", RegexOption.IGNORE_CASE), 1, 2),
        Triple(Regex("^to\\s+(.+?)\\s+at\\s+(.+)$", RegexOption.IGNORE_CASE), 2, 1),
        Triple(Regex("^((?:الساعة|الساعه)\\s+.+?)\\s+(?:أن|ان|إن)\\s+(.+)$"), 1, 2),
        Triple(Regex("^(?:أن|ان|إن)\\s+(.+?)\\s+((?:الساعة|الساعه)\\s+.+)$"), 2, 1),
    )

    fun parse(text: String, now: ZonedDateTime): TaskCommand? {
        val t = text.filterNot { it in '\u064B'..'\u0652' && it != '\u064B' }
            .trim().trimEnd('.', '!', '؟', '?').replace(Regex("\\s+"), " ")
        val key = TextNormalizer.normalize(t)
        if (key in listPhrases) return TaskCommand.ListAll
        if (key in deleteAll) return TaskCommand.Delete("")
        deleteOne.matchEntire(t)?.let { return TaskCommand.Delete(it.groupValues[1]) }

        val rest = remind.matchEntire(t)?.groupValues?.get(1) ?: return null
        val repeat = every.find(rest)
        val day = if (repeat != null) null else dayEn.find(rest) ?: dayAr.find(rest) ?: return null
        val without = rest.removeRange((repeat ?: day!!).range).replace(Regex("\\s+"), " ").trim()
        val word = day?.value ?: repeat!!.groupValues[1].ifEmpty { "today" }
        val daily = repeat != null && repeat.groupValues[1].isEmpty()
        for ((regex, timeGroup, titleGroup) in shapes) {
            val m = regex.matchEntire(without) ?: continue
            val clock = TimeRules.parseClock(m.groupValues[timeGroup]) ?: continue
            var at = dateOf(word, clock, now)
            val everyDays = if (repeat == null) 0 else if (daily) 1 else 7
            if (daily && !at.isAfter(now)) at = at.plusDays(1)
            return TaskCommand.Add(m.groupValues[titleGroup].trim(), at, everyDays)
        }
        return null
    }

    private fun dateOf(word: String, clock: Pair<Int, Int>, now: ZonedDateTime): ZonedDateTime {
        val w = TextNormalizer.normalize(word)
        val base = now.withHour(clock.first).withMinute(clock.second).withSecond(0).withNano(0)
        val days = listOf(
            listOf("monday", "اثنين"), listOf("tuesday", "ثلاثاء"), listOf("wednesday", "اربعاء"),
            listOf("thursday", "خميس"), listOf("friday", "جمع"), listOf("saturday", "سبت"), listOf("sunday", "احد")
        )
        return when {
            w.contains("after") || w.startsWith("بعد") -> base.plusDays(2)
            w == "tomorrow" || w.startsWith("غد") || w.startsWith("بكر") -> base.plusDays(1)
            w == "today" || w == TextNormalizer.normalize("اليوم") -> base
            else -> {
                val index = days.indexOfFirst { names -> names.any { w.contains(TextNormalizer.normalize(it)) } }
                if (index < 0) return base
                var ahead = (DayOfWeek.of(index + 1).value - now.dayOfWeek.value + 7) % 7
                if (ahead == 0 && !base.isAfter(now)) ahead = 7
                base.plusDays(ahead.toLong())
            }
        }
    }
}
