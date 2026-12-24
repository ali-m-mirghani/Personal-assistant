package com.personal.assistant.features

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

enum class AdhanProblem { NONE, NO_CITY, NO_NOTIFICATIONS, INEXACT }

/** The alert settings, as the typed commands change them. */
interface AdhanSwitch {
    fun enable(on: Boolean): AdhanProblem
    /** Above 0 also turns the alerts on; 0 only drops the early one. */
    fun before(minutes: Int): AdhanProblem
}

/** Which adhan alert comes next (idea 56). */
object PrayerAlerts {
    /** Indexes into [Prayer.times]; sunrise (1) is not a prayer. */
    val PRAYERS = listOf(0, 2, 3, 4, 5)
    const val MAX_BEFORE = 30

    /** [early]: minutes ahead of the prayer, 0 for the alert at its time. */
    data class Alert(val atMillis: Long, val prayer: Int, val early: Int)

    /** The first alert strictly after [after]: one at each chosen prayer, and one [before] minutes ahead of it. */
    fun next(city: City, method: String, prayers: Set<Int>, before: Int, after: Instant): Alert? {
        val zone = ZoneId.of(city.zone)
        val today = after.atZone(zone).toLocalDate()
        val found = ArrayList<Alert>()
        for (offset in -1L..2L) {
            val date = today.plusDays(offset)
            var previous: LocalDateTime? = null
            Prayer.times(city, date, method).forEachIndexed { i, time ->
                val parts = time.split(':')
                if (parts.size != 2) return@forEachIndexed
                var at = date.atTime(parts[0].toInt(), parts[1].toInt())
                // Isha can fall after midnight in northern summers.
                if (previous?.let { at.isBefore(it) } == true) at = at.plusDays(1)
                previous = at
                if (i !in prayers || i !in PRAYERS) return@forEachIndexed
                val millis = at.atZone(zone).toInstant().toEpochMilli()
                found.add(Alert(millis, i, 0))
                val early = before.coerceIn(0, MAX_BEFORE)
                if (early > 0) found.add(Alert(millis - early * 60_000L, i, early))
            }
        }
        return found.filter { it.atMillis > after.toEpochMilli() }.minByOrNull { it.atMillis }
    }
}
