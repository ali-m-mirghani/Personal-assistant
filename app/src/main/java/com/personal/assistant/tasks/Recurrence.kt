package com.personal.assistant.tasks

import com.personal.assistant.features.City
import com.personal.assistant.features.Prayer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

/** When a repeating or prayer-anchored reminder comes next (idea 37). Pure. */
object Recurrence {
    /** The moment of prayer [index] on a date, or null when unknown. */
    fun interface PrayerTimes {
        fun at(index: Int, date: LocalDate): Instant?
    }

    fun prayerTimes(city: City, method: String) = PrayerTimes { index, date ->
        var previous: LocalDateTime? = null
        var found: LocalDateTime? = null
        Prayer.times(city, date, method).forEachIndexed { i, text ->
            val p = text.split(':')
            if (p.size != 2 || i > index) return@forEachIndexed
            var at = date.atTime(p[0].toInt(), p[1].toInt())
            if (previous?.let { at.isBefore(it) } == true) at = at.plusDays(1)
            previous = at
            if (i == index) found = at
        }
        found?.atZone(ZoneId.of(city.zone))?.toInstant()
    }

    /** Day 29 to 31 falls on the last day of a shorter month. */
    fun monthly(day: Int, minuteOfDay: Int, after: ZonedDateTime): ZonedDateTime {
        var month = YearMonth.from(after)
        while (true) {
            val date = month.atDay(minOf(day, month.lengthOfMonth()))
            val at = date.atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(after.zone)
            if (at.isAfter(after)) return at
            month = month.plusMonths(1)
        }
    }

    /** The first time after [after] at prayer + offset. [weekly] keeps the weekday of [weekOf]. */
    fun prayer(index: Int, offset: Int, times: PrayerTimes, after: ZonedDateTime, weekOf: LocalDate? = null): Long? {
        for (d in -1L..15L) {
            val date = after.toLocalDate().plusDays(d)
            if (weekOf != null && date.dayOfWeek != weekOf.dayOfWeek) continue
            val at = times.at(index, date)?.plusSeconds(offset * 60L) ?: continue
            if (at.isAfter(after.toInstant())) return at.toEpochMilli()
        }
        return null
    }

    /** Null for a reminder that does not repeat. */
    fun next(task: Task, now: ZonedDateTime, times: PrayerTimes? = null): Long? {
        if (task.monthDay > 0) return monthly(task.monthDay, task.offset, now).toInstant().toEpochMilli()
        if (task.everyDays <= 0) return null
        var at = Instant.ofEpochMilli(task.atMillis).atZone(now.zone)
        if (task.prayer >= 0 && times != null) {
            val week = if (task.everyDays == 7) at.toLocalDate() else null
            prayer(task.prayer, task.offset, times, now, week)?.let { return it }
        }
        while (!at.isAfter(now)) at = at.plusDays(task.everyDays.toLong())
        return at.toInstant().toEpochMilli()
    }
}
