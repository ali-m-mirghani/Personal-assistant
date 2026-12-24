package com.personal.assistant.files

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * The text read from the files of one conversation (idea 16), kept beside it. The files themselves are not
 * copied, so nothing is read or OCRed twice.
 */
object ChatFiles {
    private const val VERSION = 2
    /** Characters kept for one conversation, so that backups stay within their limit. */
    const val MAX_CHARS = 2_000_000

    private fun size(d: Document) = d.lines.sumOf { it.length + 1 } +
        (d.table?.let { t -> (t.rows + listOf(t.header)).sumOf { r -> r.sumOf { it.length + 1 } } } ?: 0)

    /** The newest files that fit within [max], in their order. */
    fun fitting(documents: List<Document>, max: Int = MAX_CHARS): List<Document> {
        var left = max
        return documents.asReversed().takeWhile { left -= size(it); left >= 0 }.asReversed()
    }

    fun encode(documents: List<Document>): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        fun text(s: String) {
            val b = s.toByteArray(Charsets.UTF_8)
            out.writeInt(b.size)
            out.write(b)
        }
        fun list(items: List<String>) {
            out.writeInt(items.size)
            items.forEach(::text)
        }
        out.writeInt(VERSION)
        out.writeInt(documents.size)
        for (d in documents) {
            text(d.name)
            text(d.id)
            out.writeInt(d.at)
            out.writeBoolean(d.fromAssistant)
            text(d.kind.name)
            list(d.warnings.map { it.name })
            list(d.lines)
            out.writeBoolean(d.table != null)
            d.table?.let { t ->
                out.writeBoolean(t.uneven)
                list(t.header)
                out.writeInt(t.rows.size)
                t.rows.forEach(::list)
            }
        }
        out.flush()
        return bytes.toByteArray()
    }

    /** Empty when the bytes are damaged or from a version this one does not know. */
    fun decode(bytes: ByteArray): List<Document> = runCatching {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        fun count() = input.readInt().also { require(it in 0..bytes.size) }
        fun text() = String(ByteArray(count()).also(input::readFully), Charsets.UTF_8)
        fun list() = List(count()) { text() }
        val version = input.readInt()
        require(version in 1..VERSION)
        List(count()) {
            val name = text()
            // Version 1 (0.35.0) had no original, position or author.
            val id = if (version >= 2) text() else ""
            val at = if (version >= 2) input.readInt() else -1
            val fromAssistant = version >= 2 && input.readBoolean()
            val kind = Document.Kind.valueOf(text())
            val warnings = list().mapNotNull { w -> Document.Warning.values().firstOrNull { it.name == w } }
            val lines = list()
            val table = if (!input.readBoolean()) null else {
                val uneven = input.readBoolean()
                val header = list()
                Table(header, List(count()) { list() }, uneven)
            }
            Document(name, kind, lines, table, warnings).also {
                it.id = id
                it.at = at
                it.fromAssistant = fromAssistant
            }
        }
    }.getOrDefault(emptyList())
}
