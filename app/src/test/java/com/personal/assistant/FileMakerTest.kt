package com.personal.assistant

import com.personal.assistant.files.DeviceFiles
import com.personal.assistant.files.Document
import com.personal.assistant.files.FileMaker
import com.personal.assistant.files.FileMaker.Change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileMakerTest {
    private val arabic = "# تقرير المبيعات\n\nنص <أول> & \"ثان\"\n- بند\n\n| المدينة | السعر |\n|---|---|\n| القاهرة | 5 |"
    private val english = "# Sales report\n\nFirst <line> & \"more\"\n- item\n\n| City | Price |\n|---|---|\n| Cairo | 5 |"

    private fun made(name: String, content: String): Document {
        val bytes = FileMaker.bytes(name, content)!!
        System.getProperty("out")?.let { java.io.File(it, name).writeBytes(bytes) }
        return FileMaker.document(name, content, bytes)!!
    }

    @Test fun everyFormatIsReadBack() {
        for ((lang, content) in listOf("ar" to arabic, "en" to english)) {
            val word = if (lang == "ar") "القاهرة" else "Cairo"
            for (extension in listOf("txt", "md", "html", "docx", "pptx")) {
                val document = made("$lang.$extension", content)
                assertTrue(extension, document.lines.any { word in it })
                assertTrue(document.fromAssistant)
            }
            val table = "الاسم,السعر\n$word,5\n\"a, b\",007"
            for (extension in listOf("csv", "xlsx")) {
                val read = made("t-$lang.$extension", table).table!!
                assertEquals(listOf("الاسم", "السعر"), read.header)
                assertEquals(listOf(listOf(word, "5"), listOf("a, b", "007")), read.rows)
            }
        }
    }

    @Test fun formulasStayText() {
        val text = FileMaker.bytes("a.csv", "a,b\n=1+1,-5")!!.toString(Charsets.UTF_8)
        assertTrue(text.contains("'=1+1,-5"))
    }

    @Test fun nothingToPutGivesNoFile() {
        assertNull(FileMaker.bytes("a.docx", "  "))
        assertNull(FileMaker.bytes("a.pdf", "x"))
        assertNull(FileMaker.bytes("a.exe", "x"))
    }

    @Test fun commandsAndChanges() {
        assertEquals(DeviceFiles.Command.Write("خطة.pptx", "القراءة"), DeviceFiles.command("اكتب ملف خطة.pptx عن القراءة"))
        assertEquals(DeviceFiles.Command.Write("plan.txt", "reading"), DeviceFiles.command("write a file plan about reading"))
        assertEquals(Change.Replace("قديم", "جديد"), FileMaker.change("استبدل «قديم» بـ «جديد» في الملف"))
        assertEquals(Change.Replace("old", ""), FileMaker.change("replace \"old\" with \"\" in the file"))
        assertEquals(Change.Convert("docx"), FileMaker.change("حوّل الملف إلى وورد"))
        assertEquals(Change.Append("x"), FileMaker.change("add to the file: x"))
        assertNull(FileMaker.change("أزل الملف"))
        assertNull(FileMaker.change("convert the file to exe"))
    }

    @Test fun theOriginalKeepsItsName() {
        assertEquals("a (2).txt", FileMaker.newName("a.txt", "txt", listOf("a.txt")))
        assertEquals("a (3).txt", FileMaker.newName("a (2).txt", "txt", listOf("a.txt", "A (2).txt")))
        assertEquals("a.pdf", FileMaker.newName("a.txt", "pdf", listOf("a.txt")))
    }

    @Test fun sourcesLoseNothing() {
        val sheet = (Document.read("a.csv", "a,b\n1,\"x|y\"".toByteArray()) as Document.Read.Ok).document
        assertEquals("a,b\n1,\"x|y\"", FileMaker.source(sheet, null, "xlsx"))
        assertEquals(listOf("1", "x|y"), FileMaker.blocks(FileMaker.source(sheet, null, "docx")!!).single().rows!![1])
        val text = (Document.read("a.txt", "one, two".toByteArray()) as Document.Read.Ok).document
        assertNull(FileMaker.source(text, null, "xlsx"))
        assertNotNull(FileMaker.source(text, null, "pdf"))
        assertNull(FileMaker.apply("one", Change.Replace("two", "three"), "txt"))
    }
}
