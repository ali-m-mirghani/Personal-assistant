package com.personal.assistant.files

/** Idea 20: how a file is shown. */
object Preview {
    enum class Mode { PDF, PICTURE, WEB, TABLE, MARKDOWN, TEXT, LIST }

    fun mode(document: Document, hasOriginal: Boolean, onDisk: Boolean): Mode = when (document.kind) {
        // PdfRenderer reads from a file; a private chat has none.
        Document.Kind.PDF -> if (onDisk) Mode.PDF else Mode.TEXT
        Document.Kind.IMAGE -> if (hasOriginal) Mode.PICTURE else Mode.TEXT
        Document.Kind.HTML -> if (hasOriginal) Mode.WEB else Mode.TEXT
        Document.Kind.CSV, Document.Kind.XLSX -> Mode.TABLE
        Document.Kind.ZIP -> Mode.LIST
        else -> if (document.name.endsWith(".md", true)) Mode.MARKDOWN else Mode.TEXT
    }

    fun approximate(kind: Document.Kind) = kind in setOf(Document.Kind.DOCX, Document.Kind.ODT, Document.Kind.PPTX)

    /** Sheet name and rows. A CSV file is one sheet without a name. */
    fun sheets(document: Document): List<Pair<String, List<List<String>>>> {
        val table = document.table
        if (document.kind == Document.Kind.CSV && table != null) return listOf("" to listOf(table.header) + table.rows)
        val out = ArrayList<Pair<String, ArrayList<List<String>>>>()
        for (line in document.lines) {
            if (line.startsWith("## ")) out.add(line.drop(3) to ArrayList())
            else {
                if (out.isEmpty()) out.add("" to ArrayList())
                out.last().second.add(line.split(" | "))
            }
        }
        return out
    }

    /** The names in an archive, without the text of the files read from it. */
    fun listing(lines: List<String>) = lines.takeWhile { !it.startsWith("## ") }

    /** A name that stays inside the folder it is written to. */
    fun safeName(name: String): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").takeLast(100)
        return if (clean.isBlank() || clean.all { it == '.' }) "file" else clean
    }

    /** Without the original only the text can leave. */
    fun outName(name: String, hasOriginal: Boolean) = safeName(if (hasOriginal) name else "$name.txt")

    private val TYPES = mapOf(
        "pdf" to "application/pdf", "txt" to "text/plain", "md" to "text/markdown", "csv" to "text/csv",
        "html" to "text/html", "htm" to "text/html", "json" to "application/json", "zip" to "application/zip",
        "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif", "webp" to "image/webp",
        "rtf" to "application/rtf", "epub" to "application/epub+zip",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "odt" to "application/vnd.oasis.opendocument.text",
    )

    fun type(name: String) = TYPES[name.substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"

    /** A page gets no network, frames, forms or outside files. */
    fun sealed(html: String) = "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; " +
        "style-src 'unsafe-inline'; img-src data:; script-src 'unsafe-inline'; form-action 'none'\">" + html
}
