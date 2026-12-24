package com.personal.assistant

import com.personal.assistant.data.Backup
import com.personal.assistant.data.Conversations
import com.personal.assistant.files.ChatFiles
import com.personal.assistant.files.Document
import com.personal.assistant.files.Preview
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PreviewTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun read(name: String, text: String) = (Document.read(name, text.toByteArray()) as Document.Read.Ok).document

    @Test fun eachKindHasItsView() {
        assertEquals(Preview.Mode.WEB, Preview.mode(read("صفحة.html", "<p>مرحبا</p>"), true, true))
        assertEquals(Preview.Mode.TEXT, Preview.mode(read("page.html", "<p>hi</p>"), false, false))
        assertEquals(Preview.Mode.MARKDOWN, Preview.mode(read("ملاحظة.md", "# عنوان"), true, true))
        val sheets = Preview.sheets(read("جدول.csv", "البند,المبلغ\nقهوة,10"))
        assertEquals(listOf("قهوة", "10"), sheets.single().second[1])
        assertEquals(listOf("a.txt"), Preview.listing(listOf("a.txt", "## a.txt", "body")))
    }

    @Test fun namesStayInTheirFolderAndPagesAreSealed() {
        assertEquals("file", Preview.safeName(".."))
        assertTrue('/' !in Preview.safeName("../../تقرير.pdf"))
        assertEquals("تقرير.pdf.txt", Preview.outName("تقرير.pdf", false))
        assertTrue(Preview.sealed("<p>x</p>").startsWith("<meta http-equiv=\"Content-Security-Policy\""))
    }

    @Test fun originalsGoWithTheirFileAndChat() {
        val dir = tmp.newFolder("chats")
        val log = Conversations(dir)
        val doc = read("a.txt", "hello").also { it.id = "5"; it.at = 0 }
        log.setOriginal("5", "hello".toByteArray())
        log.setFiles(listOf(doc))
        log.append(false, "📎")
        assertEquals("5", log.attached().single().id)
        log.setFiles(emptyList())
        assertNull(log.original("5"))
        log.setOriginal("6", byteArrayOf(1))
        log.delete(log.currentId)
        assertTrue(dir.list().orEmpty().none { it.endsWith(".blob") })
    }

    @Test fun backupTakesTheNewestOriginalsThatFit() {
        val root = tmp.newFolder("root")
        root.resolve("chats").mkdirs()
        root.resolve("chats/1.10.blob").writeBytes(ByteArray(6))
        root.resolve("chats/1.20.blob").writeBytes(ByteArray(6))
        assertEquals(listOf("chats/1.20.blob"), Backup.fitting(root, 8))
    }

    @Test fun filesOfTheEarlierVersionAreStillRead() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            fun text(s: String) { out.writeInt(s.toByteArray().size); out.write(s.toByteArray()) }
            out.writeInt(1); out.writeInt(1); text("قديم.txt"); text("TEXT"); out.writeInt(0)
            out.writeInt(1); text("سطر"); out.writeBoolean(false)
        }
        val old = ChatFiles.decode(bytes.toByteArray()).single()
        assertEquals("قديم.txt", old.name)
        assertEquals(-1, old.at)
    }
}
