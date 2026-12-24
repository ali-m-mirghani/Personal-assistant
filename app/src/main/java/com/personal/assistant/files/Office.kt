package com.personal.assistant.files

import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * Office documents, books and ZIP (idea 16). Everything is read in memory and nothing is extracted to disk. What is
 * unpacked is capped, so a small file cannot grow without end.
 */
object Office {
    const val MAX_PART = 8 * 1024 * 1024
    const val MAX_ENTRIES = 2000
    private const val MAX_COLUMNS = 200
    const val MAX_INNER = 20

    class Sheet(val name: String, val rows: List<List<String>>)

    private fun <T> zip(bytes: ByteArray, block: (ZipInputStream) -> T) = ZipInputStream(bytes.inputStream()).use(block)

    /** The wanted parts as text; a part over [MAX_PART] fails the whole read. */
    private fun parts(bytes: ByteArray, wanted: (String) -> Boolean): Map<String, String> = zip(bytes) { input ->
        val out = HashMap<String, String>()
        var total = 0
        var seen = 0
        val buffer = ByteArray(16 * 1024)
        while (seen++ < MAX_ENTRIES) {
            val entry = input.nextEntry ?: break
            if (!wanted(entry.name)) continue
            val part = ByteArrayOutputStream()
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                require(total <= MAX_PART) { "too large" }
                part.write(buffer, 0, n)
            }
            out[entry.name] = part.toString("UTF-8")
        }
        out
    }

    private val entity = Regex("&(#x?[0-9a-fA-F]{1,6}|amp|lt|gt|quot|apos);")

    private fun unescape(text: String) = entity.replace(text) { m ->
        when (val e = m.groupValues[1]) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            else -> {
                val code = if (e.startsWith("#x")) e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull()
                code?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) } ?: m.value
            }
        }
    }

    private val wordToken = Regex("<w:t(?:\\s[^>]*)?>([^<]*)</w:t>|<w:tab/>|<w:br\\s*/>|</w:p>")

    /** The paragraphs of a Word file. Headers, footnotes and deleted text are not read. */
    fun docx(bytes: ByteArray): String {
        val xml = parts(bytes) { it == "word/document.xml" }.getValue("word/document.xml")
        val out = StringBuilder()
        for (m in wordToken.findAll(xml)) {
            when {
                m.value.startsWith("<w:t>") || m.value.startsWith("<w:t ") -> out.append(unescape(m.groupValues[1]))
                m.value == "<w:tab/>" -> out.append('\t')
                else -> out.append('\n')
            }
        }
        return out.toString()
    }

    private val sharedItem = Regex("(?s)<si>(.*?)</si>")
    private val textRun = Regex("<t(?:\\s[^>]*)?>([^<]*)</t>")
    private val phonetic = Regex("(?s)<rPh\\b.*?</rPh>")
    private val row = Regex("(?s)<row\\b[^>]*?(?<!/)>(.*?)</row>")
    private val cell = Regex("(?s)<c\\b([^>]*?)(?:/>|>(.*?)</c>)")
    private val value = Regex("<v>([^<]*)</v>")

    private fun attribute(tag: String, name: String) = Regex("(?:^|\\s)$name=\"([^\"]*)\"").find(tag)?.groupValues?.get(1)

    private fun words(xml: String) = textRun.findAll(phonetic.replace(xml, "")).joinToString("") { unescape(it.groupValues[1]) }

    /** Every sheet in tab order. Formulas show their saved result. */
    fun xlsx(bytes: ByteArray): List<Sheet> {
        val all = parts(bytes) { it.startsWith("xl/") && (it.endsWith(".xml") || it.endsWith(".rels")) }
        val relations = Regex("<Relationship\\s[^>]*>").findAll(all.getValue("xl/_rels/workbook.xml.rels"))
            .associate { attribute(it.value, "Id") to attribute(it.value, "Target") }
        val shared = sharedItem.findAll(all["xl/sharedStrings.xml"].orEmpty()).map { words(it.groupValues[1]) }.toList()
        val dates = dateStyles(all["xl/styles.xml"].orEmpty())
        var left = Document.MAX_LINES
        return Regex("<sheet\\s[^>]*>").findAll(all.getValue("xl/workbook.xml")).map { it.value }.toList().map { sheet ->
            val target = relations[attribute(sheet, "r:id")]!!
            val path = if (target.startsWith("/")) target.drop(1) else "xl/$target"
            val rows = rows(all.getValue(path), shared, dates, left)
            left = maxOf(left - rows.size, 0)
            Sheet(unescape(attribute(sheet, "name").orEmpty()), rows)
        }
    }

    /** The cell styles whose number is a day. */
    private fun dateStyles(styles: String): Set<Int> {
        val custom = Regex("<numFmt\\s[^>]*>").findAll(styles).filter {
            val code = unescape(attribute(it.value, "formatCode").orEmpty()).replace(Regex("\"[^\"]*\"|\\[[^\\]]*]|\\\\."), "")
            code.any { c -> c in "ydYD" }
        }.mapNotNull { attribute(it.value, "numFmtId")?.toIntOrNull() }.toSet()
        val formats = Regex("(?s)<cellXfs[^>]*>(.*?)</cellXfs>").find(styles)?.groupValues?.get(1).orEmpty()
        return Regex("<xf\\b[^>]*>").findAll(formats).mapIndexedNotNull { index, xf ->
            val id = attribute(xf.value, "numFmtId")?.toIntOrNull()
            index.takeIf { id != null && (id in 14..17 || id == 22 || id in custom) }
        }.toSet()
    }

    private fun day(raw: String): String? = raw.toDoubleOrNull()?.takeIf { it >= 61 && it < 2_958_466 }
        ?.let { java.time.LocalDate.of(1899, 12, 30).plusDays(it.toLong()).toString() }

    private fun rows(xml: String, shared: List<String>, dates: Set<Int>, max: Int): List<List<String>> {
        val rows = ArrayList<List<String>>()
        for (r in row.findAll(xml)) {
            if (rows.size >= max) break
            val cells = ArrayList<String>()
            for (c in cell.findAll(r.groupValues[1])) {
                val tag = c.groupValues[1]
                val body = c.groupValues[2]
                val letters = attribute(tag, "r")?.takeWhile { it.isLetter() }
                val at = if (letters.isNullOrEmpty()) cells.size
                else letters.fold(0) { n, ch -> minOf(n * 26 + (ch.uppercaseChar() - 'A' + 1), MAX_COLUMNS + 1) } - 1
                if (at !in 0 until MAX_COLUMNS) continue
                val raw = value.find(body)?.groupValues?.get(1).orEmpty()
                val text = when (attribute(tag, "t")) {
                    "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                    "inlineStr" -> words(body)
                    "str", "e" -> unescape(raw)
                    "b" -> if (raw == "1") "TRUE" else "FALSE"
                    else -> day(raw).takeIf { attribute(tag, "s")?.toIntOrNull() in dates } ?: plain(raw)
                }
                while (cells.size < at) cells.add("")
                if (cells.size == at) cells.add(text) else cells[at] = text
            }
            if (cells.any { it.isNotBlank() }) rows.add(cells)
        }
        return rows
    }

    /** "1.2E7" as 12000000, and binary noise such as 0.30000000000000004 rounded away. */
    private fun plain(raw: String): String = raw.toBigDecimalOrNull()
        ?.takeIf { it.precision() - it.scale() in -20..30 }
        ?.round(java.math.MathContext(15))?.stripTrailingZeros()?.toPlainString() ?: raw

    private val odtToken = Regex("<text:tab\\s*/>|<text:line-break\\s*/>|<text:s\\b[^>]*/>|</text:p>|</text:h>|<[^>]*>")

    /** The paragraphs of an OpenDocument text. */
    fun odt(bytes: ByteArray): String {
        val xml = parts(bytes) { it == "content.xml" }.getValue("content.xml")
        val body = xml.substring(xml.indexOf("<office:body").coerceAtLeast(0))
        return unescape(odtToken.replace(body) {
            when {
                it.value.startsWith("<text:tab") -> "\t"
                it.value.startsWith("<text:s ") || it.value == "<text:s/>" -> " "
                it.value.startsWith("<text:line-break") || it.value == "</text:p>" || it.value == "</text:h>" -> "\n"
                else -> ""
            }
        })
    }

    private val slideText = Regex("<a:t>([^<]*)</a:t>|</a:p>")

    /** The text of each slide, in the order shown. */
    fun pptx(bytes: ByteArray): String {
        val all = parts(bytes) { it.startsWith("ppt/") && !it.startsWith("ppt/media/") && (it.endsWith(".xml") || it.endsWith(".rels")) }
        val relations = Regex("<Relationship\\s[^>]*>").findAll(all.getValue("ppt/_rels/presentation.xml.rels"))
            .associate { attribute(it.value, "Id") to attribute(it.value, "Target") }
        return Regex("<p:sldId\\s[^>]*>").findAll(all.getValue("ppt/presentation.xml")).toList().mapIndexed { index, id ->
            val target = relations[attribute(id.value, "r:id")]!!
            val xml = all.getValue(if (target.startsWith("/")) target.drop(1) else "ppt/$target")
            val text = slideText.findAll(xml).joinToString("") { if (it.value == "</a:p>") "\n" else unescape(it.groupValues[1]) }
            "## slide ${index + 1}\n${text.trim()}"
        }.joinToString("\n")
    }

    /** The chapters of a book in reading order. */
    fun epub(bytes: ByteArray): String {
        val all = parts(bytes) { name ->
            listOf(".xml", ".opf", ".html", ".xhtml", ".htm").any { name.endsWith(it, ignoreCase = true) }
        }
        val container = all.getValue("META-INF/container.xml")
        val path = attribute(Regex("<rootfile\\s[^>]*>").find(container)!!.value, "full-path")!!
        val book = all.getValue(path)
        val folder = path.substringBeforeLast('/', "")
        val items = Regex("<item\\s[^>]*>").findAll(book).associate { attribute(it.value, "id") to attribute(it.value, "href") }
        var chapter = 0
        return Regex("<itemref\\s[^>]*>").findAll(book).mapNotNull { ref ->
            val href = items[attribute(ref.value, "idref")]?.substringBefore('#')?.replace("%20", " ") ?: return@mapNotNull null
            val name = if (folder.isEmpty()) href else "$folder/$href"
            all[name]?.let { "## chapter ${++chapter}\n" + Html.text(it) }
        }.joinToString("\n")
    }

    class Archive(val names: List<String>, val files: List<Pair<String, ByteArray>>)

    /**
     * The names inside a ZIP, and the bytes of the first [MAX_INNER] files that [wanted] accepts, within
     * [MAX_PART] altogether. Nothing is written to disk and an inner ZIP is not opened.
     */
    fun archive(bytes: ByteArray, wanted: (String) -> Boolean): Archive = zip(bytes) { input ->
        val names = ArrayList<String>()
        val files = ArrayList<Pair<String, ByteArray>>()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (names.size <= MAX_ENTRIES) {
            val entry = input.nextEntry ?: break
            names.add(entry.name)
            if (entry.isDirectory || files.size >= MAX_INNER || !wanted(entry.name)) continue
            val part = ByteArrayOutputStream()
            var fits = true
            while (fits) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > MAX_PART) fits = false else part.write(buffer, 0, n)
            }
            if (!fits) break
            files.add(entry.name to part.toByteArray())
        }
        Archive(names, files)
    }
}
