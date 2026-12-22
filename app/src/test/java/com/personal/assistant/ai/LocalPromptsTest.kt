package com.personal.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime

class LocalPromptsTest {
    private fun golden(name: String) =
        javaClass.getResourceAsStream("/anvo/$name")!!.readBytes().toString(Charsets.UTF_8)

    private val phase7Clock get() = ZonedDateTime.parse(golden("golden_now.txt").trim())

    /** The prompt the phase-7 numbers were measured with (eval/evallib.py system_json_gbnf, fixed clock). */
    @Test fun matchesTheEvaluationPromptForThePhase7Clock() {
        assertEquals(golden("golden_system_prompt.txt"), LocalPrompts.systemJsonGbnf(ToolSchemas.all, phase7Clock))
    }

    @Test fun calendarBlockListsEightDaysWithCorrectWeekdays() {
        val block = LocalPrompts.calendarBlock(LocalDate.of(2026, 12, 20))
        assertTrue(block.startsWith("Sunday 2026-12-20 (today); Monday 2026-12-21 (tomorrow); Tuesday 2026-12-22;"))
        assertEquals(8, block.split("; ").size)
        assertTrue(block.endsWith("Sunday 2026-12-27"))
    }

    @Test fun datesInTheExamplesFollowTheRealClock() {
        // 2027-03-04 is a Thursday: tomorrow is Friday 03-05 and the next Wednesday is 03-10.
        val now = ZonedDateTime.parse("2027-03-04T08:30:00+02:00")
        val p = LocalPrompts.systemJsonGbnf(ToolSchemas.all, now)
        assertTrue(p.contains("Current time: 2027-03-04T08:30:00+02:00."))
        assertTrue(p.contains("e.g. 2027-03-05T15:00:00."))
        assertTrue(p.contains("\"start_iso\": \"2027-03-05T17:00:00\""))
        assertTrue(p.contains("\"start_iso\": \"2027-03-10T20:00:00\""))
        assertFalse(p.contains("2026-12"))
        assertEquals(DayOfWeek.WEDNESDAY, LocalDate.parse("2027-03-10").dayOfWeek)
    }

    @Test fun exampleOnAWednesdayUsesNextWeeksWednesday() {
        val ex = LocalPrompts.examples(LocalDate.of(2026, 12, 23)) // a Wednesday
        val dinner = ex.first { it.first.startsWith("schedule dinner") }.second
        val args = dinner["args"] as Map<*, *>
        assertEquals("2026-12-30T20:00:00", args["start_iso"])
    }

    @Test fun promptIsAboutAThousandTokens() {
        val t = LocalPrompts.estimateTokens(LocalPrompts.systemJsonGbnf(ToolSchemas.all, phase7Clock))
        assertTrue("estimated $t tokens", t in 900..1500)
    }

    // ---------------------------------------------------------------- fitting the conversation

    private fun u(s: String) = LlmMessage(Role.USER, s)
    private fun a(s: String) = LlmMessage(Role.ASSISTANT, s)

    @Test fun keepsEverythingWhenItFits() {
        val m = LocalPrompts.chatMessages("sys", listOf(u("hi"), a("hello"), u("remind me")), 2048, 200)
        assertEquals(listOf("system", "user", "assistant", "user"), m.map { it.first })
        assertEquals("""{"reply": "hello"}""", m[2].second)
        assertEquals("remind me", m.last().second)
    }

    @Test fun dropsOldestTurnsFirstAndNeverTheNewest() {
        val long = "x".repeat(900)
        val turns = listOf(u("first $long"), a("second $long"), u("third $long"), a("fourth $long"), u("newest"))
        val m = LocalPrompts.chatMessages("s".repeat(3000), turns, 2048, 200)
        assertEquals("newest", m.last().second)
        assertTrue(m.size < turns.size + 1)
        assertEquals("system", m.first().first)
        assertEquals("user", m[1].first) // history never starts with an assistant turn
    }

    @Test fun tierSKeepsOnlyTheNewestMessage() {
        val m = LocalPrompts.chatMessages("sys", listOf(u("old"), a("older"), u("now")), 1024, 200, useHistory = false)
        assertEquals(listOf("system" to "sys", "user" to "now"), m)
    }

    @Test fun anOverlongNewestMessageIsCutToFit() {
        val m = LocalPrompts.chatMessages("s".repeat(3000), listOf(u("y".repeat(20_000))), 2048, 200)
        val tokens = LocalPrompts.estimateTokens(m[0].second) + LocalPrompts.estimateTokens(m[1].second)
        assertTrue("estimated $tokens tokens", tokens < 2048)
    }

    @Test fun assistantJsonIsNotWrappedTwice() {
        val json = """{"tool": "set_timer", "args": {"seconds": 60, "label": "t"}}"""
        assertEquals(json, LocalPrompts.asReplyJson(json))
        assertEquals("""{"reply": "{not json"}""", LocalPrompts.asReplyJson("{not json"))
    }
}
