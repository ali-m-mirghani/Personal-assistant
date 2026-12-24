package com.personal.assistant

import com.personal.assistant.data.ChatLog
import com.personal.assistant.data.Conversations
import com.personal.assistant.features.Features
import com.personal.assistant.features.Outcome
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.tasks.TaskKind
import com.personal.assistant.tasks.TaskStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.ZonedDateTime

/** Idea 170: files as earlier versions wrote them are read in full, and stay readable after a write. */
class UpgradeTest {
    private val dir = Files.createTempDirectory("upgrade").toFile()
    private val now = ZonedDateTime.parse("2026-12-22T10:00:00+02:00")

    private fun put(name: String, text: String) =
        File(dir, name).apply { parentFile.mkdirs(); writeText(text, Charsets.UTF_8) }

    @Test fun theSingleHistoryFileBecomesAChat() {
        val old = put("history.txt", "U\tمرحبا\nA\tأهلاً\\nكيف؟\n")
        val chats = Conversations(File(dir, "chats"), old)
        assertEquals(listOf("مرحبا", "أهلاً\nكيف؟"), chats.load().map { it.text })
        chats.append(true, "new")
        assertEquals(3, chats.load().size)
    }

    @Test fun chatTitleAndOldMeta() {
        put("chats/100.chat", "U\tq\nA\ta\nM\tm\n")
        put("chats/100.title", "عنوان")
        put("chats/100.meta", "pinned=1\narchived=0\ncolor=2\nicon=\n")
        put("chats/current", "100")
        val chats = Conversations(File(dir, "chats"))
        assertEquals(listOf(true, false, false), chats.load().map { it.fromUser })
        assertEquals(true, chats.load().last().model)
        val row = chats.list().single()
        assertEquals("عنوان", row.title)
        assertTrue(row.pinned)
        assertEquals(false, chats.meta("100").noMemory)
    }

    @Test fun aTreeFromTheLastVersion() {
        put("chats/100.chat", "U\tq2\n")
        put("chats/100.tree", "0\t1\n0\t-1\tU\tq1\n0\t-1\tU\tq2\n")
        put("chats/current", "100")
        val chats = Conversations(File(dir, "chats"))
        assertEquals(listOf(2 to 2), chats.versions())
        assertTrue(chats.switchVersion(0, -1))
        assertEquals(listOf("q1"), chats.load().map { it.text })
    }

    @Test fun theChatLimit() {
        put("chats/limit", "150")
        assertEquals(150, Conversations(File(dir, "chats")).limit)
    }

    @Test fun fourFieldTasks() {
        val store = TaskStore(put("tasks.txt", "1\t1000\tاتصل\t0\n2\t2000\tدواء\t1\n"))
        assertEquals(listOf("اتصل", "دواء"), store.all().map { it.title })
        assertTrue(store.all().all { it.kind == TaskKind.REMINDER })
        store.add(3000, "new")
        assertEquals(3, store.all().size)
    }

    @Test fun threeFieldExpensesAndNotes() {
        put("expenses.txt", "${now.toInstant().toEpochMilli()}\t30\tالقهوة\n")
        val features = Features(dir, clock = { now }, share = { _, _ -> true })
        assertTrue((features.plan("كم صرفت اليوم") as Outcome.Say).text.startsWith("صرفت اليوم: 30"))
        val notes = PersonalMemory(put("notes.txt", "ماما\tأمي الحبيبة\n"))
        assertEquals("أمي الحبيبة", notes.nameOf("ماما"))
        assertEquals(1, ChatLog(put("x.chat", "U\ta\nbroken line\n")).load().size)
    }
}
