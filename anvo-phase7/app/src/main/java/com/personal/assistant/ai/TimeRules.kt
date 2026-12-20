package com.personal.assistant.ai

import com.personal.assistant.lang.TextNormalizer

/**
 * Time language of the rule router (phase 6): clock times, durations and recurrence, in Arabic
 * (Modern Standard and Egyptian) and English. Pure Kotlin, no clock: everything is relative to
 * the words themselves, so "after 20 minutes" becomes a duration, never a wall-clock time.
 * Precision over coverage: anything that is not a clean time or duration returns null.
 */
object TimeRules {

    /** Arabic word as a regex: tolerates hamza forms, alef maksura and teh marbuta spelling. */
    internal fun ax(word: String): String = buildString {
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

    private fun words(s: String): List<String> = s.split(' ').filter { it.isNotEmpty() }

    /** Arabic normalization, Western digits, lower case, single spaces. */
    private fun prep(raw: String): String =
        TextNormalizer.normalizeArabic(TextNormalizer.toWesternDigits(raw)).lowercase().trim()
            .replace(Regex("\\s+"), " ")

    // ================================================================ clock time

    /** Hour words, keys already in [TextNormalizer.normalizeArabic] form. */
    private val hourWords: Map<String, Int> = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
        "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
        "واحده" to 1, "واحد" to 1, "اتنين" to 2, "اثنين" to 2, "تلاته" to 3, "ثلاثه" to 3, "تلات" to 3, "ثلاث" to 3,
        "اربعه" to 4, "اربع" to 4, "خمسه" to 5, "خمس" to 5, "سته" to 6, "ست" to 6, "سبعه" to 7, "سبع" to 7,
        "ثمانيه" to 8, "تمانيه" to 8, "ثمان" to 8, "تمان" to 8, "تسعه" to 9, "تسع" to 9, "عشره" to 10, "عشر" to 10,
        "احداشر" to 11, "حداشر" to 11, "اتناشر" to 12, "اثناشر" to 12
    )

    private val PERIOD: String = "(?:(?:في\\s+)?(?:" + listOf(
        "بعد الظهر", "بعد الضهر", "بعد العصر",
        "صباحا", "صباح", "الصبح", "صبحا", "فجرا", "الفجر",
        "مساء", "المساء", "المسا", "عصرا", "العصر", "المغرب", "العشاء",
        "ظهرا", "الظهر", "ضهرا", "الضهر",
        "ليلا", "بالليل", "الليل", "بليل"
    ).joinToString("|") + ")|am|pm|a\\.m\\.?|p\\.m\\.?)"

    private enum class Period { NONE, AM, PM, NOON, NIGHT }

    private fun periodOf(p: String?): Period {
        val s = (p ?: "").lowercase().replace(".", "").replace("في ", "").trim()
        return when {
            s.isEmpty() -> Period.NONE
            s == "am" || s.contains("صبح") || s.contains("فجر") -> Period.AM
            s == "pm" || s.contains("مس") || s.contains("عصر") || s.contains("مغرب") ||
                s.contains("عشاء") || s.startsWith("بعد") -> Period.PM
            s.contains("ظهر") || s.contains("ضهر") -> Period.NOON
            s.contains("ليل") -> Period.NIGHT
            else -> Period.NONE
        }
    }

    private val timePrefix: String =
        "(?:at\\s+|for\\s+|to\\s+|by\\s+|" + ax("الساعة") + "\\s+|" + ax("ساعة") +
            "\\s+|عند\\s+|على\\s+|علي\\s+|في\\s+|ع\\s+)?"

    private val FRAC = "(نص|نصف|ربع|ثلث|تلت|\\d{1,2})"
    private val MIN_UNIT = "(?:\\s*(?:دقيقه|دقايق|دقائق))?"
    private val ALA = ax("الا")

    private val timeMain =
        rx("^$timePrefix(\\d{1,2})(?:[:.](\\d{2})|\\s+(thirty|fifteen|forty[ -]?five))?(?:\\s*($PERIOD))?\$")
    private val timeFracAr =
        rx("^$timePrefix(\\d{1,2})(?:\\s*(و)\\s*|\\s+($ALA)\\s+)$FRAC$MIN_UNIT(?:\\s*($PERIOD))?\$")
    private val timePastToEn =
        rx("^(half|quarter|\\d{1,2})\\s+(past|after|to|till|before)\\s+(\\d{1,2})(?:\\s*($PERIOD))?\$")
    private val timeSpecial =
        rx("^(?:at\\s+|for\\s+|by\\s+|" + ax("الساعة") + "\\s+|عند\\s+|في\\s+)?" +
            "(noon|midday|midnight|منتصف الليل|نص الليل|الظهر|الضهر)\$")
    private val dayPartEn = rx("^(.*?)\\s+in\\s+the\\s+(morning|afternoon|evening)\$")

