package com.personal.assistant

import com.personal.assistant.ai.DefaultRuleRouter
import com.personal.assistant.features.CommandGuide
import com.personal.assistant.features.Control
import com.personal.assistant.features.Features
import com.personal.assistant.features.Phone
import com.personal.assistant.memory.MemoryRules
import com.personal.assistant.memory.NoteRules
import com.personal.assistant.net.HttpReply
import com.personal.assistant.net.Online
import com.personal.assistant.net.Transport
import com.personal.assistant.notify.NotificationRules
import com.personal.assistant.tasks.TaskRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.ZonedDateTime

class CommandGuideTest {
    init { com.personal.assistant.features.Extras.read = { true } }

    @Test fun everyGroupIsUnderOneHeading() {
        val filed = com.personal.assistant.features.CommandGuide.Category.entries.flatMap { it.titles }
        assertEquals(com.personal.assistant.features.CommandGuide.groups.map { it.titleEn }.sorted(), filed.sorted())
    }

    @Test fun everyExampleIsUnderstood() {
        val now = ZonedDateTime.parse("2026-12-20T10:00:00+02:00")
        val phone = object : Phone {
            override fun perform(control: Control) = true
            override fun batteryPercent() = 50
            override fun storage() = 1L to 2L
        }
        val features = Features(Files.createTempDirectory("guide").toFile(), phone = phone, clock = { now })
        val transport = object : Transport {
            override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpReply =
                error("parsing never connects")
        }
        val desk = com.personal.assistant.memory.MemoryDesk(
            Files.createTempDirectory("desk").toFile(),
            object : com.personal.assistant.memory.MemorySwitches {
                override var memoryPaused = false
                override var memorySensitive = false
                override var chatSearch = true
            },
            object : com.personal.assistant.memory.ChatMemory { override var off = false }
        )
        val learning = com.personal.assistant.learning.LearningDesk(
            com.personal.assistant.learning.Learning(Files.createTempDirectory("learn").toFile()),
            null, { _, _ -> null }, null, null
        )
        val online = Online(transport, { true }, { "" }, { null }, { emptyList() })
        val services = com.personal.assistant.net.Services(transport, object : com.personal.assistant.net.Keys {
            override fun get(id: String) = ""
            override fun set(id: String, value: String) = Unit
        }, com.personal.assistant.net.Watches(Files.createTempDirectory("sw").toFile()))
        val sheet = (com.personal.assistant.files.Document.read("a.csv", "السعر,المدينة\n5,القاهرة\n".toByteArray())
            as com.personal.assistant.files.Document.Read.Ok).document
        for (arabic in listOf(true, false)) for (group in CommandGuide.groups) for (text in group.examples(arabic)) {
            // "my appointments" needs a calendar, which only the phone has.
            if (text == "مواعيدي اليوم" || text == "my appointments today") continue
            val understood = com.personal.assistant.tasks.SmartReminders.parse(text, now) != null || TaskRules.parse(text, now) != null || NotificationRules.parse(text) != null ||
                features.plan(text) != null || MemoryRules.parse(text) != null || NoteRules.parseSave(text) != null ||
                DefaultRuleRouter.match(text) != null || online.parse(text) != null || services.plan(text) != null ||
                com.personal.assistant.features.Macros(Files.createTempDirectory("mg").toFile()) { now }.plan(text) != null || desk.plan(text) != null || com.personal.assistant.projects.Projects.listing(text) ||
                    com.personal.assistant.features.Places.parse(text) != null || com.personal.assistant.files.CardScan.command(text) != null || com.personal.assistant.files.DeviceFiles.command(text) != null || com.personal.assistant.skills.Skills.command(text) != null || com.personal.assistant.files.FileDesk.plan(sheet, text) != null || group.titleEn.startsWith("Attached file") || text.startsWith("احذف موعد") || text.startsWith("انقل موعد") || text.startsWith("delete event") || text.startsWith("move event") || learning.plan(text) != null
            assertTrue(text, understood)
        }
    }

    @Test fun searchFilters() {
        assertEquals(CommandGuide.groups, CommandGuide.search("  ", true))
        assertEquals(listOf("صرفت 50 على القهوة"), CommandGuide.search("القهوه", true).single().ar)
        assertEquals("Routines", CommandGuide.search("routines", false).first().titleEn)
        assertTrue(CommandGuide.search("zzzz", false).isEmpty())
    }
}
