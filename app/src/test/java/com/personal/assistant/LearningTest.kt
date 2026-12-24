package com.personal.assistant

import com.personal.assistant.ai.DefaultRuleRouter
import com.personal.assistant.features.Features
import com.personal.assistant.features.Outcome
import com.personal.assistant.learning.Clarifier
import com.personal.assistant.learning.CrashLog
import com.personal.assistant.learning.Learning
import com.personal.assistant.learning.LearningDesk
import com.personal.assistant.learning.Reason
import com.personal.assistant.tasks.SmartReminders
import com.personal.assistant.tasks.TaskRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.ZonedDateTime

class LearningTest {
    private val dir = Files.createTempDirectory("learning").toFile()
    private val learning = Learning(dir) { 1L }
    private var shared = ""
    private fun desk(previous: String? = null) =
        LearningDesk(learning, previous, { _, _ -> null }, CrashLog(dir), { _, c -> shared = c; true })

    @Test fun aPhraseIsLearnedOnlyAfterTheCard() {
        val ask = desk().plan("لما أقول نور أقصد شغل المصباح") as Outcome.Ask
        assertNull(learning.meaning("نور"))
        desk().run(ask.call)
        assertEquals("شغل المصباح", learning.meaning("نور."))
        desk().run((desk("ولع").plan("قصدت شغل المصباح") as Outcome.Ask).call)
        assertEquals("شغل المصباح", learning.meaning("ولع"))
    }

    @Test fun ratingsShapeTheContext() {
        learning.rate(false, Reason.LONG, "ما هي الشمس", "الشمس نجم")
        learning.rate(false, Reason.LONG, "ما هو القمر", "القمر تابع")
        val text = learning.context("حدثني عن الشمس", false)
        assertTrue(text.contains("short replies") && text.contains("الشمس نجم"))
        learning.rate(true, Reason.NONE, "ما هي الشمس", "الشمس نجم")
        assertTrue(learning.context("الشمس", false).contains("liked"))
    }

    @Test fun missedCommandsSkipSecretsAndExportAsJsonLines() {
        learning.missedCommand("طير الطيارة")
        learning.missedCommand("my password is abc")
        desk().run((desk().plan("صدر الأوامر غير المفهومة") as Outcome.Ask).call)
        assertEquals(1, shared.trim().lines().size)
        assertTrue(shared, shared.contains("\"text\": \"طير الطيارة\""))
    }

    @Test fun crashLogKeepsNoMessageAndFiveCrashes() {
        val log = CrashLog(dir)
        repeat(8) { log.record(IllegalStateException("secret words $it", RuntimeException("more secret")), "1", "d", "t$it") }
        assertFalse(log.report().contains("secret"))
        assertEquals(5, log.report().lines().count { it.startsWith("== ") })
        assertTrue(log.report().contains("t7") && !log.report().contains("t2 "))
    }

    /** Every button of a question must lead to something the app understands. */
    @Test fun everyOptionIsACompleteCommand() {
        val now = ZonedDateTime.parse("2026-12-22T10:00:00+02:00")
        val features = Features(File(dir, "f").apply { mkdirs() }, clock = { now })
        val incomplete = listOf(
            "ذكرني بشراء الخبز", "ذكرني أن أتصل بأمي", "remind me to call mom", "صرفت 50", "i spent 50",
            "سلفت أحمد", "اضبط مؤقت", "set a timer", "اضبط منبه", "set an alarm"
        )
        for (text in incomplete) {
            val q = Clarifier.ask(text)
            assertNotNull(text, q)
            for ((_, command) in q!!.options) {
                assertNull(command, Clarifier.ask(command))
                val understood = SmartReminders.parse(command, now) != null || TaskRules.parse(command, now) != null ||
                    DefaultRuleRouter.match(command) != null || features.plan(command) != null
                assertTrue(command, understood)
            }
        }
        assertEquals("مؤقت 7 دقيقة", Clarifier.ask("اضبط مؤقت")!!.fill("٧"))
        assertNull(Clarifier.ask("اضبط مؤقت")!!.fill("ما عاصمة مصر"))
    }
}
