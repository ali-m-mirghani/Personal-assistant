package com.personal.assistant

import com.personal.assistant.contacts.People
import com.personal.assistant.features.Usage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

class PeopleTest {
    private fun dir() = Files.createTempDirectory("people").toFile()

    @Test fun choiceIsKeptAndForgotten() {
        val p = People(dir())
        p.choose("ماما", "249900000001")
        assertEquals("249900000001", p.chosen("ماما"))
        p.forget("ماما")
        assertNull(p.chosen("ماما"))
    }

    @Test fun mostUsedComesFirst() {
        val p = People(dir())
        p.used("2"); p.used("3"); p.used("3")
        assertEquals(listOf("3", "2", "1"), p.order(listOf("1", "2", "3")) { it })
    }

    @Test fun startButtonsLearnOnlySafeCommands() {
        val u = Usage(dir())
        repeat(3) { u.record("مهامي"); u.record("صرفت 50 على القهوة"); u.record("send Ali: hi") }
        u.record("volume up")
        assertEquals(listOf("مهامي"), u.top())
        assertFalse(Usage.eligible("تذكر أن أمي هي فاطمة"))
    }
}
