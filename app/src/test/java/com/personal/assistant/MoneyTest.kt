package com.personal.assistant

import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.features.Amounts
import com.personal.assistant.features.Features
import com.personal.assistant.features.Outcome
import com.personal.assistant.tasks.TaskStore
import com.personal.assistant.ui.LocalActions
import com.personal.assistant.tasks.SmartReminders
import com.personal.assistant.tasks.TaskRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.ZonedDateTime

class MoneyTest {
    private val now = ZonedDateTime.parse("2026-12-22T10:00:00+02:00")
    private val dir = Files.createTempDirectory("money").toFile()
    private var shared = ""
    private val features = Features(dir, clock = { now }, share = { _, content -> shared = content; true })

    private fun say(text: String) = (features.plan(text) as Outcome.Say).text

    @Test fun oldExpenseLinesStillCount() {
        File(dir, "expenses.txt").writeText("${now.toInstant().toEpochMilli()}\t30\tالقهوة\n")
        assertTrue(say("كم صرفت اليوم").startsWith("صرفت اليوم: 30"))
        assertTrue(say("الميزانية").contains("▸ طعام"))
    }

    @Test fun limitWarnsNearAndOver() {
        say("ميزانيتي ١٠٠٠")
        say("ميزانية الطعام 100")
        assertEquals("سجّلت 50 على الغداء.", say("صرفت 50 على الغداء"))
        assertTrue(say("صرفت 35 على القهوة").contains("اقتربت من حد طعام: 85 / 100"))
        assertTrue(say("صرفت 40 على شاي").contains("تجاوزت حد طعام: 125 / 100"))
        assertTrue(say("الميزانية").contains("125 / 100 (تجاوزت الحد)"))
        say("حد الطعام 0")
        assertEquals("سجّلت 5 على شاي.", say("صرفت 5 على شاي"))
    }

    @Test fun exportWaitsForTheCardAndEscapes() {
        say("صرفت 10 على =1+1")
        val ask = features.plan("صدّر المصاريف") as Outcome.Ask
        assertEquals("", shared)
        assertEquals(com.personal.assistant.lang.Marks.done, features.run(ask.call))
        assertTrue(shared.startsWith("\uFEFFdate,amount"))
        assertTrue(shared.contains("\"'=1+1\""))
    }

    @Test fun ledgerBalances() {
        say("سلّفت أحمد 500")
        say("استلفت من سارة 200")
        say("أحمد سدد 100")
        say("سددت لسارة 50")
        val text = say("كم لي وكم عليّ؟")
        assertTrue(text, text.contains("لك: 400 — عليك: 150"))
        assertTrue(say("سدد علي 20").contains("لم أسجل"))
        val ask = features.plan("احذف آخر دين") as Outcome.Ask
        features.run(ask.call)
        assertTrue(say("دفتر الديون").contains("عليك: 200"))
    }

    @Test fun englishAndUndo() {
        say("i lent Ali 70")
        features.takeUndo()!!.invoke()
        assertEquals("No open debts.", say("who owes what"))
    }

    @Test fun reminderIsACard() {
        val text = "ذكرني بدين أحمد بعد أسبوع"
        assertNull(SmartReminders.parse(text, now))
        assertNull(TaskRules.parse(text, now))
        val ask = features.plan(text) as Outcome.Ask
        assertEquals(LocalToolSchemas.SCHEDULE_SMART, ask.call.name)
        assertTrue(ask.detail.contains("2026-12-29"))
    }

    @Test fun privateChatRecordsNothing() {
        for (text in listOf("صرفت 5 على شاي", "سلفت أحمد 5", "ميزانيتي 100")) features.plan(text, private = true)
        assertTrue(dir.list().orEmpty().none { it in listOf("expenses.txt", "debts.txt", "budget.txt") })
    }

    @Test fun amountsCanBeHidden() {
        say("سلفت أحمد 500")
        for (text in listOf(say("دفتر الديون"), "سلفت أحمد 500", "أحمد سدد 100", "ميزانيتي 3000", "i borrowed 20 from Sara")) {
            assertTrue(text, Amounts.hide(text).none { it.isDigit() })
        }
        assertEquals("عندي 3 قطط", Amounts.hide("عندي 3 قطط"))
    }

    @Test fun cardsPassTheRouter() {
        val actions = LocalActions(null, null, features = features, clock = { now }, tasks = TaskStore(File(dir, "tasks.txt")))
        say("صرفت 5 على شاي")
        for (text in listOf("ذكرني بدين أحمد بعد يومين", "remind me about Ali's debt in a week", "صدر المصاريف")) {
            assertTrue(text, actions.plan(text) is LocalActions.Step.Confirm)
        }
    }
}
