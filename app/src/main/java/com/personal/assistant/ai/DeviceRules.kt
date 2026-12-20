package com.personal.assistant.ai

import com.personal.assistant.actions.PhoneNumbers
import com.personal.assistant.lang.LanguageDetector
import com.personal.assistant.lang.TextNormalizer

/**
 * Small bilingual patterns for the device tools (alarm, timer, call, open app, settings panel, navigate).
 * Phase 5 adds them only so that every executor tool can be tried on a phone before the full RuleRouter
 * of phase 6, which widens and replaces them. Precision over coverage: a sentence that does not match a
 * pattern completely returns null and goes to the model (or "I did not understand"). Pure Kotlin.
 */
object DeviceRules {

    private const val MAX_NAME_WORDS = 3
    private const val MAX_APP_WORDS = 4
    private const val MAX_DESTINATION_WORDS = 8

    /** Arabic word as a regex: tolerates hamza forms, alef maksura and teh marbuta spelling. */
    private fun ax(word: String): String = buildString {
        for (c in word) append(
            when (c) {
                'ا', 'أ', 'إ', 'آ' -> "[اأإآ]"
                'ي', 'ى' -> "[يى]"
                'ه', 'ة' -> "[هة]"
                else -> c.toString()
            }
        )
    }

    private fun rx(pattern: String) = Regex(pattern, setOf(RegexOption.IGNORE_CASE))

    private val POLITE: String =
        "(?:(?:please|pls|kindly|can you|could you|would you|will you|anvo|" +
            ax("من فضلك") + "|" + ax("لو سمحت") + "|" + ax("ممكن") + "|" + ax("انفو") +
            ")[,،\\s]+)*"

    private val PERIOD = "am|pm|a\\.m\\.?|p\\.m\\.?|" + listOf(
        "صباحا", "صباح", "الصبح", "صبحا", "فجرا", "الفجر", "مساء", "عصرا", "العصر",
        "ظهرا", "الظهر", "ليلا", "بالليل"
    ).joinToString("|")

    // ---------------------------------------------------------------- entry point

    fun match(text: String): ToolCall? {
        val t = clean(text)
        if (t.isEmpty()) return null
        val lang = LanguageDetector.detect(t, "en")
        return alarm(t, lang)
            ?: timer(t, lang)
            ?: settingsPanel(t)
            ?: navigate(t)
            ?: call(t)
            ?: openApp(t)
    }

    /** Western digits, no diacritics or tatweel, no trailing punctuation, single spaces. */
    private fun clean(text: String): String {
        val noMarks = buildString {
            for (c in TextNormalizer.toWesternDigits(text)) {
                if (c in '\u064B'..'\u065F' || c == '\u0670' || c == '\u0640') continue
                append(c)
            }
        }
        return noMarks.trim().trimEnd('.', '!', '?', '؟', '،', ',', ' ').replace(Regex("\\s+"), " ")
    }

    private fun words(s: String): List<String> = s.split(' ').filter { it.isNotEmpty() }

    // ---------------------------------------------------------------- alarm

    private val alarmEn = listOf(
        rx("^$POLITE(?:set|create|make|add|start|put)\\s+(?:me\\s+)?(?:an?\\s+|the\\s+|my\\s+)?alarm\\s+(.+)\$"),
        rx("^${POLITE}alarm\\s+(?:for|at)\\s+(.+)\$"),
        rx("^${POLITE}wake\\s+me(?:\\s+up)?\\s+(.+)\$")
    )

    private val alarmAr = listOf(
        rx(
            "^$POLITE(?:" + listOf("اضبط", "ضبط", "ظبط", "اعمل", "سوي", "شغل", "فعل", "اضف", "انشئ").joinToString("|") { ax(it) } +
                ")\\s+(?:لي\\s+)?(?:ال)?م" + "نب[هة]ا?\\s*(.+)\$"
        ),
        rx(
            "^$POLITE(?:" + listOf("صحيني", "صحني", "ايقظني").joinToString("|") { ax(it) } + ")\\s+(.+)\$"
        )
    )

    private fun alarm(t: String, lang: String): ToolCall? {
        val rest = firstGroup(t, if (lang == "ar") alarmAr + alarmEn else alarmEn + alarmAr) ?: return null
        val (hour, minute) = parseTime(rest) ?: return null
        return ToolCall(
            "set_alarm",
            mapOf("hour" to hour, "minute" to minute, "label" to if (lang == "ar") "منبه" else "Alarm")
        )
    }

