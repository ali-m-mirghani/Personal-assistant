package com.personal.assistant

import com.personal.assistant.features.Lines
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.ui.LocalActions
import com.personal.assistant.ui.MessageBody
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoPrivateTest {
    private fun temp(): File = File.createTempFile("anvo", ".txt").apply { delete(); deleteOnExit() }

    @Test fun removeLastTakesOnlyTheNewestCopy() {
        val lines = Lines(temp())
        listOf("milk", "bread", "milk").forEach { lines.add(it) }
        assertTrue(lines.removeLast("milk"))
        assertEquals(listOf("milk", "bread"), lines.all())
    }

    @Test fun undoRestoresTheEarlierName() {
        val memory = PersonalMemory(temp()).apply { remember("mom", "Sara") }
        var undo: (() -> Unit)? = null
        val actions = LocalActions(memory, null, onUndo = { undo = it })
        actions.plan("remember that mom is Mona")
        assertEquals("Mona", memory.nameOf("mom"))
        undo!!()
        assertEquals("Sara", memory.nameOf("mom"))
    }

    @Test fun privateChatWritesNoMemory() {
        val memory = PersonalMemory(temp())
        val step = LocalActions(memory, null, privateChat = true).plan("remember that mom is Mona")
        assertEquals(LocalActions.Step.Answer(MessageBody.PrivateNotSaved), step)
        assertNull(memory.nameOf("mom"))
    }
}
