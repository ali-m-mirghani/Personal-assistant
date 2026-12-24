package com.personal.assistant.features

import java.time.LocalDate
import java.time.MonthDay
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.time.temporal.ChronoUnit

/** The Hijri calendar (idea 39): Umm al-Qura from java.time, offline. [adjust] moves the day by -2..2 for local sighting. */
object Hijri {
    data class Day(val year: Int, val month: Int, val day: Int)

    enum class Occasion(val month: Int, val day: Int, val ar: String, val en: String) {
        RAMADAN(9, 1, "رمضان", "Ramadan"),
        FITR(10, 1, "عيد الفطر", "Eid al-Fitr"),
        ARAFAH(12, 9, "يوم عرفة", "Day of Arafah"),
        ADHA(12, 10, "عيد الأضحى", "Eid al-Adha")
    }

    private val monthsAr = listOf(
        "محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
        "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
    )
    private val monthsEn = listOf(
        "Muharram", "Safar", "Rabi al-Awwal", "Rabi al-Thani", "Jumada al-Ula", "Jumada al-Akhira",
        "Rajab", "Shaban", "Ramadan", "Shawwal", "Dhu al-Qadah", "Dhu al-Hijjah"
    )

    fun of(date: LocalDate, adjust: Int = 0): Day {
        val h = HijrahDate.from(date.plusDays(adjust.coerceIn(-2, 2).toLong()))
        return Day(h.get(ChronoField.YEAR), h.get(ChronoField.MONTH_OF_YEAR), h.get(ChronoField.DAY_OF_MONTH))
    }

    fun text(date: LocalDate, adjust: Int, arabic: Boolean): String {
        val d = of(date, adjust)
        return if (arabic) "${d.day} ${monthsAr[d.month - 1]} ${d.year} هـ" else "${d.day} ${monthsEn[d.month - 1]} ${d.year} AH"
    }

    /** The next civil date of [occasion], today included. */
    fun next(occasion: Occasion, today: LocalDate, adjust: Int = 0): LocalDate {
        val shift = adjust.coerceIn(-2, 2).toLong()
        fun inYear(year: Int) = LocalDate.from(HijrahDate.of(year, occasion.month, occasion.day)).minusDays(shift)
        val year = of(today, adjust).year
        return inYear(year).takeIf { !it.isBefore(today) } ?: inYear(year + 1)
    }

    fun daysUntil(occasion: Occasion, today: LocalDate, adjust: Int = 0): Long =
        ChronoUnit.DAYS.between(today, next(occasion, today, adjust))

    fun inDays(days: Long, arabic: Boolean): String = when {
        days == 0L -> if (arabic) "اليوم" else "today"
        days == 1L -> if (arabic) "غداً" else "tomorrow"
        !arabic -> "in $days days"
        days == 2L -> "بعد يومين"
        days % 100 in 3..10 -> "بعد $days أيام"
        days % 100 in 11..99 -> "بعد $days يوماً"
        else -> "بعد $days يوم"
    }
}

data class Birthday(val name: String, val date: MonthDay)

/** Birthdays of the phone's contacts. Read when asked, never stored and never sent anywhere. */
interface BirthdaySource {
    fun hasAccess(): Boolean
    fun openAccessSettings()
    fun all(): List<Birthday>
}

object Birthdays {
    private val iso = Regex("^(?:\\d{4}-|--)(\\d{1,2})-?(\\d{1,2})(?!\\d).*")
    private val compact = Regex("^\\d{4}(\\d{2})(\\d{2})$")
    private val dayFirst = Regex("^(\\d{1,2})[/.](\\d{1,2})[/.]\\d{4}$")

    /** The month and day of a contact's birthday text; the year is not needed. */
    fun parse(text: String): MonthDay? {
        val t = text.trim()
        val (month, day) = (iso.matchEntire(t) ?: compact.matchEntire(t))?.destructured?.let { (m, d) -> m to d }
            ?: dayFirst.matchEntire(t)?.destructured?.let { (d, m) -> m to d }
            ?: return null
        return runCatching { MonthDay.of(month.toInt(), day.toInt()) }.getOrNull()
    }

    /** 29 February falls on the 28th in common years. */
    fun next(date: MonthDay, today: LocalDate): LocalDate =
        date.atYear(today.year).takeIf { !it.isBefore(today) } ?: date.atYear(today.year + 1)

    /** Name and days left, the closest first. */
    fun upcoming(all: List<Birthday>, today: LocalDate): List<Pair<Birthday, Long>> =
        all.distinct().map { it to ChronoUnit.DAYS.between(today, next(it.date, today)) }
            .sortedWith(compareBy({ it.second }, { it.first.name }))
}
