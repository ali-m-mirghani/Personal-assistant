package com.personal.assistant

import com.personal.assistant.features.Birthday
import com.personal.assistant.features.Birthdays
import com.personal.assistant.features.ChatExport
import com.personal.assistant.features.Hijri
import com.personal.assistant.features.Prayer
import com.personal.assistant.features.PrayerAlerts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay

class OccasionsTest {
    private val today = LocalDate.parse("2026-12-23")

    @Test fun hijriDatesAndCountdown() {
        val ramadan = Hijri.next(Hijri.Occasion.RAMADAN, today)
        assertEquals(Hijri.Day(1448, 9, 1), Hijri.of(ramadan))
        assertEquals(0L, Hijri.daysUntil(Hijri.Occasion.RAMADAN, ramadan))
        assertTrue(Hijri.next(Hijri.Occasion.RAMADAN, ramadan.plusDays(1)).isAfter(ramadan.plusDays(300)))
        // A day ahead on the calendar brings the feast a civil day sooner.
        assertEquals(ramadan.minusDays(1), Hijri.next(Hijri.Occasion.RAMADAN, today, 1))
        assertEquals("بعد 3 أيام", Hijri.inDays(3, true))
        assertEquals("بعد 20 يوماً", Hijri.inDays(20, true))
    }

    @Test fun birthdays() {
        assertEquals(MonthDay.of(5, 20), Birthdays.parse("1990-05-20"))
        assertEquals(MonthDay.of(5, 20), Birthdays.parse("--05-20"))
        assertEquals(MonthDay.of(5, 20), Birthdays.parse("20/05/1990"))
        assertNull(Birthdays.parse("1990-13-01"))
        assertEquals(LocalDate.parse("2027-02-28"), Birthdays.next(MonthDay.of(2, 29), today))
        val list = Birthdays.upcoming(listOf(Birthday("b", MonthDay.of(1, 1)), Birthday("a", MonthDay.of(12, 23))), today)
        assertEquals(listOf("a" to 0L, "b" to 9L), list.map { it.first.name to it.second })
    }

    @Test fun nextAlert() {
        val city = Prayer.find("khartoum")!!
        val start = Instant.parse("2026-12-22T22:00:00Z") // midnight in Khartoum
        val fajr = PrayerAlerts.next(city, city.method, PrayerAlerts.PRAYERS.toSet(), 0, start)!!
        assertEquals(0, fajr.prayer)
        val early = PrayerAlerts.next(city, city.method, setOf(0), 10, start)!!
        assertEquals(10, early.early)
        assertEquals(fajr.atMillis - 600_000, early.atMillis)
        // After the early alert comes the prayer, after the prayer the next day.
        assertEquals(fajr, PrayerAlerts.next(city, city.method, setOf(0), 10, Instant.ofEpochMilli(early.atMillis)))
        val later = PrayerAlerts.next(city, city.method, setOf(0), 0, Instant.ofEpochMilli(fajr.atMillis))!!
        assertTrue(later.atMillis - fajr.atMillis in 23 * 3600_000L..25 * 3600_000L)
        assertNull(PrayerAlerts.next(city, city.method, emptySet(), 10, start))
    }

    @Test fun exportKeepsPrivateThingsOut() {
        assertEquals("صرفت ••• على القهوة", ChatExport.clean("صرفت 50 على القهوة", true, true))
        assertEquals("Calling •••", ChatExport.clean("Calling +249 91 234 5678", false, false))
        val summary = "Good morning. Today is 2026-12-23\nBattery: 50%.\nNotifications:\nMail: 3"
        assertEquals("Good morning. Today is 2026-12-23\nBattery: 50%.", ChatExport.clean(summary, false, false))
        val md = ChatExport.markdown(listOf(ChatExport.Entry(true, "a\nb")), false, "2026-12-23")
        assertTrue(md.contains("**Me:**\n\na  \nb"))
    }
}
