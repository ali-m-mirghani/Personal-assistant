package com.personal.assistant

import com.personal.assistant.data.Conversations
import com.personal.assistant.files.ChatFiles
import com.personal.assistant.files.Document
import com.personal.assistant.files.FileDesk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChatFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun csv(name: String, text: String) = (Document.read(name, text.toByteArray()) as Document.Read.Ok).document

    private val arabic = csv("مصاريف.csv", "البند,المبلغ\nقهوة,10\nكتب,25.5")
    private val english = csv("costs.csv", "item,amount\ncoffee,4\nbooks,6")

    @Test fun filesComeBackAsTheyWere() {
        val back = ChatFiles.decode(ChatFiles.encode(listOf(arabic, english)))
        assertEquals(listOf("مصاريف.csv", "costs.csv"), back.map { it.name })
        assertEquals(arabic.lines, back[0].lines)
        assertEquals(arabic.table!!.rows, back[0].table!!.rows)
        assertTrue(ChatFiles.decode(byteArrayOf(1, 2, 3)).isEmpty())
    }

    @Test fun oldestFilesGiveWayWhenTooLarge() {
        assertEquals(listOf("costs.csv"), ChatFiles.fitting(listOf(arabic, english), 70).map { it.name })
    }

    @Test fun filesStayWithTheirChatAndGoWithIt() {
        val dir = tmp.newFolder("chats")
        val log = Conversations(dir)
        log.setFiles(listOf(arabic))
        log.append(false, "📎")
        val first = log.currentId
        log.startNew()
        assertTrue(log.attached().isEmpty())
        assertEquals("مصاريف.csv", Conversations(dir).attached(first).single().name)
        log.delete(first)
        assertTrue(dir.list().orEmpty().none { it.endsWith(".files") })
    }

    @Test fun ordinaryQuestionsAreComputedOnWholeColumns() {
        assertTrue(FileDesk.compute(listOf(arabic), "كم مجموع المبلغ؟")!!.contains("35.5"))
        assertTrue(FileDesk.compute(listOf(english), "what is the average amount")!!.contains("5"))
        assertNotNull(FileDesk.compute(listOf(english, english), "total amount"))
        // A word that could narrow the rows is left to the model.
        assertNull(FileDesk.compute(listOf(english), "total amount for coffee"))
        assertNull(FileDesk.compute(listOf(arabic), "ما هذا الملف؟"))
    }
}
