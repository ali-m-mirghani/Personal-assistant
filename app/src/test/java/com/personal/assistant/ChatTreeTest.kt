package com.personal.assistant

import com.personal.assistant.data.ChatLog
import com.personal.assistant.data.ChatTree
import com.personal.assistant.data.Conversations
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

class ChatTreeTest {
    private val dir = Files.createTempDirectory("tree").toFile()
    private val chats = Conversations(dir)

    private fun texts() = chats.load().map { it.text }

    private fun say(vararg texts: String) = texts.forEach { chats.append(it.startsWith("q"), it) }

    @Test fun aNewVersionKeepsTheOldOneAndItsFollowers() {
        say("q1", "a1", "q2", "a2")
        assertEquals(true, chats.cut(0))
        assertEquals(emptyList<String>(), texts())
        say("q1b", "a1b")
        assertEquals(listOf(2 to 2, 1 to 1), chats.versions())
        assertEquals(true, chats.switchVersion(0, -1))
        assertEquals(listOf("q1", "a1", "q2", "a2"), texts())
        assertEquals(true, chats.switchVersion(0, 1))
        assertEquals(listOf("q1b", "a1b"), texts())
    }

    @Test fun regeneratedRepliesStack() {
        say("q1", "a1")
        chats.cut(1)
        say("a2")
        chats.cut(1)
        say("a3")
        assertEquals(3 to 3, chats.versions()[1])
        chats.switchVersion(1, -2)
        assertEquals(listOf("q1", "a1"), texts())
    }

    @Test fun aBoundedFileStillMatches() {
        for (i in 1..150) say("q$i", "a$i")
        chats.cut(chats.load().lastIndex)
        say("again")
        for (i in 151..160) say("q$i", "a$i")
        val at = texts().indexOf("again")
        assertEquals(2 to 2, chats.versions()[at])
        chats.switchVersion(at, -1)
        assertEquals("a150", texts().last())
    }

    @Test fun modelRepliesAreRemembered() {
        chats.append(true, "q")
        chats.append(false, "a", model = true)
        assertEquals(listOf(false, true), chats.load().map { it.model })
        assertEquals(ChatLog.Entry(false, "old"), ChatLog.decode("A\told"))
    }

    @Test fun deletingAChatDeletesItsVersions() {
        say("q1")
        chats.cut(0)
        say("q2")
        chats.delete(chats.currentId)
        assertEquals(0, dir.listFiles().orEmpty().count { it.name.endsWith(".tree") })
        ChatTree(dir.resolve("none.tree"))
    }
}
