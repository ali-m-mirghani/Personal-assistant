package com.personal.assistant.learning

import com.personal.assistant.lang.TextNormalizer

/** A question about a request that lacks one part (idea 108). Each option is a complete command. */
class Question(
    val ar: String,
    val en: String,
    /** Button label and the command it sends. */
    val options: List<Pair<String, String>>,
    /** The command made of a typed answer, or null when the message is not an answer. */
    val fill: (String) -> String?
)

object Clarifier {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private val number = rx("^\\d+(?:\\.\\d+)?$")
    private val clock = rx("^(?:(?:الساعة|at)\\s+)?\\d{1,2}(?::\\d{2})?(?:\\s*(?:صباحا|صباحاً|مساء|مساءً|am|pm))?$")

    private val remindAr = rx("^ذكرني\\s+((?!بعد |بكرة |بكره )(?:ب|أن |ان ).+)$")
    private val remindEn = rx("^remind me to (.+)$")
    private val spentAr = rx("^(?:صرفت|دفعت)\\s+(\\d+(?:\\.\\d+)?)$")
    private val spentEn = rx("^i spent (\\d+(?:\\.\\d+)?)$")
    private val lentAr = rx("^(?:سلفت|سلّفت|أقرضت)\\s+(\\D+)$")
    private val timer = rx("^(?:مؤقت|اضبط مؤقت|اضبط مؤقتا|timer|set a timer)$")
    private val alarm = rx("^(?:منبه|اضبط منبه|اضبط المنبه|alarm|set an alarm)$")
    private val messageAr = rx("^(?:أرسل|ارسل)\\s+(?:إلى|الى)\\s+([^:]+)$")

    fun ask(text: String): Question? {
        val t = TextNormalizer.toWesternDigits(text).trim().trimEnd('.', '!', '؟', '?').replace(Regex("\\s+"), " ")
        val ar = t.any { it in '\u0600'..'\u06FF' }
        remindAr.matchEntire(t)?.let { return reminder(it.groupValues[1], true) }
        remindEn.matchEntire(t)?.let { return reminder(it.groupValues[1], false) }
        (spentAr.matchEntire(t) ?: spentEn.matchEntire(t))?.let { m ->
            val v = m.groupValues[1]
            fun command(what: String) = if (ar) "صرفت $v على $what" else "i spent $v on $what"
            val names = if (ar) listOf("الطعام", "المواصلات", "الفواتير") else listOf("food", "transport", "bills")
            return Question("على ماذا صرفت؟", "What did you spend it on?", names.map { it to command(it) }) { command(it) }
        }
        lentAr.matchEntire(t)?.let { m ->
            val who = m.groupValues[1]
            fun command(v: String) = "سلفت $who $v"
            return Question("كم سلّفت $who؟", "How much?", listOf("100", "500", "1000").map { it to command(it) }) {
                TextNormalizer.toWesternDigits(it.trim()).takeIf { v -> number.matches(v) }?.let { v -> command(v) }
            }
        }
        if (timer.matches(t)) {
            fun command(m: String) = if (ar) "مؤقت $m دقيقة" else "set a timer for $m minutes"
            return Question("كم المدة بالدقائق؟", "For how many minutes?", listOf("5", "10", "30").map { it to command(it) }) {
                TextNormalizer.toWesternDigits(it.trim()).takeIf { v -> number.matches(v) }?.let { v -> command(v) }
            }
        }
        if (alarm.matches(t)) {
            fun command(at: String) = if (ar) "اضبط منبه الساعة $at" else "set an alarm for $at"
            val times = if (ar) listOf("6 صباحاً", "7 صباحاً", "8 صباحاً") else listOf("6 am", "7 am", "8 am")
            return Question("في أي ساعة؟", "At what time?", times.map { it to command(it) }) {
                val v = TextNormalizer.toWesternDigits(it.trim())
                if (clock.matches(v)) command(v.removePrefix("الساعة ").removePrefix("at ")) else null
            }
        }
        messageAr.matchEntire(t)?.let { m ->
            val who = m.groupValues[1]
            return Question("ماذا أكتب إلى $who؟", "What should I write to $who?", emptyList()) { "أرسل إلى $who: ${it.trim()}" }
        }
        return null
    }

    private fun reminder(what: String, ar: Boolean): Question {
        // The time rules want "أن ...", so "بشراء الخبز" becomes "أن أقوم بشراء الخبز".
        val task = if (ar && what.startsWith("ب")) "أن أقوم $what" else what
        fun command(time: String) = if (ar) "ذكرني $time $task" else "remind me $time to $task"
        val times = if (ar) listOf("بعد ساعة" to "بعد ساعة", "الليلة 8" to "اليوم الساعة 8 مساءً", "غداً 9" to "غداً الساعة 9 صباحاً")
        else listOf("In an hour" to "in 1 hour", "Tonight 8" to "today at 8 pm", "Tomorrow 9" to "tomorrow at 9 am")
        return Question("متى أذكرك؟", "When should I remind you?", times.map { it.first to command(it.second) }) {
            val v = it.trim()
            val timeLike = rx("^(?:بعد |غدا|غداً|اليوم|الساعة|يوم |in |today|tomorrow|at |on ).*")
            if (timeLike.matches(v)) command(v) else null
        }
    }
}