    /** Hour and minute (24 hour clock) from the words after "alarm", or null if they are not a clean time. */
    fun parseClock(raw: String): Pair<Int, Int>? {
        var r = prep(raw)
        if (r.isEmpty()) return null
        r = r.replace("o'clock", "").replace("oclock", "").replace(Regex("\\s+"), " ").trim()
        dayPartEn.matchEntire(r)?.let {
            r = it.groupValues[1] + if (it.groupValues[2] == "morning") " am" else " pm"
        }
        val ahead = "(?=\\s+(?:past|after|to|till|before)\\b)"
        r = r.replace(Regex("\\btwenty[ -]?(?:five|5)\\b$ahead"), "25")
            .replace(Regex("\\btwenty\\b$ahead"), "20")
        r = r.replace(Regex("\\bforty[ -]?five\\b"), "fortyfive")
        r = words(r).joinToString(" ") { hourWords[it]?.toString() ?: it }

        timeSpecial.matchEntire(r)?.let {
            val w = it.groupValues[1]
            return if (w == "midnight" || w.contains("الليل")) 0 to 0 else 12 to 0
        }
        timeMain.matchEntire(r)?.let {
            val minute = when {
                it.groupValues[2].isNotEmpty() -> it.groupValues[2].toInt()
                it.groupValues[3].isNotEmpty() -> if (it.groupValues[3].startsWith("th")) 30 else if (it.groupValues[3].startsWith("f") && it.groupValues[3].length == 7) 15 else 45
                else -> 0
            }
            return at(it.groupValues[1].toInt(), minute, it.groupValues[4])
        }
        timeFracAr.matchEntire(r)?.let {
            val hour = it.groupValues[1].toInt()
            val frac = it.groupValues[4].let { f ->
                when (f) {
                    "نص", "نصف" -> 30
                    "ربع" -> 15
                    "ثلث", "تلت" -> 20
                    else -> f.toInt()
                }
            }
            if (frac < 1 || frac > 59) return null
            return if (it.groupValues[2] == "و") at(hour, frac, it.groupValues[5])
            else beforeHour(hour, frac, it.groupValues[5])
        }
        timePastToEn.matchEntire(r)?.let {
            val frac = when (val f = it.groupValues[1]) {
                "half" -> 30
                "quarter" -> 15
                else -> f.toInt()
            }
            if (frac < 1 || frac > 59) return null
            val hour = it.groupValues[3].toInt()
            return if (it.groupValues[2] in setOf("past", "after")) at(hour, frac, it.groupValues[4])
            else beforeHour(hour, frac, it.groupValues[4])
        }
        return null
    }

    /** "N to H": the previous hour, (60 - N) minutes. The hour is on the 12 hour face. */
    private fun beforeHour(hour: Int, minutesBefore: Int, period: String): Pair<Int, Int>? {
        if (hour < 1 || hour > 12) return null
        return at(if (hour == 1) 12 else hour - 1, 60 - minutesBefore, period)
    }

    private fun at(hour: Int, minute: Int, period: String): Pair<Int, Int>? {
        if (minute > 59) return null
        val h = to24(hour, periodOf(period)) ?: return null
        return h to minute
    }

    private fun to24(h: Int, p: Period): Int? {
        if (h > 23) return null
        if (p == Period.NONE) return h
        if (h > 12) return null
        return when (p) {
            Period.AM -> h % 12
            Period.PM -> if (h == 12) 12 else h + 12
            Period.NOON -> if (h in 1..5) h + 12 else h
            Period.NIGHT -> if (h == 12) 0 else if (h in 6..11) h + 12 else h
            Period.NONE -> h
        }
    }

    // ================================================================ durations

