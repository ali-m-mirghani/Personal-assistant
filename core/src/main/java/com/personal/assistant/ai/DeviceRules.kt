package com.personal.assistant.ai

import com.personal.assistant.actions.PhoneNumbers
import com.personal.assistant.lang.LanguageDetector
import com.personal.assistant.lang.TextNormalizer

/**
 * Bilingual patterns for the device tools: set_alarm, set_timer, open_settings_panel, navigate_to,
 * make_call and open_app (phase 6, section 14.4 of SPEC.md). Covers Modern Standard Arabic, common
 * Egyptian colloquial forms and English. Precision over coverage: a sentence that does not match a
 * pattern completely returns null and goes to the model (or "I did not understand"). Pure Kotlin.
 *
 * Not covered on purpose, so that the model (phase 8) decides: reminders ("remind me in ninety
 * minutes", "ذكّرني بعد ساعة")، alarms with a label or a date ("tomorrow at 7"), and "weekdays".
 */
object DeviceRules {

    private const val MAX_NAME_WORDS = 3
    private const val MAX_APP_WORDS = 4
    private const val MAX_DESTINATION_WORDS = 8

    private fun ax(word: String): String = TimeRules.ax(word)

    private fun rx(pattern: String) = Regex(pattern, setOf(RegexOption.IGNORE_CASE))

    /**
     * Arabic verbs as one regex group: each verb also in its present form ("افتح" and "تفتح"), then
     * an optional attached "لي" ("افتحلي", "ظبط لي").
     */
    private fun verbs(list: List<String>): String {
        val forms = list.flatMap { listOf(it, "ت" + if (it.startsWith("ا")) it.drop(1) else it) }.distinct()
        return "(?:" + forms.joinToString("|") { ax(it) } + ")(?:\\s*ل[يى])?"
    }

