package com.personal.assistant.files

import com.personal.assistant.data.MiniJson
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Idea 16, first stage: a file as text, and as a table when it is CSV or TSV. Nothing in it is ever a command. */
class Document(
    val name: String,
    val kind: Kind,
    val lines: List<String>,
    /** The header and the rows of a CSV file; null otherwise. */
    val table: Table?,
    /** What was not read, so the answer never claims more than it saw. */
    val warnings: List<Warning>,
) {
    /** Names the stored original (idea 20); empty for a file kept by an earlier version. */
    var id: String = ""
    /** Position of the stored message that came with the file, or -1. */
    var at: Int = -1
    var fromAssistant: Boolean = false

    enum class Kind { TEXT, CSV, JSON, HTML, DOCX, XLSX, ZIP, PDF, IMAGE, ODT, PPTX, EPUB, RTF }
    enum class Warning { NOT_VALID_JSON, UNEVEN_ROWS, TOO_MANY_LINES, GUESSED_ENCODING, TABLE_FIRST_SHEET, FIRST_PAGES_ONLY, FROM_OCR }
    enum class Refusal { TOO_LARGE, EMPTY, NOT_TEXT, NOT_SUPPORTED, DAMAGED, NO_TEXT, NO_OCR }

    sealed interface Read {
        data class Ok(val document: Document, val original: ByteArray? = null) : Read
        data class Refused(val why: Refusal) : Read
    }

    companion object {
        const val MAX_BYTES = 2 * 1024 * 1024
        const val MAX_LINES = 50_000
        /** DOCX, XLSX and ZIP are compressed and often carry pictures. */
        const val MAX_PACKED_BYTES = 10 * 1024 * 1024
        const val MAX_PICTURE_BYTES = 20 * 1024 * 1024
        private val PICTURES = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")

        fun isPicture(name: String) = name.substringAfterLast('.', "").lowercase() in PICTURES

        private val PACKED = setOf("docx", "xlsx", "zip", "skill", "odt", "pptx", "epub")
        private val INSIDE_ZIP = setOf("txt", "md", "csv", "tsv", "json", "html", "htm", "rtf", "docx", "xlsx", "odt", "pptx", "epub")

        fun limit(name: String) = if (isPicture(name)) MAX_PICTURE_BYTES else if (name.substringAfterLast('.', "").lowercase().let { it in PACKED || it == "pdf" }) MAX_PACKED_BYTES else MAX_BYTES

        /** Formats of later stages: said plainly instead of being shown as garbage. */
        private val LATER = setOf("pdf", "doc", "xls", "ppt", "jpg", "jpeg", "png", "gif", "webp")
        private val MAGIC = listOf("%PDF", "PK\u0003\u0004", "\u0089PNG", "\u00FF\u00D8\u00FF", "GIF8")

        fun read(name: String, bytes: ByteArray): Read {
            if (bytes.size > limit(name)) return Read.Refused(Refusal.TOO_LARGE)
            if (bytes.isEmpty()) return Read.Refused(Refusal.EMPTY)
            val extension = name.substringAfterLast('.', "").lowercase()
            if (extension in PACKED) return packed(name, extension, bytes)
            val head = String(bytes, 0, minOf(bytes.size, 5), Charsets.ISO_8859_1)
            if (extension == "rtf" || head.startsWith("{\\rtf")) return extracted(name, Kind.RTF, Rtf.text(bytes), emptyList())
            if (extension in LATER || MAGIC.any { head.startsWith(it) }) return Read.Refused(Refusal.NOT_SUPPORTED)
            val (text, guessed) = decode(bytes) ?: return Read.Refused(Refusal.NOT_TEXT)
            if (text.isBlank()) return Read.Refused(Refusal.EMPTY)

            val kind = when {
                extension == "csv" || extension == "tsv" -> Kind.CSV
                extension == "json" -> Kind.JSON
                extension == "html" || extension == "htm" ||
                    text.trimStart().take(15).lowercase().let { it.startsWith("<!doctype html") || it.startsWith("<html") } -> Kind.HTML
                else -> Kind.TEXT
            }
            val warnings = ArrayList<Warning>()
            if (guessed) warnings.add(Warning.GUESSED_ENCODING)
            val shown = if (kind == Kind.HTML) Html.text(text) else text
            if (kind == Kind.JSON && runCatching { MiniJson.parse(text) }.isFailure) warnings.add(Warning.NOT_VALID_JSON)
            var lines = shown.replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n').split('\n')
            if (lines.size > MAX_LINES) {
                lines = lines.take(MAX_LINES)
                warnings.add(Warning.TOO_MANY_LINES)
            }
            val table = if (kind == Kind.CSV) Table.parse(lines.joinToString("\n"), if (extension == "tsv") '\t' else null) else null
            if (table?.uneven == true) warnings.add(Warning.UNEVEN_ROWS)
            return Read.Ok(Document(name, kind, lines, table, warnings))
        }

        /** Words that another reader took out of a PDF or a picture. */
        fun extracted(name: String, kind: Kind, text: String, warnings: List<Warning>): Read {
            var lines = text.replace("\r\n", "\n").replace('\r', '\n').trim().split('\n')
            if (lines.all { it.isBlank() }) return Read.Refused(Refusal.NO_TEXT)
            val all = warnings.toMutableList()
            if (lines.size > MAX_LINES) {
                lines = lines.take(MAX_LINES)
                all.add(Warning.TOO_MANY_LINES)
            }
            return Read.Ok(Document(name, kind, lines, null, all))
        }

        /** The names, then what could be read of the files inside. */
        private fun archive(bytes: ByteArray): List<String> {
            fun extension(name: String) = name.substringAfterLast('.', "").lowercase()
            val archive = Office.archive(bytes) { extension(it) in INSIDE_ZIP }
            val out = ArrayList(archive.names)
            for ((inner, content) in archive.files) {
                val read = read(inner, content) as? Read.Ok ?: continue
                out.add("## $inner")
                out.addAll(read.document.lines)
                if (out.size > MAX_LINES) break
            }
            return out
        }

        private fun packed(name: String, extension: String, bytes: ByteArray): Read {
            val warnings = ArrayList<Warning>()
            var table: Table? = null
            var kind = Kind.ZIP
            var lines = try {
                when (extension) {
                    "docx" -> {
                        kind = Kind.DOCX
                        Office.docx(bytes).trimEnd('\n').split('\n')
                    }
                    "xlsx" -> {
                        kind = Kind.XLSX
                        val sheets = Office.xlsx(bytes)
                        val rows = sheets.firstOrNull()?.rows.orEmpty()
                        val header = rows.firstOrNull()?.map { it.trim() }
                        // Excel leaves out empty cells at the end of a row.
                        if (header != null) table = Table(header, rows.drop(1), rows.any { it.size > header.size })
                        if (table?.uneven == true) warnings.add(Warning.UNEVEN_ROWS)
                        if (sheets.size > 1) warnings.add(Warning.TABLE_FIRST_SHEET)
                        sheets.flatMap { sheet -> listOf("## ${sheet.name}") + sheet.rows.map { it.joinToString(" | ") } }
                            .let { if (sheets.all { s -> s.rows.isEmpty() }) emptyList() else it }
                    }
                    "odt" -> {
                        kind = Kind.ODT
                        Office.odt(bytes).trim().split('\n')
                    }
                    "pptx" -> {
                        kind = Kind.PPTX
                        Office.pptx(bytes).split('\n')
                    }
                    "epub" -> {
                        kind = Kind.EPUB
                        Office.epub(bytes).split('\n')
                    }
                    else -> archive(bytes)
                }
            } catch (e: Exception) {
                // Broken, locked by a password, or unpacking past the cap.
                return Read.Refused(Refusal.DAMAGED)
            }
            if (lines.all { it.isBlank() }) return Read.Refused(Refusal.EMPTY)
            if (lines.size > MAX_LINES) {
                lines = lines.take(MAX_LINES)
                warnings.add(Warning.TOO_MANY_LINES)
            }
            return Read.Ok(Document(name, kind, lines, table, warnings))
        }

        /** The text and whether the encoding had to be guessed; null when this is not text. */
        private fun decode(bytes: ByteArray): Pair<String, Boolean>? {
            fun from(start: Int, charset: Charset) = String(bytes, start, bytes.size - start, charset)
            val a = bytes[0].toInt() and 0xFF
            val b = bytes.getOrNull(1)?.toInt()?.and(0xFF)
            if (a == 0xFF && b == 0xFE) return from(2, Charsets.UTF_16LE) to false
            if (a == 0xFE && b == 0xFF) return from(2, Charsets.UTF_16BE) to false
            if (bytes.any { it == 0.toByte() }) return null
            val bom = bytes.size >= 3 && a == 0xEF && b == 0xBB && (bytes[2].toInt() and 0xFF) == 0xBF
            val start = if (bom) 3 else 0
            val strict = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            return try {
                strict.decode(ByteBuffer.wrap(bytes, start, bytes.size - start)).toString() to false
            } catch (e: CharacterCodingException) {
                // Old Arabic files are almost always Windows-1256.
                from(start, Charset.forName("windows-1256")) to true
            }
        }
    }
}
