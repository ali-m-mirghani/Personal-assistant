package com.personal.assistant.desktop

import com.personal.assistant.ai.DefaultRuleRouter
import com.personal.assistant.features.Calculator
import com.personal.assistant.features.Hijri
import com.personal.assistant.features.Prayer
import com.personal.assistant.features.number
import com.personal.assistant.features.westernDigits
import com.personal.assistant.lang.LanguageDetector
import java.time.LocalDate
import java.time.ZoneId

/** What the window can answer with no model: only things the shared logic already does. */
object Answers {
    private val prayerWords = listOf("صلاة", "الصلاة", "مواقيت", "prayer")
    private val dateWords = listOf("التاريخ", "تاريخ اليوم", "الهجري", "date", "today", "hijri")
    private val prayerNamesAr = listOf("الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء")
    private val prayerNamesEn = listOf("Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha")

    /** The exact answer the shared logic has for [input], or null when it takes a model. */
    fun known(input: String, today: LocalDate? = null): String? {
        val text = input.trim()
        val ar = arabic(text)
        return prayer(text, ar, today) ?: date(text, ar, today) ?: sum(text) ?: command(text, ar)
    }

    fun noModel(input: String): String =
        if (arabic(input)) "لم يُحمَّل نموذج بعد. اضغط «اختر نموذجاً»، أو جرّب: «25 * 4»، «صلاة بغداد»، «التاريخ»."
        else "No model is loaded yet. Choose one, or try: \"25 * 4\", \"prayer baghdad\", \"date\"."

    private fun arabic(text: String) = LanguageDetector.detect(text, if (Lang.english) "en" else "ar") == "ar"

    private fun prayer(text: String, ar: Boolean, today: LocalDate?): String? {
        val lower = text.lowercase()
        if (prayerWords.none { it in lower }) return null
        // The longest name wins, so that a short name inside a longer one is not taken for it.
        val found = Prayer.cities.flatMap { city -> city.names.map { it to city } }
            .filter { it.first in lower }.maxByOrNull { it.first.length }?.second
            ?: return if (ar) "اكتب المدينة، مثل: صلاة بغداد" else "Name the city, e.g. prayer baghdad"
        val day = today ?: LocalDate.now(ZoneId.of(found.zone))
        val names = if (ar) prayerNamesAr else prayerNamesEn
        val city = if (ar) found.names.first() else found.names.last()
        return city + "\n" + Prayer.times(found, day).mapIndexed { i, t -> "${names[i]}  $t" }.joinToString("\n")
    }

    private fun date(text: String, ar: Boolean, today: LocalDate?): String? {
        if (text.lowercase().trimEnd('?', '؟') !in dateWords) return null
        val day = today ?: LocalDate.now()
        return "$day\n" + Hijri.text(day, 0, ar)
    }

    private fun sum(text: String): String? {
        val expression = westernDigits(text).removePrefix("احسب").trim().trimEnd('=', '?', '؟')
        return Calculator.evaluate(expression)?.let { number(it) }
    }

    /** A command the rules understand. It is only shown: these are the phone's commands. */
    private fun command(text: String, ar: Boolean): String? {
        val call = DefaultRuleRouter.match(text) ?: return null
        val details = call.args.entries.joinToString("\n") { "${it.key}: ${it.value}" }
        val head = if (ar) "فهمت الأمر، لكنه غير متاح على الحاسوب:" else "Understood, but it is not available on the computer:"
        return "$head\n${call.name}\n$details"
    }
}