    private val numberWords: Map<String, Int> = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
        "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13,
        "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18,
        "nineteen" to 19, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60,
        "ninety" to 90,
        "واحد" to 1, "واحده" to 1, "اثنين" to 2, "اتنين" to 2, "ثلاث" to 3, "ثلاثه" to 3, "تلات" to 3, "تلاته" to 3,
        "اربع" to 4, "اربعه" to 4, "خمس" to 5, "خمسه" to 5, "ست" to 6, "سته" to 6, "سبع" to 7, "سبعه" to 7,
        "ثمان" to 8, "ثماني" to 8, "ثمانيه" to 8, "تمان" to 8, "تمانيه" to 8, "تسع" to 9, "تسعه" to 9,
        "عشر" to 10, "عشره" to 10, "خمستاشر" to 15, "خمسطاشر" to 15,
        "عشرين" to 20, "عشرون" to 20, "ثلاثين" to 30, "تلاتين" to 30, "اربعين" to 40, "خمسين" to 50, "ستين" to 60
    )

    private val enTens = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "ninety" to 90)
    private val enUnits = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9
    )
    private val arTens = setOf(20.0, 30.0, 40.0, 50.0, 60.0)

    private val unitSeconds: Map<String, Int> = mapOf(
        "h" to 3600, "hr" to 3600, "hrs" to 3600, "hour" to 3600, "hours" to 3600,
        "m" to 60, "min" to 60, "mins" to 60, "minute" to 60, "minutes" to 60,
        "s" to 1, "sec" to 1, "secs" to 1, "second" to 1, "seconds" to 1,
        "ساعه" to 3600, "ساعات" to 3600,
        "دقيقه" to 60, "دقائق" to 60, "دقايق" to 60,
        "ثانيه" to 1, "ثواني" to 1, "ثوان" to 1
    )

    /** Singular units that mean "one of them" when they stand alone, and the dual forms. */
    private val singularUnits = setOf("hour", "minute", "second", "ساعه", "دقيقه", "ثانيه")
    private val dualUnits: Map<String, Int> = mapOf("ساعتين" to 3600, "دقيقتين" to 60, "ثانيتين" to 1)

    private val fractions: Map<String, Double> = mapOf(
        "half" to 0.5, "quarter" to 0.25, "نص" to 0.5, "نصف" to 0.5, "ربع" to 0.25, "ثلث" to 1.0 / 3, "تلت" to 1.0 / 3
    )

    private val connectors = setOf("and", "و")
    private val articles = setOf("a", "an")
    private val digitThenLetter = Regex("(\\d)(?=[^\\d\\s.,])")
    private val letterThenDigit = Regex("(?<=[a-z\\u0600-\\u06FF])(?=\\d)")
    private val durationPrefix =
        Regex("^(?:(?:for|of|in|after|within)\\s+|(?:لمده|مده|بعد)\\s+|ل(?=\\d))")

    private val knownWords: Set<String> by lazy {
        numberWords.keys + unitSeconds.keys + fractions.keys + dualUnits.keys + connectors
    }

    /** Total seconds, or null when the words are not a clean duration or the total is not positive. */
    fun parseDuration(raw: String): Int? {
        var r = prep(raw)
        r = r.replace(Regex("(?<!\\d),|,(?!\\d)|،"), " ").replace('-', ' ')
        r = durationPrefix.replace(r, "").trim()
        if (r.isEmpty()) return null
        r = digitThenLetter.replace(r, "$1 ")
        r = letterThenDigit.replace(r, " ")

        val toks = ArrayList<String>()
        for (t in words(r)) {
            if (t.length > 1 && t.startsWith("و") && t !in knownWords) {
                toks.add("و")
                toks.add(t.drop(1))
            } else {
                toks.add(t)
            }
        }

        var total = 0.0
        var lastUnit = 0.0
        var i = 0
        while (i < toks.size) {
            val tok = toks[i]
            if (tok in connectors) {
                i++
                continue
            }
            val frac = fractions[tok]
            val dual = dualUnits[tok]
            val unitAlone = unitSeconds[tok]
            when {
                dual != null -> {
                    total += 2.0 * dual
                    lastUnit = dual.toDouble()
                    i++
                }
                frac != null -> {
                    var j = i + 1
                    while (j < toks.size && (toks[j] in articles || toks[j] == "of")) j++
                    val u = toks.getOrNull(j)?.let { unitSeconds[it] }
                    if (u != null && toks[j] in singularUnits) {
                        total += frac * u
                        lastUnit = u.toDouble()
                        i = j + 1
                    } else if (lastUnit > 0.0 && j >= toks.size) {
                        total += frac * lastUnit
                        lastUnit = 0.0
                        i = j
                    } else {
                        return null
                    }
                }
                tok in articles -> {
                    val next = toks.getOrNull(i + 1) ?: return null
                    val u = unitSeconds[next]
                    if (u != null && next in singularUnits) {
                        total += u
                        lastUnit = u.toDouble()
                        i += 2
                    } else if (next in fractions) {
                        i++ // "and a half": the fraction is read on the next round
                    } else {
                        return null
                    }
                }
                unitAlone != null && tok in singularUnits -> {
                    total += unitAlone
                    lastUnit = unitAlone.toDouble()
                    i++
                }
                else -> {
                    val (n, used) = readNumber(toks, i) ?: return null
                    val unitTok = toks.getOrNull(i + used)?.trimEnd('.') ?: return null
                    val mult = unitSeconds[unitTok] ?: return null
                    total += n * mult
                    lastUnit = mult.toDouble()
                    i += used + 1
                }
            }
        }
        if (total <= 0.0 || total > Int.MAX_VALUE.toDouble()) return null
        return total.toInt()
    }

    /** A number at [i]: digits, a number word, "forty five", or Arabic "خمسة وعشرين". Returns value and tokens used. */
    private fun readNumber(toks: List<String>, i: Int): Pair<Double, Int>? {
        val tok = toks[i]
        enTens[tok]?.let { tens ->
            val unit = toks.getOrNull(i + 1)?.let { enUnits[it] }
            if (unit != null && toks.getOrNull(i + 2)?.trimEnd('.') in unitSeconds) return (tens + unit).toDouble() to 2
        }
        val n = tok.replace(',', '.').toDoubleOrNull() ?: numberWords[tok]?.toDouble() ?: return null
        if (n < 10.0 && toks.getOrNull(i + 1) == "و") {
            val tens = toks.getOrNull(i + 2)?.let { numberWords[it]?.toDouble() }
            if (tens != null && tens in arTens && toks.getOrNull(i + 3)?.trimEnd('.') in unitSeconds) return (n + tens) to 3
        }
        return n to 1
    }

    // ================================================================ recurrence

    /** java.util.Calendar numbering: 1 = Sunday ... 7 = Saturday. */
    private val dayNumbersEn = mapOf(
        "sun" to 1, "mon" to 2, "tues" to 3, "wednes" to 4, "thurs" to 5, "fri" to 6, "satur" to 7
    )

    private val DAY_EN = "(?:sun|mon|tues|wednes|thurs|fri|satur)day"
    private val DAY_EN_LIST = "$DAY_EN" + "s?(?:\\s*(?:,|and|&)\\s*$DAY_EN" + "s?)*"
    private val DAY_EN_LIST_PLURAL = "${DAY_EN}s(?:\\s*(?:,|and|&)\\s*${DAY_EN}s?)*"
    private val RECUR_EN =
        "(?:every\\s*day|everyday|daily|each\\s+day|(?:every|each)\\s+$DAY_EN_LIST|on\\s+$DAY_EN_LIST_PLURAL)"

    private val DAY_AR = "(?:ال)?(?:اربعاء|اربعا|اربع|ثلاثاء|ثلاثا|تلات|ثلاث|اثنين|اتنين|احد|خميس|جمعه|سبت)"
    private val DAY_AR_LIST = "$DAY_AR(?:\\s*و\\s*$DAY_AR)*"
    private val RECUR_AR =
        "(?:كل\\s+(?:يوم\\s+)?$DAY_AR_LIST|كل\\s+يوم|كل\\s+(?:ال)?ايام(?:\\s+(?:ال)?اسبوع)?|يوميا|يومي)"

    private val prefixEn = rx("^($RECUR_EN)\\s+(.+)\$")
    private val suffixEn = rx("^(.+?)\\s+($RECUR_EN)\$")
    private val prefixAr = rx("^($RECUR_AR)\\s+(.+)\$")
    private val suffixAr = rx("^(.+?)\\s+($RECUR_AR)\$")
    private val dayEnFind = rx("(sun|mon|tues|wednes|thurs|fri|satur)day")
    private val dayArFind = rx("اربعاء|اربعا|اربع|ثلاثاء|ثلاثا|تلات|ثلاث|اثنين|اتنين|احد|خميس|جمعه|سبت")

    private fun dayNumberAr(w: String): Int = when (w) {
        "احد" -> 1
        "اثنين", "اتنين" -> 2
        "ثلاثاء", "ثلاثا", "تلات", "ثلاث" -> 3
        "اربعاء", "اربعا", "اربع" -> 4
        "خميس" -> 5
        "جمعه" -> 6
        else -> 7
    }

    /**
     * Takes a recurrence phrase ("every day", "كل يوم", "every Monday", "كل خميس") off the start or end
     * of [raw]. Returns the remaining words and the days (Calendar numbering, empty if there is none).
     * "Weekdays" and "weekend" are not handled on purpose: they differ between countries.
     */
    fun splitRecurrence(raw: String): Pair<String, List<Int>> {
        val r = prep(raw)
        val en = (prefixEn.matchEntire(r)?.let { it.groupValues[2] to it.groupValues[1] }
            ?: suffixEn.matchEntire(r)?.let { it.groupValues[1] to it.groupValues[2] })
        if (en != null) {
            val days = dayEnFind.findAll(en.second).map { dayNumbersEn.getValue(it.groupValues[1]) }.toSortedSet().toList()
            return en.first to days.ifEmpty { (1..7).toList() }
        }
        val ar = (prefixAr.matchEntire(r)?.let { it.groupValues[2] to it.groupValues[1] }
            ?: suffixAr.matchEntire(r)?.let { it.groupValues[1] to it.groupValues[2] })
        if (ar != null) {
            val days = dayArFind.findAll(ar.second).map { dayNumberAr(it.value) }.toSortedSet().toList()
            return ar.first to days.ifEmpty { (1..7).toList() }
        }
        return r to emptyList()
    }
}
