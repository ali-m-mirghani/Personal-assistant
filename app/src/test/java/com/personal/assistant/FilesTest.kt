package com.personal.assistant

import com.personal.assistant.files.Document
import com.personal.assistant.files.FileDesk
import com.personal.assistant.files.Table
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class FilesTest {
    private fun read(name: String, text: String) = read(name, text.toByteArray(Charsets.UTF_8))
    private fun read(name: String, bytes: ByteArray) = (Document.read(name, bytes) as Document.Read.Ok).document
    private fun refused(name: String, bytes: ByteArray) = (Document.read(name, bytes) as Document.Read.Refused).why
    private fun say(d: Document, q: String) = (FileDesk.plan(d, q) as FileDesk.Reply.Say).text

    private val csv = "الصنف,السعر,المدينة\nقلم,\"1,250.50\",القاهرة\nدفتر,٢٠,الإسكندرية\n\"حقيبة, كبيرة\",غير محدد,القاهرة\n"

    @Test fun figuresAreExactAndSayWhatWasLeftOut() {
        val d = read("a.csv", csv)
        val sum = say(d, "مجموع عمود السعر")
        assertTrue(sum, sum.contains("1270.5") && sum.contains("من 2 قيمة") && sum.contains("تُركت 1"))
        assertTrue(say(d, "متوسط عمود سعر").contains("635.25"))
        assertTrue(say(d, "أصغر قيمة في عمود 2").contains(": 20 "))
        assertTrue(say(d, "مجموع عمود الوزن").startsWith("لا أعرف العمود"))
        assertEquals("عدد الصفوف: 3", say(d, "عدد الصفوف؟"))
    }

    @Test fun rowsSortAndFilter() {
        val d = read("a.csv", csv)
        assertEquals(3, say(d, "صفوف المدينة = القاهرة").lines().size)
        val sorted = say(d, "رتب الملف حسب السعر تنازلياً").lines()
        assertTrue(sorted[1].startsWith("قلم"))
        assertTrue(sorted[2].startsWith("دفتر"))
        assertNull(Table.number("1,5"))
    }

    @Test fun quotesSeparatorsAndUnevenRows() {
        val t = Table.parse("a;b\n\"x;\"\"y\"\"\nz\";2\n3\n")!!
        assertEquals(listOf("x;\"y\"\nz", "2"), t.rows[0])
        assertTrue(t.uneven)
    }

    @Test fun encodings() {
        val old = read("a.txt", "مرحبا بالعالم".toByteArray(Charset.forName("windows-1256")))
        assertEquals("مرحبا بالعالم", old.lines.single())
        assertTrue(Document.Warning.GUESSED_ENCODING in old.warnings)
        assertEquals("hi", read("a.txt", byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "hi".toByteArray()).lines.single())
        assertEquals("hi", read("a.txt", byteArrayOf(-1, -2) + "hi".toByteArray(Charsets.UTF_16LE)).lines.single())
    }

    @Test fun whatCannotBeReadIsRefused() {
        assertEquals(Document.Refusal.NOT_SUPPORTED, refused("a.pdf", "x".toByteArray()))
        assertEquals(Document.Refusal.NOT_SUPPORTED, refused("renamed.txt", "%PDF-1.7".toByteArray()))
        assertEquals(Document.Refusal.NOT_TEXT, refused("a.bin", byteArrayOf(1, 0, 2)))
        assertEquals(Document.Refusal.EMPTY, refused("a.txt", ByteArray(0)))
        assertEquals(Document.Refusal.TOO_LARGE, refused("a.txt", ByteArray(Document.MAX_BYTES + 1) { 65 }))
    }

    @Test fun htmlKeepsWordsOnlyAndBrokenJsonIsSaid() {
        val d = read("p.html", "<html><head><script>send()</script></head><body><p>A &amp; B</p><div>C</div></body></html>")
        assertEquals(listOf("A & B", "C"), d.lines)
        assertTrue(Document.Warning.NOT_VALID_JSON in read("a.json", "{\"a\":").warnings)
        assertTrue(read("a.json", "{\"a\":1}").warnings.isEmpty())
    }

    private fun zip(vararg parts: Pair<String, String>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { z ->
            parts.forEach { (name, text) ->
                z.putNextEntry(java.util.zip.ZipEntry(name))
                z.write(text.toByteArray())
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test fun wordExcelAndZip() {
        val word = read("a.docx", zip("word/document.xml" to "<w:p><w:r><w:t>A &amp; </w:t><w:t xml:space=\"preserve\">B</w:t></w:r></w:p><w:p><w:t>C</w:t></w:p>"))
        assertEquals(listOf("A & B", "C"), word.lines)
        val sheet = read(
            "a.xlsx", zip(
                "xl/workbook.xml" to "<sheets><sheet name=\"s\" sheetId=\"1\" r:id=\"rId1\"/></sheets>",
                "xl/_rels/workbook.xml.rels" to "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/>",
                "xl/sharedStrings.xml" to "<si><t>item</t></si><si><t>price</t></si>",
                "xl/worksheets/sheet1.xml" to "<row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c></row>" +
                    "<row r=\"2\"><c r=\"A2\" s=\"1\"/><c r=\"B2\"><v>1.2E3</v></c></row>"
            )
        )
        assertTrue(say(sheet, "sum of column price").contains("1200"))
        assertEquals(listOf("x/y.bin"), read("a.zip", zip("x/y.bin" to "hi")).lines)
        assertEquals(Document.Refusal.DAMAGED, refused("a.docx", "not a zip".toByteArray()))
    }

    @Test fun richTextOpenDocumentAndInsideZip() {
        val rtf = read("a.rtf", "{\\rtf1\\ansi\\ansicpg1256{\\fonttbl{\\f0 Arial;}}\\'e3\\u1585?\\par ok}")
        assertEquals(listOf("مر", "ok"), rtf.lines)
        val odt = read("a.odt", zip("content.xml" to "<office:body><text:h>T</text:h><text:p>a<text:s/>b</text:p></office:body>"))
        assertEquals(listOf("T", "a b"), odt.lines)
        assertEquals(listOf("n.txt", "## n.txt", "hello"), read("a.zip", zip("n.txt" to "hello")).lines)
    }

    @Test fun piecesNameTheirPageAndEveryFileIsAsked() {
        val a = read("a.txt", "## p. 1\nnothing\n## p. 2\nthe budget is 50")
        val b = read("b.txt", "other words")
        val picked = com.personal.assistant.files.FileChat.pick(listOf(a, b), "what is the budget?")
        assertEquals("a.txt · p. 2", picked.first().source)
        assertTrue(picked.any { it.file == "b.txt" })
        assertTrue("root ::= reply" in com.personal.assistant.ai.GrammarBuilder.build(emptyList()))
    }

    @Test fun wordsFromAnotherReader() {
        val ok = Document.extracted("a.jpg", Document.Kind.IMAGE, "a\r\nb\n", listOf(Document.Warning.FROM_OCR))
        assertEquals(listOf("a", "b"), (ok as Document.Read.Ok).document.lines)
        val empty = Document.extracted("a.jpg", Document.Kind.IMAGE, "  \n ", emptyList())
        assertEquals(Document.Refusal.NO_TEXT, (empty as Document.Read.Refused).why)
    }

    @Test fun searchQuoteAndCloudExcerpt() {
        val d = read("n.txt", "سطر أول\nموعد الاجتماع يوم الأحد\n" + "حشو\n".repeat(3000))
        assertTrue(say(d, "ابحث في الملف عن الاجتماع").contains("2: موعد"))
        assertTrue(say(d, "اسأل الملف: متى الاجتماع؟").contains("2: موعد"))
        val cloud = FileDesk.plan(d, "اسأل السحابة عن الملف: متى الاجتماع") as FileDesk.Reply.Cloud
        assertTrue(cloud.cut && cloud.excerpt.length <= FileDesk.CLOUD_CHARS && cloud.excerpt.contains("الأحد"))
        assertNull(FileDesk.plan(d, "اتصل بأحمد"))
        assertNull(FileDesk.plan(d, "الطقس"))
    }
}