    private fun firstGroup(t: String, patterns: List<Regex>): String? {
        for (p in patterns) {
            val m = p.matchEntire(t) ?: continue
            val g = m.groupValues[1].trim()
            if (g.isNotEmpty()) return g
        }
        return null
    }

    // ---------------------------------------------------------------- time of day

    private val timePrefix: String =
        "(?:at\\s+|for\\s+|to\\s+|" + ax("الساعة") + "\\s+|" + ax("ساعة") + "\\s+|عند\\s+|على\\s+|علي\\s+|في\\s+|ع\\s+)?"

    private val timeMain = rx("^$timePrefix(\\d{1,2})(?:[:.](\\d{2}))?\\s*($PERIOD)?\$")
    private val timeHalfAr = rx("^$timePrefix(\\d{1,2})\\s*و\\s*(?:نص|نصف)\\s*($PERIOD)?\$")
    private val timeQuarterAr = rx("^$timePrefix(\\d{1,2})\\s*و\\s*ربع\\s*($PERIOD)?\$")
    private val timeToQuarterAr = rx("^$timePrefix(\\d{1,2})\\s+" + ax("الا") + "\\s+ربع\\s*($PERIOD)?\$")
    private val timeHalfEn = rx("^half\\s+past\\s+(\\d{1,2})\\s*($PERIOD)?\$")
    private val timeQuarterPastEn = rx("^quarter\\s+past\\s+(\\d{1,2})\\s*($PERIOD)?\$")
    private val timeQuarterToEn = rx("^quarter\\s+to\\s+(\\d{1,2})\\s*($PERIOD)?\$")
    private val dayPartEn = rx("^(.*?)\\s+in\\s+the\\s+(morning|afternoon|evening)\$")

    /** Hour and minute (24 hour clock) from the words after "alarm", or null if they are not a clean time. */
    internal fun parseTime(raw: String): Pair<Int, Int>? {
        var r = raw.trim()
        dayPartEn.matchEntire(r)?.let {
            r = it.groupValues[1] + if (it.groupValues[2] == "morning") " am" else " pm"
        }

        timeMain.matchEntire(r)?.let {
            val minute = if (it.groupValues[2].isEmpty()) 0 else it.groupValues[2].toInt()
            return at(it.groupValues[1].toInt(), minute, it.groupValues[3])
        }
        timeHalfAr.matchEntire(r)?.let { return at(it.groupValues[1].toInt(), 30, it.groupValues[2]) }
        timeQuarterAr.matchEntire(r)?.let { return at(it.groupValues[1].toInt(), 15, it.groupValues[2]) }
        timeHalfEn.matchEntire(r)?.let { return at(it.groupValues[1].toInt(), 30, it.groupValues[2]) }
        timeQuarterPastEn.matchEntire(r)?.let { return at(it.groupValues[1].toInt(), 15, it.groupValues[2]) }
        timeToQuarterAr.matchEntire(r)?.let { return beforeHour(it.groupValues[1].toInt(), it.groupValues[2]) }
        timeQuarterToEn.matchEntire(r)?.let { return beforeHour(it.groupValues[1].toInt(), it.groupValues[2]) }
        return null
    }

    private fun beforeHour(hour: Int, period: String): Pair<Int, Int>? {
        if (hour < 1 || hour > 12) return null
        return at(if (hour == 1) 12 else hour - 1, 45, period)
    }

    private fun at(hour: Int, minute: Int, period: String): Pair<Int, Int>? {
        if (minute > 59) return null
        val h = to24(hour, period.lowercase().replace(".", "")) ?: return null
        return h to minute
    }

    private fun to24(h: Int, period: String): Int? {
        if (h > 23) return null
        return when (period) {
            "" -> h
            "am", "صباحا", "صباح", "الصبح", "صبحا", "فجرا", "الفجر" -> if (h > 12) null else h % 12
            "pm", "مساء", "عصرا", "العصر" -> if (h > 12) null else if (h == 12) 12 else h + 12
            "ظهرا", "الظهر" -> if (h > 12) null else if (h in 1..5) h + 12 else h
            "ليلا", "بالليل" -> if (h > 12) null else if (h == 12) 0 else if (h in 6..11) h + 12 else h
            else -> null
        }
    }

    // ---------------------------------------------------------------- timer

    private val timerEn = listOf(
        rx("^$POLITE(?:(?:set|start|create|make|put)\\s+(?:me\\s+)?(?:an?\\s+|the\\s+|my\\s+)?)?timer\\s+(?:for\\s+|of\\s+)?(.+)\$")
    )

