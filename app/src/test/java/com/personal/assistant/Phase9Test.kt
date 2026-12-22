package com.personal.assistant

import com.personal.assistant.actions.DeviceCommand
import com.personal.assistant.ai.ConfirmationGate
import com.personal.assistant.ai.Source
import com.personal.assistant.data.ChatLog
import com.personal.assistant.local.CrashMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Phase9Test {
    @get:Rule val tmp = TemporaryFolder()

    private fun file(name: String): File = tmp.newFile(name).also { it.delete() }

    @Test fun sensitiveCommandsNeverRunWithoutACard() {
        assertTrue(!ConfirmationGate.mayRunUnconfirmed(DeviceCommand.SetTimer(60, "t")))
        assertTrue(ConfirmationGate.mayRunUnconfirmed(DeviceCommand.Navigate("home")))
    }

    @Test fun modelCallsWithoutTheirOwnPreviewGetOne() {
        assertTrue(ConfirmationGate.needsModelPreview("open_app", Source.MODEL, true, false))
        assertTrue(!ConfirmationGate.needsModelPreview("open_app", Source.RULE, true, false))
        assertTrue(!ConfirmationGate.needsModelPreview("open_app", Source.MODEL, true, true))
        assertTrue(!ConfirmationGate.needsModelPreview("make_call", Source.MODEL, true, false))
    }

    @Test fun logKeepsLinesAndDropsTheOldest() {
        val log = ChatLog(file("a"), maxEntries = 2)
        log.append(true, "one")
        log.append(false, "two\nlines \\n")
        log.append(true, "ثلاثة")
        assertEquals(listOf(ChatLog.Entry(false, "two\nlines \\n"), ChatLog.Entry(true, "ثلاثة")), log.load())
        log.clear()
        assertEquals(emptyList<ChatLog.Entry>(), log.load())
    }

    @Test fun logIsBoundedInBytes() {
        val f = file("b")
        val log = ChatLog(f, maxBytes = 100)
        repeat(20) { log.append(true, "message number $it") }
        assertTrue(f.length() <= 100)
        assertEquals("message number 19", log.load().last().text)
    }

    @Test fun aKillDuringModelWorkIsReportedOnce() {
        val f = file("m")
        val marker = CrashMarker(f)
        marker.guard { assertTrue(!marker.consumeCrash()) }
        assertTrue(!marker.consumeCrash())
        f.createNewFile() // left behind by a killed process
        assertTrue(marker.consumeCrash())
        assertTrue(!marker.consumeCrash())
    }
}
