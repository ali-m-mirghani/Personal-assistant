package com.personal.assistant

import com.personal.assistant.features.Calculator
import com.personal.assistant.features.Control
import com.personal.assistant.features.Features
import com.personal.assistant.features.Outcome
import com.personal.assistant.features.Phone
import com.personal.assistant.features.Prayer
import com.personal.assistant.features.Units
import com.personal.assistant.tasks.TaskCommand
import com.personal.assistant.tasks.TaskRules
import com.personal.assistant.tasks.TaskStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZonedDateTime

class FeaturesTest {
    private val now = ZonedDateTime.parse("2026-12-22T10:00:00+02:00")

    private class FakePhone : Phone {
        val done = ArrayList<Control>()
        override fun perform(control: Control) = done.add(control)
        override fun batteryPercent() = 55
        override fun storage(): Pair<Long, Long>? = null
    }

    private val phone = FakePhone()
    private val dir = Files.createTempDirectory("features").toFile()
    private val features = Features(dir, phone, clock = { now })

    private fun say(text: String) = (features.plan(text) as Outcome.Say).text

    @Test fun controlsAndBattery() {
        say("شغّل المصباح")
        say("volume up")
        assertEquals(listOf(Control.TORCH_ON, Control.VOLUME_UP), phone.done)
        assertEquals("Battery: 55%.", say("battery"))
    }

    @Test fun otherMessagesAreLeftToTheModel() {
        for (text in listOf("اتصل بأمي", "set a timer for 5 minutes", "what is the capital of Japan?", "روتين يومي مفيد")) {
            assertNull(text, features.plan(text))
        }
    }

    @Test fun deletingWaitsForTheCard() {
        say("أضف حليب إلى قائمة التسوق")
        say("add bread to my shopping list")
        val ask = features.plan("remove bread from shopping list") as Outcome.Ask
        assertTrue(say("shopping list").contains("bread"))
        features.run(ask.call)
        assertEquals("• حليب", say("قائمة التسوق"))
    }

    @Test fun expensesAddUp() {
        say("صرفت ٥٠٠٠ على الغداء")
        say("i spent 20 on tea")
        assertTrue(say("how much did i spend today").startsWith("Spent today: 5020"))
    }

    @Test fun calculatorAndUnits() {
        assertEquals(12000.0, Calculator.evaluate("15% من 80000")!!, 1e-9)
        assertEquals("= 25", say("احسب 5*(3+2)"))
        assertNull(Calculator.evaluate("2026"))
        assertEquals(8.04672, Units.convert(5.0, "ميل", "كم")!!, 1e-6)
        assertEquals(212.0, Units.convert(100.0, "c", "f")!!, 1e-9)
        assertNull(Units.convert(1.0, "kg", "km"))
    }

    @Test fun prayerTimesAreInOrder() {
        val khartoum = Prayer.find("الخرطوم")!!
        val times = Prayer.times(khartoum, LocalDate.of(2026, 12, 22))
        assertEquals(times.sorted(), times)
        assertTrue(times[2], times[2].startsWith("11:4"))
        assertTrue(Prayer.qibla(khartoum) in 40..60)
        assertTrue(say("متى المغرب").startsWith("حدد"))
        say("مدينتي الخرطوم")
        assertTrue(say("متى المغرب").contains(times[4]))
    }

    @Test fun routinesRunOnlyAfterTheCardAndOnlyHoldControls() {
        assertTrue(say("create routine out: call mom").startsWith("Unsupported"))
        say("أنشئ روتين الدراسة: أوقف الموسيقى، اكتم الصوت")
        val ask = features.plan("روتين الدراسة") as Outcome.Ask
        assertTrue(phone.done.isEmpty())
        features.run(ask.call)
        assertEquals(listOf(Control.PAUSE, Control.MUTE), phone.done)
    }

    @Test fun repeatingReminders() {
        val daily = TaskRules.parse("ذكرني كل يوم الساعة 9 أن آخذ الدواء", now) as TaskCommand.Add
        assertEquals(1, daily.everyDays)
        assertEquals("2026-12-23T09:00+02:00", daily.at.toString())
        val weekly = TaskRules.parse("remind me to pay every friday at 9 am", now) as TaskCommand.Add
        assertEquals(7, weekly.everyDays)
        val store = TaskStore(File(dir, "tasks.txt"))
        val task = store.add(now.toInstant().toEpochMilli(), "x", 1)!!
        assertEquals(now.plusDays(1).toInstant().toEpochMilli(), store.next(task, now)!!.atMillis)
    }
}

class MenuCommandsTest {
    /** The drawer and the "+" sheet send these strings; each must be a command that exists. */
    @Test fun menuCommandsAreRecognised() {
        val features = Features(Files.createTempDirectory("menu").toFile())
        val now = ZonedDateTime.parse("2026-12-22T10:00:00+02:00")
        for (folder in listOf("values", "values-ar")) {
            val xml = File("src/main/res/$folder/strings.xml").readText()
            fun string(name: String) = Regex("name=\"$name\">([^<]*)<").find(xml)!!.groupValues[1]
            assertEquals(TaskCommand.ListAll, TaskRules.parse(string("command_tasks"), now))
            for (name in listOf("command_notes", "command_shopping", "command_morning")) {
                assertTrue(string(name), features.plan(string(name)) != null)
            }
        }
    }
}
