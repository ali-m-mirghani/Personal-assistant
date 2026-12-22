package com.personal.assistant

import com.personal.assistant.ai.PartialReply
import com.personal.assistant.data.Backup
import com.personal.assistant.data.Conversations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExtrasTest {
    private fun dir() = File.createTempFile("anvo", "").let { it.delete(); it.mkdirs(); it }

    @Test fun backupComesBack() {
        val from = dir()
        File(from, "memory.txt").writeText("أمي\tفاطمة\n")
        File(from, "chats").mkdirs()
        File(from, "chats/5.chat").writeText("x")
        File(from, "secret.key").writeText("never")
        val data = Backup.create(from, "password1".toCharArray())
        assertTrue(runCatching { Backup.open(data, "password2".toCharArray()) }.isFailure)
        val files = Backup.open(data, "password1".toCharArray())
        assertEquals(setOf("memory.txt", "chats/5.chat"), files.keys)
        val to = dir()
        File(to, "shopping.txt").writeText("old")
        Backup.restore(to, files)
        assertEquals("أمي\tفاطمة\n", File(to, "memory.txt").readText())
        assertTrue(!File(to, "shopping.txt").exists())
    }

    @Test fun partialRepliesAreReadAsTheyGrow() {
        assertEquals(null, PartialReply.of("{\"tool\": \"set_alarm\""))
        assertEquals(null, PartialReply.of("{\"rep"))
        assertEquals("مرحبا", PartialReply.of("{\"reply\": \"مرحبا"))
        assertEquals("a\n\"b\"", PartialReply.of("{\"reply\":\"a\\n\\\"b\\\"\"}"))
        assertEquals("a", PartialReply.of("{\"reply\":\"a\\u06"))
    }

    @Test fun searchFindsTitlesAndText() {
        val chats = Conversations(File(dir(), "chats"))
        chats.append(true, "أضف منبه")
        chats.append(false, "تم ضبط الساعة")
        assertEquals(1, chats.list("اضف").size)
        assertEquals(1, chats.list("الساعه").size)
        assertEquals(0, chats.list("قهوة").size)
    }
}
