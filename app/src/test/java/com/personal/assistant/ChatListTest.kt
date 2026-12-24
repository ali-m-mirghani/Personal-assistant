package com.personal.assistant

import com.personal.assistant.data.Backup
import com.personal.assistant.data.ChatLimit
import com.personal.assistant.data.ChatSections
import com.personal.assistant.data.Conversations
import com.personal.assistant.features.ChatPresence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneOffset

class ChatListTest {
    private fun root() = File.createTempFile("anvo", "").let { it.delete(); it.mkdirs(); it }

    private var now = 1_000L

    private fun chats(root: File) = Conversations(File(root, "chats"), clock = { now })

    private fun Conversations.fill(count: Int) {
        repeat(count) {
            startNew()
            now++
            append(true, "chat number $it")
        }
    }

    @Test fun nothingIsDeletedPastTheLimit() {
        val chats = chats(root())
        chats.fill(105)
        assertEquals(105, chats.list().size)
        chats.limit = 200
        chats.fill(100)
        assertEquals(205, chats.totalCount())
        chats.limit = 100
        assertEquals(205, chats.list().size)
        assertEquals(1, chats.list("number 104").size)
        chats.limit = 7
        assertEquals(100, chats.limit)
    }

    @Test fun pinnedFirstAndArchivedApart() {
        val chats = chats(root())
        chats.fill(3)
        val (newest, middle, oldest) = chats.list().map { it.id }
        chats.setMeta(oldest, Conversations.Meta(pinned = true, color = 2, icon = "⭐"))
        chats.setMeta(middle, Conversations.Meta(archived = true))
        assertEquals(listOf(oldest, newest), chats.list().map { it.id })
        assertEquals(listOf(middle), chats.list(archived = true).map { it.id })
        assertEquals(3, chats.list(archived = null).size)
        assertEquals(2, chats.activeCount())
        val pinned = chats.list().first()
        assertEquals(2, pinned.color)
        assertEquals("⭐", pinned.icon)
        // Writing in an archived chat brings it back.
        chats.open(middle)
        chats.append(true, "again")
        assertFalse(chats.meta(middle).archived)
        chats.delete(oldest)
        assertFalse(File(root(), "chats/$oldest.meta").exists())
        assertEquals(Conversations.Meta(), chats.meta(oldest))
    }

    @Test fun theBackupCarriesTheLimitAndTheMarks() {
        val from = root()
        val chats = chats(from)
        chats.fill(2)
        chats.limit = 150
        val id = chats.list().first().id
        chats.setMeta(id, Conversations.Meta(pinned = true))
        val data = Backup.create(from, "secret1".toCharArray())

        val to = root()
        Backup.restore(to, Backup.open(data, "secret1".toCharArray()))
        val restored = Conversations(File(to, "chats"))
        assertEquals(150, restored.limit)
        assertEquals(2, restored.list().size)
        assertTrue(restored.meta(id).pinned)

        // A backup from before the limit leaves this phone's limit alone.
        Backup.restore(to, Backup.open(data, "secret1".toCharArray()) - "chats/limit")
        assertEquals(150, restored.limit)
    }

    @Test fun theWarningStartsAtNineTenths() {
        assertEquals(ChatLimit.State.OK, ChatLimit.state(89, 100))
        assertEquals(ChatLimit.State.NEAR, ChatLimit.state(90, 100))
        assertEquals(ChatLimit.State.FULL, ChatLimit.state(100, 100))
        assertEquals(150, ChatLimit.raised(100))
        assertEquals(null, ChatLimit.raised(200))
    }

    @Test fun sectionsByDay() {
        val day = 86_400_000L
        val at = 100 * day + 3_600_000
        fun of(pinned: Boolean, time: Long) = ChatSections.of(pinned, time, at, ZoneOffset.UTC)
        assertEquals(ChatSections.Section.PINNED, of(true, 0))
        assertEquals(ChatSections.Section.TODAY, of(false, 100 * day))
        assertEquals(ChatSections.Section.WEEK, of(false, 100 * day - 1))
        assertEquals(ChatSections.Section.WEEK, of(false, 94 * day))
        assertEquals(ChatSections.Section.OLDER, of(false, 94 * day - 1))
    }

    @Test fun theChatIsInFrontOnlyWhenNothingCoversIt() {
        assertFalse(ChatPresence.visible)
        ChatPresence.activityStarted()
        ChatPresence.chatShown()
        assertTrue(ChatPresence.visible)
        ChatPresence.covered(true)
        assertFalse(ChatPresence.visible)
        ChatPresence.covered(false)
        ChatPresence.activityStopped()
        assertFalse(ChatPresence.visible)
        ChatPresence.chatHidden()
    }
}