    private val timerAr = listOf(
        rx(
            "^$POLITE(?:(?:" + listOf("اضبط", "ضبط", "ظبط", "اعمل", "شغل", "ابدا", "فعل", "اضف").joinToString("|") { ax(it) } +
                ")\\s+(?:لي\\s+)?)?(?:ال)?م[ؤو]قتا?\\s*(?:لمدة|مدة|ل)?\\s*(.+)\$"
        )
    )

    private fun timer(t: String, lang: String): ToolCall? {
        val rest = firstGroup(t, if (lang == "ar") timerAr + timerEn else timerEn + timerAr) ?: return null
        val seconds = parseSeconds(rest) ?: return null
        return ToolCall("set_timer", mapOf("seconds" to seconds, "label" to if (lang == "ar") "مؤقت" else "Timer"))
    }

    private val specialDurations: Map<String, Int> = mapOf(
        "an hour" to 3600, "one hour" to 3600, "half an hour" to 1800, "quarter of an hour" to 900,
        "an hour and a half" to 5400, "a minute" to 60, "a second" to 1,
        "ساعه" to 3600, "ساعه واحده" to 3600, "ساعتين" to 7200, "نص ساعه" to 1800, "نصف ساعه" to 1800,
        "ربع ساعه" to 900, "ساعه ونص" to 5400, "ساعه ونصف" to 5400, "ساعه وربع" to 4500,
        "دقيقه" to 60, "دقيقه واحده" to 60, "دقيقتين" to 120, "ثانيه" to 1, "ثانيتين" to 2
    )

