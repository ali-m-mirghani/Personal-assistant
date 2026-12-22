package com.personal.assistant

import com.personal.assistant.data.ChatLog
import com.personal.assistant.data.Conversations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ConversationsTest {
    private fun dir() = File.createTempFile("anvo", "").let { it.delete(); it.mkdirs(); it }

    @Test fun aNewChatKeepsTheOldOne() {
        var now = 100L
        val chats = Conversations(File(dir(), "chats"), clock = { now })
        chats.append(true, "first")
        chats.startNew()
        assertTrue(chats.load().isEmpty())
        now = 200L
        chats.append(true, "second")
        assertEquals(setOf("first", "second"), chats.list().map { it.title }.toSet())
        chats.open(chats.list().first { it.title == "first" }.id)
        assertEquals("first", chats.load().single().text)
        chats.delete(chats.currentId)
        assertEquals(listOf("second"), chats.list().map { it.title })
    }

    @Test fun theOldHistoryIsKept() {
        val root = dir()
        val old = File(root, "chat_log.txt")
        ChatLog(old).append(true, "old message")
        val chats = Conversations(File(root, "chats"), old)
        assertEquals("old message", chats.load().single().text)
    }
}
