package com.personal.assistant

import com.personal.assistant.features.Prayer
import com.personal.assistant.tasks.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.ZonedDateTime

class SmartRemindersTest {
    private val now = ZonedDateTime.parse("2027-01-31T10:00:00+02:00[Africa/Cairo]")
    private fun add(text: String) = SmartReminders.parse(text, now) as SmartCommand.Add

    @Test fun relativeTimesBecomeReminders() {
        assertEquals(now.plusHours(1), add("ذكرني بعد ساعة أن أذاكر").at)
        assertEquals(now.plusMinutes(10), add("remind me in 10 minutes to call mom").at)
        assertNull(SmartReminders.parse("ذكرني غداً الساعة 5 مساءً أن أتصل بأمي", now))
        assertNull(SmartReminders.parse("اضبط منبه الساعة 7", now))
    }

    @Test fun cardThenStore() {
        val store = TaskStore(Files.createTempFile("s", "txt").toFile())
        val scheduler = object : TaskScheduler {
            override fun schedule(task: Task) {}
            override fun cancel(task: Task) {}
            override fun canNotify() = true
            override fun openNotificationSettings() {}
        }
        val actions = com.personal.assistant.ui.LocalActions(null, null, tasks = store, scheduler = scheduler, clock = { now })
        for (text in listOf("ذكرني يوم 5 من كل شهر أن أدفع", "ذكرني كل يوم الساعة 9 أن آخذ الدواء", "ذكرني بعد ساعة أن أذاكر")) {
            val card = (actions.plan(text) as com.personal.assistant.ui.LocalActions.Step.Confirm).card
            actions.run(card.call)
        }
        assertEquals(setOf(5, 0), store.all().map { it.monthDay }.toSet())
        assertEquals(3, store.all().size)
        assertEquals(1, store.all().count { it.kind == TaskKind.MEDICINE })
    }

    @Test fun prayer() {
        val a = add("ذكرني قبل المغرب بعشر دقائق أن أجهز الإفطار").draft
        assertEquals(4, a.prayer); assertEquals(-10, a.offset); assertEquals(0, a.everyDays)
        val b = add("ذكرني كل يوم بعد صلاة العشاء بربع ساعة أن أقرأ").draft
        assertEquals(5, b.prayer); assertEquals(15, b.offset); assertEquals(1, b.everyDays)
        assertEquals(-10, add("remind me 10 minutes before maghrib to set the table").draft.offset)
        assertEquals(0, add("ذكرني قبل الفجر أن أتسحر").draft.offset)
        val times = Recurrence.prayerTimes(Prayer.find("cairo")!!, "egypt")
        val at = Recurrence.prayer(4, -10, times, now)!!
        assertTrue(at > now.toInstant().toEpochMilli())
        val next = Recurrence.next(Task(1, at, "x", 1, prayer = 4, offset = -10), now.plusDays(1), times)!!
        assertEquals(times.at(4, now.toLocalDate().plusDays(1))!!.toEpochMilli() - 600_000, next)
    }

    @Test fun monthlyUsesTheLastDayOfShortMonths() {
        val a = add("ذكرني يوم 31 من كل شهر أن أدفع الإيجار")
        assertEquals(31, a.draft.monthDay)
        assertEquals("2027-02-28T09:00", Recurrence.monthly(31, 540, now).toLocalDateTime().toString())
        assertEquals("2028-02-29T09:00", Recurrence.monthly(30, 540, now.plusYears(1)).toLocalDateTime().toString())
        assertEquals(5, add("remind me every month on day 5 to pay rent").draft.monthDay)
    }

    @Test fun clockStaysAcrossDaylightSaving() {
        // Cairo moves its clocks forward at the end of April.
        val after = ZonedDateTime.parse("2027-04-29T10:00:00+02:00[Africa/Cairo]")
        val daily = Task(1, after.withHour(9).toInstant().toEpochMilli(), "x", 1)
        val at = java.time.Instant.ofEpochMilli(Recurrence.next(daily, after)!!).atZone(after.zone)
        assertEquals(9, at.hour)
        assertEquals(9, Recurrence.monthly(5, 540, after).hour)
    }

    @Test fun followUpMedicineAndMessage() {
        val f = add("ذكرني إن لم أتصل بأحمد اليوم")
        assertEquals(TaskKind.FOLLOWUP, f.draft.kind); assertEquals(20, f.at!!.hour)
        assertEquals(TaskKind.FOLLOWUP, add("remind me if i haven't called Ahmed today").draft.kind)
        assertEquals(TaskKind.MEDICINE, add("دواء الضغط كل يوم الساعة 8 صباحاً").draft.kind)
        assertEquals(1, add("medicine aspirin daily at 8 am").draft.everyDays)
        val m = SmartReminders.parse("جدول رسالة إلى أحمد غداً الساعة 9:30 صباحاً: موعدنا ٥", now) as SmartCommand.Message
        assertEquals("أحمد", m.recipient); assertEquals("موعدنا ٥", m.body)
        assertEquals("2027-02-01T09:30", m.at.toLocalDateTime().toString())
    }

    @Test fun oldAndNewTasksAreRead() {
        val file = Files.createTempFile("t", "txt").toFile()
        file.writeText("1\t5\told\t1\n")
        val store = TaskStore(file)
        assertEquals(Task(1, 5, "old", 1), store.all().single())
        val added = store.add(Task(0, 9, "m", kind = TaskKind.MESSAGE, phone = "1", body = "a\nb\tc\\n"))!!
        assertEquals(added, store.all().last())
        assertTrue(file.readText().startsWith("1\t5\told\t1\n"))
    }

    @Test fun logAndSummaries() {
        val log = ReminderLog(Files.createTempFile("l", "txt").toFile())
        val t = now.toInstant().toEpochMilli() - 2 * Digests.GRACE
        val a = log.fired(Task(1, t, "حبة", kind = TaskKind.MEDICINE), t)
        log.fired(Task(2, t, "done"), t)
        assertTrue(log.answer("2@$t", LogState.DONE, t))
        assertFalse(log.answer("2@$t", LogState.DONE, t))
        assertTrue(Digests.missed(log.all(), now, true).contains("حبة"))
        val week = Digests.weekly(log.all(), listOf("$t\t2.5\tx", "$t\t2.5\ty"), now, false)
        assertTrue(week, week.contains("Done: 1") && week.contains("Not confirmed: 1") && week.endsWith(": 5"))
        assertEquals(LogState.OPEN, log.find(a.key)!!.state)
    }

    @Test fun summaryTimes() {
        val quiet = { h: Int -> h >= 22 || h < 8 }
        assertEquals("2027-02-01T07:00", Digests.nextTime(Digest.MORNING, now, 420).toLocalDateTime().toString())
        assertEquals("2027-01-31T08:00",
            Digests.nextTime(Digest.MORNING, now.withHour(7).withMinute(30), 420, quiet, 8).toLocalDateTime().toString())
        assertEquals("2027-02-05T18:00", Digests.nextTime(Digest.WEEKLY, now, 420).toLocalDateTime().toString())
        assertEquals("2027-02-01T10:00", Digests.nextTime(Digest.MONTHLY, now, 420).toLocalDateTime().toString())
    }
}
