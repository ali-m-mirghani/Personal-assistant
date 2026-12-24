package com.personal.assistant

import com.personal.assistant.data.Backup
import com.personal.assistant.files.FileAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Idea 172: export, restore on a phone with other data, compare every file byte for byte. */
class BackupRoundTripTest {
    private fun temp() = Files.createTempDirectory("round").toFile()
    private val password = "password1".toCharArray()
    private val names = Backup.FILES + listOf("chats/7.chat", "chats/7.title", "chats/7.meta", "chats/7.tree", "chats/7.files")

    private fun fill(root: File, mark: String) = names.forEach {
        // A restore switches file access off (see DeviceFilesTest), so its sample is already off.
        val text = if (it == FileAccess.NAME) FileAccess.encode(FileAccess.State(chosen = listOf(FileAccess.Folder("content://$mark", "سطر"))))
        else "$mark $it\nسطر\n"
        File(root, it).apply { parentFile.mkdirs(); writeText(text) }
    }

    private fun snapshot(root: File) =
        root.walkTopDown().filter { it.isFile }.associate { it.relativeTo(root).path to it.readText() }

    @Test fun everyFileComesBack() {
        val from = temp().also { fill(it, "mine") }
        val to = temp().also { fill(it, "theirs") }
        File(to, "chats/8.chat").writeText("U\tgone after restore\n")
        Backup.restore(to, Backup.open(Backup.create(from, password), password))
        assertEquals(snapshot(from), snapshot(to))
    }

    @Test fun aWrongPasswordOrADamagedFileIsRefused() {
        val data = Backup.create(temp().also { fill(it, "mine") }, password)
        val damaged = data.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        assertTrue(runCatching { Backup.open(data, "password2".toCharArray()) }.isFailure)
        assertTrue(runCatching { Backup.open(damaged, password) }.isFailure)
        assertTrue(runCatching { Backup.open(data.copyOf(data.size - 5), password) }.isFailure)
        assertTrue(runCatching { Backup.open("junk".toByteArray(), password) }.isFailure)
    }
}
