package com.personal.assistant

import com.personal.assistant.contacts.People
import com.personal.assistant.data.Backup
import com.personal.assistant.features.Features
import com.personal.assistant.files.FileAccess
import com.personal.assistant.features.Lines
import com.personal.assistant.features.Macros
import com.personal.assistant.features.Outcome
import com.personal.assistant.features.Places
import com.personal.assistant.features.Usage
import com.personal.assistant.learning.CrashLog
import com.personal.assistant.learning.Learning
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.net.ActionLog
import com.personal.assistant.net.Quota
import com.personal.assistant.tasks.ReminderLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.YearMonth
import java.time.ZonedDateTime

/** Idea 170, the other data files: a line as each store writes it is still understood by its reader. */
class UpgradeStoresTest {
    private val dir = Files.createTempDirectory("stores").toFile()
    private val now = ZonedDateTime.parse("2026-12-22T10:00:00+02:00")
    private val millis = now.toInstant().toEpochMilli()

    private fun put(name: String, vararg lines: String) =
        File(dir, name).apply { writeText(lines.joinToString("") { "$it\n" }, Charsets.UTF_8) }

    private fun say(features: Features, text: String) = (features.plan(text) as Outcome.Say).text

    @Test fun peopleAndMemory() {
        assertEquals("فاطمة", PersonalMemory(put("memory.txt", "أمي\tفاطمة")).nameOf("أمي"))
        put("people.txt", "احمد\t201000000001")
        put("frequent.txt", "201000000002\t5")
        val people = People(dir)
        assertEquals("201000000001", people.chosen("احمد"))
        assertEquals("201000000002", people.order(listOf("201000000001", "201000000002")) { it }.first())
        assertEquals(listOf("أحب القهوة"), Lines(put("about.txt", "أحب القهوة")).all())
    }

    @Test fun learningAndCrashes() {
        put("phrases.txt", "نورني\tشغل الكشاف")
        put("ratings.txt", "$millis\tup\tMISSED\tسؤال\tجواب")
        put("missed.txt", "أمر غريب")
        val learning = Learning(dir)
        assertEquals("شغل الكشاف", learning.meaning("نورني"))
        assertTrue(learning.summary(false).startsWith("Ratings: 1 good, 0 bad"))
        assertEquals(listOf("أمر غريب"), learning.missedAll())
        put("crash.txt", "== t | Anvo 0.30.0 | phone", "java.lang.IllegalStateException")
        assertTrue(CrashLog(dir).report().contains("IllegalStateException"))
    }

    @Test fun moneyListsAndSettings() {
        put("budget.txt", "TOTAL\t1000")
        put("debts.txt", "$millis\tLENT\tأحمد\t500")
        put("shopping.txt", "خبز")
        put("jots.txt", "فكرة")
        put("routines.txt", "الصباح\tالطقس،مهامي")
        put("city.txt", "القاهرة")
        put("file_access.txt", "folders=true", "all=false", "dir=content://x/tree/a\tمستنداتي")
        put("feeds.txt", "https://example.com/feed")
        assertEquals("مستنداتي", FileAccess(dir).load().chosen.single().name)
        val features = Features(dir, clock = { now }, share = { _, _ -> true })
        assertTrue(say(features, "كم لي وكم عليّ؟").contains("500"))
        assertTrue(say(features, "الميزانية").contains("1000"))
        assertTrue(say(features, "روتيناتي").contains("الصباح: الطقس،مهامي"))
        assertEquals(listOf("https://example.com/feed"), features.feeds())
        assertTrue(features.savedMethod() != null)
        assertEquals(listOf("خبز"), Lines(File(dir, "shopping.txt")).all())
        assertEquals(listOf("فكرة"), Lines(File(dir, "jots.txt")).all())
    }

    @Test fun macrosPlacesAndLogs() {
        put("macros.txt", "أنا خارج\tمؤقت 10 دقائق؛ افتح الخرائط")
        assertEquals(2, Macros(dir).all().single().steps.size)
        put("places.txt", "P\tالبيت\t30.0\t31.2", "R\t1\tالبيت\tالمفاتيح")
        assertEquals("البيت", Places(dir).places().single().name)
        assertEquals("المفاتيح", Places(dir).reminders().single().text)
        put("reminder_log.txt", "1@5\t$millis\tDONE\tREMINDER\tاتصل\t$millis\t\t")
        assertEquals("اتصل", ReminderLog(File(dir, "reminder_log.txt")).all().single().title)
        put("actions.txt", "$millis\tDONE\t0\tرسالة")
        assertTrue(ActionLog(dir).show(true).contains("رسالة"))
        put("quota.txt", "2026-12\texample.com\t3\t0\t")
        assertTrue(Quota(dir) { millis }.show(false).contains("example.com: 3"))
        put("usage_month.txt", "2026-12\tchat\t4")
        assertEquals(mapOf("chat" to 4), Usage(dir).counts(YearMonth.of(2026, 12)))
    }

    @Test fun enabledSkills() {
        File(dir, "skills").mkdirs()
        put("skills/enabled.txt", "5")
        val skills = com.personal.assistant.skills.Skills(File(dir, "skills"))
        skills.save("تقرير", "كتابة تقرير أسبوعي", "اكتب باختصار", id = "5")
        assertTrue(skills.all().single().enabled)
    }

    /** A new data file in Backup.FILES must get a sample here or in UpgradeTest. */
    @Test fun everyBackedUpFileHasASample() {
        val elsewhere = setOf("expenses.txt", "notes.txt", "tasks.txt", "chats/current", "chats/limit")
        val here = setOf(
            "memory.txt", "about.txt", "phrases.txt", "ratings.txt", "missed.txt", "crash.txt", "people.txt", "frequent.txt",
            "jots.txt", "shopping.txt", "budget.txt", "debts.txt", "routines.txt", "macros.txt", "places.txt", "city.txt",
            "feeds.txt", "file_access.txt", "reminder_log.txt", "actions.txt", "quota.txt", "usage_month.txt",
            "skills/enabled.txt"
        )
        assertEquals(emptySet<String>(), Backup.FILES.toSet() - elsewhere - here)
    }
}