    private val numberWords: Map<String, Int> = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
        "eight" to 8, "nine" to 9, "ten" to 10, "fifteen" to 15, "twenty" to 20, "thirty" to 30,
        "forty" to 40, "sixty" to 60,
        "واحد" to 1, "اثنين" to 2, "اتنين" to 2, "ثلاث" to 3, "ثلاثه" to 3, "تلات" to 3, "تلاته" to 3,
        "اربع" to 4, "اربعه" to 4, "خمس" to 5, "خمسه" to 5, "ست" to 6, "سته" to 6, "سبع" to 7, "سبعه" to 7,
        "ثمان" to 8, "ثماني" to 8, "ثمانيه" to 8, "تسع" to 9, "تسعه" to 9, "عشر" to 10, "عشره" to 10
    )

    private val unitSeconds: Map<String, Int> = mapOf(
        "h" to 3600, "hr" to 3600, "hrs" to 3600, "hour" to 3600, "hours" to 3600,
        "m" to 60, "min" to 60, "mins" to 60, "minute" to 60, "minutes" to 60,
        "s" to 1, "sec" to 1, "secs" to 1, "second" to 1, "seconds" to 1,
        "ساعه" to 3600, "ساعات" to 3600,
        "دقيقه" to 60, "دقائق" to 60, "دقايق" to 60,
        "ثانيه" to 1, "ثواني" to 1, "ثوان" to 1
    )

    private val connectors = setOf("and", "و", ",", "،")
    private val digitThenLetter = Regex("(\\d)(?=[^\\d\\s.,])")

    /** Total seconds, or null when the words are not a clean duration or the total is not positive. */
    internal fun parseSeconds(raw: String): Int? {
        val r = TextNormalizer.normalizeArabic(raw).lowercase().trim()
        specialDurations[r]?.let { return it }

        val spaced = digitThenLetter.replace(r, "\$1 ")
        val tokens = words(spaced).map { numberWords[it]?.toString() ?: it }
        if (tokens.isEmpty()) return null

        var total = 0.0
        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok in connectors) {
                i++
                continue
            }
            val n = tok.replace(',', '.').toDoubleOrNull() ?: return null
            val unit = tokens.getOrNull(i + 1)?.trimEnd('.') ?: return null
            val mult = unitSeconds[unit] ?: return null
            total += n * mult
            i += 2
        }
        if (total <= 0.0 || total > Int.MAX_VALUE.toDouble()) return null
        return total.toInt()
    }

    // ---------------------------------------------------------------- settings panels

    private val panelEn = rx(
        "^$POLITE(?:open|show|launch|go\\s+to|take\\s+me\\s+to)\\s+(?:the\\s+)?" +
            "(wi-?fi|wi\\s+fi|internet|network|mobile\\s+data|volume|sound)(?:\\s+(?:settings|panel|options))?\$"
    )

    private val panelAr = rx(
        "^$POLITE(?:" + listOf("افتح", "فتح", "افتحلي", "اعرض", "شغل", "وديني الي", "روح الي").joinToString("|") { ax(it) } +
            ")\\s+(?:لي\\s+)?(?:" + ax("اعدادات") + "\\s+)?" +
            "((?:ال)?وا[يى]\\s?فا[يى]|(?:ال)?" + ax("انترنت") + "|(?:ال)?شبك[هة]|(?:ال)?بيانات|(?:ال)?صوت|" +
            "(?:مستو[يى]|حجم)\\s+(?:ال)?صوت)(?:\\s+(?:ال)?" + ax("اعدادات") + ")?\$"
    )

    private fun settingsPanel(t: String): ToolCall? {
        val target = (panelEn.matchEntire(t) ?: panelAr.matchEntire(t))?.groupValues?.get(1)?.lowercase() ?: return null
        val panel = when {
            target.contains("wi") || target.contains("وا") -> "wifi"
            target.contains("volume") || target.contains("sound") || target.contains("صوت") -> "volume"
            else -> "internet"
        }
        return ToolCall("open_settings_panel", mapOf("panel" to panel))
    }

    // ---------------------------------------------------------------- navigation

    private val navEn = rx(
        "^$POLITE(?:(?:start\\s+)?navigat(?:e|ion)|(?:give\\s+me\\s+|get\\s+)?directions|take\\s+me|drive\\s+me|guide\\s+me)" +
            "\\s+(?:me\\s+)?(?:to|towards)\\s+(.+)\$"
    )

    private val navAr = rx(
        "^$POLITE(?:" + listOf("خذني", "وديني", "اوصلني", "وصلني", "وجهني", "دلني", "ملاحة", "اتجاهات").joinToString("|") { ax(it) } +
            ")\\s+(?:(?:" + ax("الي") + "|نحو|ل)\\s+)?(.+)\$"
    )

    private fun navigate(t: String): ToolCall? {
        val dest = (navEn.matchEntire(t) ?: navAr.matchEntire(t))?.groupValues?.get(1)?.trim() ?: return null
        if (dest.isEmpty() || words(dest).size > MAX_DESTINATION_WORDS) return null
        if (dest.lowercase() in setOf("to", "الى", "إلى", "الي")) return null
        return ToolCall("navigate_to", mapOf("destination" to dest))
    }

    // ---------------------------------------------------------------- calls

    private val callEn = listOf(
        rx("^$POLITE(?:call|phone|ring|dial)\\s+(?:up\\s+)?(.+)\$"),
        rx("^${POLITE}make\\s+(?:a\\s+)?(?:phone\\s+)?call\\s+to\\s+(.+)\$")
    )

    private val callAr = rx(
        "^$POLITE(?:" + listOf("اتصل", "كلم", "رن").joinToString("|") { ax(it) } +
            ")\\s+(?:(?:ب|علي|على|ع|ل)\\s+)?(.+)\$"
    )

    private val notNames = setOf("me", "a", "an", "the", "us", "back", "later", "someone", "somebody", "لي", "بي")
    private val phoneLike = Regex("^\\+?[\\d\\s\\-().]{6,}\$")

    private fun call(t: String): ToolCall? {
        var target = firstGroup(t, callEn + callAr) ?: return null
        if (phoneLike.matches(target)) {
            if (!PhoneNumbers.isPlausible(target)) return null
            return ToolCall("make_call", mapOf("phone_number" to target))
        }
        if (target.any { it.isDigit() }) return null
        val ws = words(target)
        if (ws.isEmpty() || ws[0].lowercase() in notNames) return null
        if (ws[0].lowercase() == "my" || ws[0].lowercase() == "the") target = ws.drop(1).joinToString(" ")
        if (target.isEmpty() || words(target).size > MAX_NAME_WORDS) return null
        return ToolCall("make_call", mapOf("recipient_query" to target))
    }

    // ---------------------------------------------------------------- open an app

    private val openEn = rx("^$POLITE(?:open|launch|start|run)\\s+(?:up\\s+)?(?:the\\s+)?(.+?)(?:\\s+app(?:lication)?)?\$")

    private val openAr = rx(
        "^$POLITE(?:" + listOf("افتح", "فتح", "افتحلي", "شغل", "اطلق").joinToString("|") { ax(it) } +
            ")\\s+(?:لي\\s+)?(?:(?:تطبيق|برنامج)\\s+)?(.+)\$"
    )

    private fun openApp(t: String): ToolCall? {
        val name = (openEn.matchEntire(t) ?: openAr.matchEntire(t))?.groupValues?.get(1)?.trim() ?: return null
        if (name.isEmpty() || words(name).size > MAX_APP_WORDS) return null
        if (name.any { it.isDigit() }) return null
        if (words(name)[0].lowercase() in setOf("a", "an", "my", "some", "up", "new")) return null
        return ToolCall("open_app", mapOf("app_name" to name))
    }
}
