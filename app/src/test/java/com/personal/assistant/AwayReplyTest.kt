package com.personal.assistant

import com.personal.assistant.data.Conversations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AwayReplyTest {
    @Test fun aReplyLandsInItsOwnChat() {
        val dir = File.createTempFile("away", "").also { it.delete(); it.mkdirs() }
        val chats = Conversations(File(dir, "chats"))
        chats.append(true, "first question")
        val first = chats.currentId
        chats.startNew()
        chats.append(true, "second question")
        assertTrue(chats.appendTo(first, "late answer", true))
        assertEquals(listOf("first question", "late answer"), chats.entries(first).map { it.text })
        assertEquals(1, chats.entries(chats.currentId).size)
        chats.delete(first)
        assertFalse(chats.appendTo(first, "too late", true))
    }
}