    private val POLITE: String = run {
        val en = listOf(
            "please", "pls", "kindly", "can you", "could you", "would you", "will you", "hey", "hi", "ok", "okay",
            "anvo", "i want to", "i need to", "i'd like to", "i would like to", "i want", "i need", "i'd like",
            "need to", "want to", "go ahead and", "let's", "lets"
        )
        val ar = listOf(
            "من فضلك", "لو سمحت", "ممكن", "انفو", "يا انفو", "عايز", "عاوز", "عايزك", "عاوزك", "اريد", "ابي",
            "ابغي", "ابغا", "محتاج", "نفسي", "تقدر", "تستطيع", "هل يمكنك", "هل تستطيع", "يلا", "طيب", "ياريت", "ان"
        )
        "(?:(?:" + (en.map { Regex.escape(it) } + ar.map { ax(it) }).joinToString("|") + ")[,،\\s]+)*"
    }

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
            ?: lookUp(t)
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
            .replace(Regex("\\s+(?:please|pls)$", RegexOption.IGNORE_CASE), "")
    }

    private fun words(s: String): List<String> = s.split(' ').filter { it.isNotEmpty() }

    private fun firstGroup(t: String, patterns: List<Regex>): String? {
        for (p in patterns) {
            val m = p.matchEntire(t) ?: continue
            val g = m.groupValues[1].trim()
            if (g.isNotEmpty()) return g
        }
        return null
    }

    // ---------------------------------------------------------------- alarm

    private val alarmNounAr = "(?:ال)?" + ax("منبه") + "(?:ا)?"
    private val setVerbsAr = listOf("اضبط", "ضبط", "ظبط", "اظبط", "اعمل", "اعملي", "سوي", "شغل", "فعل", "اضف", "انشئ", "حط", "ظبطلي")
    private val wakeVerbsAr = listOf("صحيني", "صحني", "ايقظني", "فوقني", "نبهني", "اصحي")

    private val alarmEn = listOf(
        rx(
            "^$POLITE(?:(?:set|create|make|add|start|put|schedule|get)\\s+)?(?:me\\s+)?" +
                "(?:an?\\s+|the\\s+|my\\s+|another\\s+)?alarm\\b(?:\\s+clock\\b)?\\s*(?:for\\b|at\\b|to\\b|on\\b)?\\s*(.+)\$"
        ),
        rx("^$POLITE(?:wake|get)\\s+me(?:\\s+up)?\\s+(.+)\$")
    )

    /** "set a 7 am alarm" and "set a 20 minute alarm": the words sit between the verb and "alarm". */
    private val alarmEnBefore = rx("^$POLITE(?:set|start|create|make|put)\\s+(?:me\\s+)?(?:an?\\s+)?(.+?)\\s+alarm\$")

    private val alarmAr = listOf(
        rx("^$POLITE${verbs(setVerbsAr)}\\s+(?:لي\\s+)?$alarmNounAr\\s*(?:(?:علي|على)\\s+|ل|لـ)?\\s*(.+)\$"),
        rx("^$POLITE$alarmNounAr\\s+(.+)\$"),
        rx("^$POLITE${verbs(wakeVerbsAr)}\\s+(.+)\$")
    )

    private val relativePrefix = rx("^(?:in|after|within|بعد)\\s+(.+)\$")
    private val dailyAlarmEn = rx("\\b(?:daily|everyday|recurring|repeating)\\s+alarm\\b")
    private val dailyAlarmAr = rx(ax("منبه") + "\\s+(?:يومي|يوميا|يوميه)")

    private fun alarm(t0: String, lang: String): ToolCall? {
        var t = t0
        var daily = false
        if (dailyAlarmEn.containsMatchIn(t)) {
            t = dailyAlarmEn.replace(t, "alarm")
            daily = true
        }
        if (dailyAlarmAr.containsMatchIn(t)) {
            t = dailyAlarmAr.replace(t, "منبه")
            daily = true
        }
        val rest = firstGroup(t, if (lang == "ar") alarmAr + alarmEn else alarmEn + alarmAr)
            ?: alarmEnBefore.matchEntire(t)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null

        // "alarm after 20 minutes": an alarm that far ahead is a timer, and needs no clock.
        relativePrefix.matchEntire(rest)?.let {
            if (daily) return null
            val seconds = TimeRules.parseDuration(it.groupValues[1]) ?: return null
            return timerCall(seconds, lang)
        }

        val (timeWords, days) = TimeRules.splitRecurrence(rest)
        val clock = TimeRules.parseClock(timeWords)
        if (clock == null) {
            // "set a 20 minute alarm"
            if (days.isEmpty() && !daily) {
                val seconds = TimeRules.parseDuration(rest) ?: return null
                return timerCall(seconds, lang)
            }
            return null
        }
        val args = linkedMapOf<String, Any?>(
            "hour" to clock.first,
            "minute" to clock.second,
            "label" to if (lang == "ar") "منبه" else "Alarm"
        )
        val allDays = if (days.isNotEmpty()) days else if (daily) (1..7).toList() else emptyList()
        if (allDays.isNotEmpty()) args["days"] = allDays
        return ToolCall("set_alarm", args)
    }

    // ---------------------------------------------------------------- timer

    private val timerVerbsAr = listOf("اضبط", "ضبط", "ظبط", "اظبط", "اعمل", "اعملي", "شغل", "ابدا", "ابدأ", "فعل", "اضف", "حط")
    private val timerNounAr = "(?:(?:ال)?(?:موقت|مؤقت|تايمر|تيمر)(?:ا)?|(?:ال)?عد\\s+(?:ال)?تنازلي)"

    private val timerEn = listOf(
        rx(
            "^$POLITE(?:(?:set|start|create|make|put|begin|run)\\s+(?:me\\s+)?(?:an?\\s+|the\\s+|my\\s+)?)?" +
                "timer\\b\\s*(?:for\\b|of\\b|in\\b|after\\b)?\\s*(.+)\$"
        ),
        rx("^$POLITE(?:set|start|create|make|put|begin|run)\\s+(?:me\\s+)?(?:an?\\s+|the\\s+)?(.+?)\\s+timer\$"),
        rx("^$POLITE(?:an?\\s+)?(.+?)\\s+timer\$"),
        rx("^$POLITE(?:(?:set|start)\\s+(?:an?\\s+)?)?countdown\\b\\s*(?:for\\b|of\\b)?\\s*(.+)\$")
    )

    private val timerAr = listOf(
        rx("^$POLITE(?:${verbs(timerVerbsAr)}\\s+(?:لي\\s+)?)?$timerNounAr\\s+(.+)\$")
    )

    private fun timer(t: String, lang: String): ToolCall? {
        val rest = firstGroup(t, if (lang == "ar") timerAr + timerEn else timerEn + timerAr) ?: return null
        val seconds = TimeRules.parseDuration(rest) ?: return null
        return timerCall(seconds, lang)
    }

    private fun timerCall(seconds: Int, lang: String) =
        ToolCall("set_timer", mapOf("seconds" to seconds, "label" to if (lang == "ar") "مؤقت" else "Timer"))

    // ---------------------------------------------------------------- settings panels

    private val panelTargetEn =
        "(wi-?fi|wi\\s+fi|wireless|internet|network|mobile\\s+data|cellular\\s+data|volume|sound)"

    private val panelEn = listOf(
        rx(
            "^$POLITE(?:open|show|launch|go\\s+to|take\\s+me\\s+to|pull\\s+up|bring\\s+up|display|turn\\s+on|turn\\s+off|" +
                "switch\\s+on|switch\\s+off|enable|disable|toggle|check)\\s+(?:the\\s+|my\\s+)?$panelTargetEn" +
                "(?:\\s+(?:settings|panel|options|menu|controls))?\$"
        ),
        rx("^$POLITE$panelTargetEn\\s+(?:settings|panel|options)\$"),
        rx(
            "^$POLITE(?:turn\\s+(?:up|down)|raise|lower|increase|decrease|reduce|adjust|change|set)\\s+" +
                "(?:the\\s+|my\\s+)?(volume|sound)(?:\\s+level)?\$"
        ),
        rx("^$POLITE(?:turn\\s+the\\s+)?(volume|sound)\\s+(?:up|down|control|settings)\$")
    )

    private val panelTargetAr =
        "((?:ال)?وا[يى]\\s?(?:ال)?فا[يى]|(?:ال)?wi-?fi|(?:ال)?" + ax("انترنت") + "|(?:ال)?نت|(?:ال)?شبك[هة]|" +
            "(?:ال)?بيانات|بيانات\\s+(?:ال)?جوال|(?:ال)?صوت|(?:مستو[يى]|حجم)\\s+(?:ال)?صوت)"

    private val panelVerbsAr = listOf(
        "افتح", "فتح", "اعرض", "وريني", "شغل", "اطفي", "اقفل", "وقف", "فعل", "عطل", "ظبط", "اضبط", "غير", "عدل",
        "ارفع", "زود", "علي", "وطي", "قلل", "خفض", "اخفض", "روح الي", "وديني الي", "خذني الي", "خدني الي"
    )

    private val panelAr = listOf(
        rx("^$POLITE${verbs(panelVerbsAr)}\\s+(?:لي\\s+)?(?:(?:" + ax("اعدادات") + "|اعدادت)\\s+)?$panelTargetAr(?:\\s+" + ax("اعدادات") + ")?\$"),
        rx("^$POLITE" + ax("اعدادات") + "\\s+$panelTargetAr\$")
    )

    private fun settingsPanel(t: String): ToolCall? {
        var target: String? = null
        for (p in panelEn + panelAr) {
            val m = p.matchEntire(t) ?: continue
            target = m.groupValues[1].lowercase()
            break
        }
        target ?: return null
        val panel = when {
            target.contains("wi") || target.contains("فاي") || target.contains("wireless") -> "wifi"
            target.contains("volume") || target.contains("sound") || target.contains("صوت") -> "volume"
            else -> "internet"
        }
        return ToolCall("open_settings_panel", mapOf("panel" to panel))
    }

    // ---------------------------------------------------------------- navigation

    private val navVerbsAr = listOf(
        "خذني", "خدني", "وديني", "اوصلني", "وصلني", "وجهني", "دلني", "روحني", "ملاحه", "اتجاهات",
        "اروح", "اذهب", "الذهاب", "توجه", "اتجه", "الطريق", "طريق"
    )

    private val navEn = listOf(
        rx(
            "^$POLITE(?:(?:start\\s+)?navigat(?:e|ion)|(?:give\\s+me\\s+|get\\s+)?directions|take\\s+me|drive\\s+me|guide\\s+me|" +
                "get\\s+me|route|show\\s+me\\s+the\\s+way|find\\s+(?:me\\s+)?(?:the\\s+)?(?:way|route)|" +
                "how\\s+(?:do|can)\\s+i\\s+get|how\\s+to\\s+get|(?:i\\s+)?(?:want|need|have)\\s+to\\s+go|let'?s\\s+go)" +
                "\\s+(?:me\\s+)?(?:to|towards)\\s+(.+)\$"
        )
    )

    private val navAr = listOf(
        rx("^$POLITE${verbs(navVerbsAr)}\\s+(?:(?:" + ax("الي") + "|نحو|ل|علي|على)\\s+)?(.+)\$"),
        rx("^$POLITE(?:ازاي|كيف|كيفيه)\\s+(?:[اأ]روح|[اأ]وصل|[اأ]رجع|[اأ]ذهب)\\s+(?:(?:" + ax("الي") + "|ل|علي|على)\\s+)?(.+)\$")
    )

    private val notDestinations = setOf("to", "الى", "إلى", "الي", "me", "there", "here", "هناك", "هنا")

    private fun navigate(t: String): ToolCall? {
        var dest = firstGroup(t, navEn + navAr) ?: return null
        if (dest.isEmpty() || words(dest).size > MAX_DESTINATION_WORDS) return null
        if (dest.lowercase() in notDestinations) return null
        if (dest.startsWith("لل") && dest.length > 3) dest = "ال" + dest.drop(2)
        return ToolCall("navigate_to", mapOf("destination" to dest))
    }

    // ---------------------------------------------------------------- calls

    private val callVerbsAr = listOf("اتصل", "كلم", "اكلم", "رن", "ارن", "اتكلم")
    private val makeVerbsAr = listOf("اعمل", "اعملي", "اجري", "سوي")

    private val callEn = listOf(
        rx("^$POLITE(?:call|phone|ring|dial|buzz)\\s+(?:up\\s+)?(.+)\$"),
        rx("^${POLITE}(?:make|place)\\s+(?:a\\s+)?(?:phone\\s+)?call\\s+(?:to|with)\\s+(.+)\$"),
        rx("^${POLITE}give\\s+(.+?)\\s+a\\s+(?:call|ring|buzz)\$")
    )

    private val callAr = listOf(
        rx("^$POLITE${verbs(callVerbsAr)}\\s+(?:(?:ب|علي|على|ع|ل|مع)\\s+)?(.+)\$"),
        rx("^$POLITE${verbs(makeVerbsAr)}\\s+(?:مكالم[هة]|اتصال)\\s+(?:(?:ب|مع|" + ax("الي") + "|ل)\\s+)?(.+)\$")
    )

    private val notNames = setOf("me", "a", "an", "the", "us", "back", "later", "someone", "somebody", "لي", "بي", "ني")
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
        if (words(target).any { it.lowercase() in setOf("and", "then", "to", "for") }) return null
        return ToolCall("make_call", mapOf("recipient_query" to target))
    }

    // ---------------------------------------------------------------- look up a contact

    private val lookUpRules = listOf(
        rx("^$POLITE(?:look\\s+up|find|search\\s+for)\\s+(.+?)(?:'s\\s+number)?\\s+in\\s+(?:my\\s+)?contacts\$"),
        rx("^$POLITE(?:what's|what\\s+is|whats)\\s+(.+?)'s\\s+(?:phone\\s+)?number\$"),
        rx("^$POLITE(?:ابحث|دور)\\s+(?:لي\\s+)?(?:عن|علي|على)\\s+(?:رقم|" + ax("جهة") + "\\s+اتصال)\\s+(.+?)(?:\\s+في\\s+" + ax("جهات") + "\\s+الاتصال)?\$"),
        rx("^$POLITE(?:هات|اعطني|اديني|وريني)\\s+(?:لي\\s+)?رقم\\s+(.+)\$"),
        rx("^رقم\\s+(.+?)\\s+(?:كام|ايه|إيه|كم)\$")
    )

    private fun lookUp(t: String): ToolCall? {
        val name = firstGroup(t, lookUpRules) ?: return null
        if (words(name).size > MAX_NAME_WORDS || name.any { it.isDigit() }) return null
        if (words(name)[0].lowercase() in setOf("a", "an", "the", "my")) return null
        return ToolCall("lookup_contact", mapOf("query" to name))
    }

    // ---------------------------------------------------------------- open an app

    private val openVerbsAr = listOf("افتح", "فتح", "شغل", "اطلق", "ادخل")

    private val openEn = listOf(
        rx("^$POLITE(?:open|launch|start|run|fire\\s+up|bring\\s+up|pull\\s+up)\\s+(?:up\\s+)?(?:the\\s+)?(.+?)(?:\\s+app(?:lication)?)?\$")
    )

    private val openAr = listOf(
        rx(
            "^$POLITE${verbs(openVerbsAr)}\\s+(?:لي\\s+)?(?:(?:" + ax("الي") + "|علي|على)\\s+)?" +
                "(?:(?:تطبيق|برنامج|ابليكيشن)\\s+)?(.+)\$"
        )
    )

    private val notAppFirst = setOf("a", "an", "my", "some", "up", "new")
    /** "شغل أغنية" asks for something to play, not for an app. */
    private val notApps = setOf("اغنيه", "اغاني", "موسيقي", "قران", "فيديو", "فيلم", "song", "music")
    private val joiners = setOf("and", "then", "to", "for", "in", "at", "ثم")

    private fun openApp(t: String): ToolCall? {
        val name = firstGroup(t, openEn + openAr) ?: return null
        val ws = words(name)
        if (name.isEmpty() || ws.size > MAX_APP_WORDS) return null
        if (name.any { it.isDigit() }) return null
        if (ws[0].lowercase() in notAppFirst || TextNormalizer.normalize(ws[0]) in notApps) return null
        if (ws.any { it.lowercase() in joiners }) return null
        return ToolCall("open_app", mapOf("app_name" to name))
    }
}
