package com.personal.assistant

import com.personal.assistant.data.Conversations
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

/** Idea 168: a long chat loses nothing. */
class LongChatTest {
    private val chats = Conversations(Files.createTempDirectory("long").toFile())

    @Test(timeout = 60_000) fun everyMessageIsKeptAndFound() {
        chats.append(true, "needle " + "x".repeat(2000))
        repeat(300) { chats.append(it % 2 == 0, "m$it " + "y".repeat(300)) }
        assertEquals(301, chats.load().size)
        assertEquals(1, chats.list("needle").size)
    }

    @Test(timeout = 60_000) fun versionsOfALongChatAreAllKept() {
        val big = "z".repeat(10_000)
        repeat(40) { chats.append(it % 2 == 0, "$it $big") }
        repeat(3) {
            assertEquals(true, chats.cut(0))
            chats.append(true, "again $it $big")
        }
        assertEquals(4 to 4, chats.versions().first())
        repeat(3) { assertEquals(true, chats.switchVersion(0, -1)) }
        assertEquals(40, chats.load().size)
    }
}
