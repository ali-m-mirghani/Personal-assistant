package com.personal.assistant

import com.personal.assistant.data.Conversations
import com.personal.assistant.data.SafeFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class SafeFileTest {
    private val dir = Files.createTempDirectory("safe").toFile()
    private val file = File(dir, "a.txt")

    @Test fun replacesTheWholeFile() {
        SafeFile.write(file, "a longer old text")
        SafeFile.write(file, "new")
        assertEquals("new", file.readText())
        assertFalse(SafeFile.temp(file).exists())
    }

    @Test fun aCutOffWriteKeepsTheOldFile() {
        SafeFile.write(file, "old")
        val failed = runCatching {
            SafeFile.write(file) { it.write("half".toByteArray()); throw IOException("power") }
        }.isFailure
        assertEquals(true, failed)
        assertEquals("old", file.readText())
        assertFalse(SafeFile.temp(file).exists())
    }

    /** The process died before the rename: the temporary file is left and nobody reads it. */
    @Test fun aLeftOverIsIgnoredAndGoesWithItsChat() {
        val chats = Conversations(dir)
        chats.append(true, "kept")
        val id = chats.currentId
        val left = File(dir, "$id.chat.tmp").apply { writeText("U\thalf") }
        assertEquals(listOf("kept"), chats.load().map { it.text })
        assertEquals(1, chats.totalCount())
        chats.delete(id)
        assertFalse(left.exists())
    }
}
