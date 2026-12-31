package com.personal.assistant.features

/**
 * The Markdown that models write (idea 60): headings, lists, quotes, tables, code and formulas. Plain lines
 * stay as they are, line breaks included, so answers without Markdown look as before.
 */
object Markdown {
    data class Span(
        val text: String,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val code: Boolean = false,
        val strike: Boolean = false,
        val link: String? = null,
    )

    sealed interface Block {
        data class Heading(val level: Int, val spans: List<Span>) : Block
        data class Paragraph(val spans: List<Span>) : Block
        /** [marker] is "•" or the number as written; [depth] starts at 0. */
        data class Item(val marker: String, val depth: Int, val spans: List<Span>) : Block
        data class Quote(val spans: List<Span>) : Block
        object Rule : Block
        data class Code(val language: String, val text: String) : Block
        data class Table(val header: List<List<Span>>, val rows: List<List<List<Span>>>) : Block
        data class Math(val text: String) : Block
    }

    private val FENCE = Regex("^\\s*(```+|~~~+)\\s*([\\w+#.-]*)\\s*$")
    private val HEADING = Regex("^\\s{0,3}(#{1,6})\\s+(.*?)(?:\\s+#+)?\\s*$")
    private val RULE = Regex("^\\s{0,3}([-*_])(?:\\s*\\1){2,}\\s*$")
    private val BULLET = Regex("^(\\s*)[-*+•]\\s+(.*)$")
    private val NUMBER = Regex("^(\\s*)([0-9٠-٩]{1,3}[.)])\\s+(.*)$")
    private val QUOTE = Regex("^\\s{0,3}>\\s?(.*)$")
    private val TABLE_LINE = Regex("^\\s*\\|?(?:\\s*:?-+:?\\s*\\|)+(?:\\s*:?-+:?\\s*)?$")

    fun parse(text: String): List<Block> {
        val lines = text.replace("\r", "").split('\n')
        val out = ArrayList<Block>()
        val paragraph = ArrayList<String>()
        val quote = ArrayList<String>()

        fun flush() {
            if (paragraph.isNotEmpty()) out.add(Block.Paragraph(inline(paragraph.joinToString("\n"))))
            if (quote.isNotEmpty()) out.add(Block.Quote(inline(quote.joinToString("\n"))))
            paragraph.clear()
            quote.clear()
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            val fence = FENCE.find(line)
            if (fence != null) {
                flush()
                val mark = fence.groupValues[1]
                val body = ArrayList<String>()
                i++
                // A fence still open (a reply being written) takes the rest.
                while (i < lines.size && !lines[i].trim().startsWith(mark)) body.add(lines[i++])
                out.add(Block.Code(fence.groupValues[2], body.joinToString("\n")))
                i++
                continue
            }
            val close = if (trimmed.startsWith("$$")) "$$" else if (trimmed.startsWith("\\[")) "\\]" else null
            if (close != null) {
                val first = trimmed.substring(2)
                var end = i
                var body: String? = null
                if (first.endsWith(close)) body = first.dropLast(2)
                else {
                    val collected = StringBuilder(first)
                    while (++end < lines.size) {
                        val next = lines[end].trim()
                        if (next.endsWith(close)) {
                            body = collected.append('\n').append(next.dropLast(2)).toString()
                            break
                        }
                        collected.append('\n').append(next)
                    }
                }
                if (body != null && body.isNotBlank()) {
                    flush()
                    out.add(Block.Math(MathText.render(body.trim())))
                    i = end + 1
                    continue
                }
            }
            if (trimmed.contains('|') && i + 1 < lines.size && lines[i + 1].contains('|') && TABLE_LINE.matches(lines[i + 1])) {
                flush()
                val header = cells(trimmed)
                val rows = ArrayList<List<List<Span>>>()
                i += 2
                while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
                    val row = cells(lines[i].trim())
                    rows.add(List(header.size) { row.getOrElse(it) { emptyList() } })
                    i++
                }
                out.add(Block.Table(header, rows))
                continue
            }
            val heading = HEADING.find(line)
            val bullet = BULLET.find(line)
            val number = NUMBER.find(line)
            val quoted = QUOTE.find(line)
            when {
                trimmed.isEmpty() -> flush()
                heading != null -> {
                    flush()
                    out.add(Block.Heading(heading.groupValues[1].length, inline(heading.groupValues[2])))
                }
                RULE.matches(line) -> {
                    flush()
                    out.add(Block.Rule)
                }
                bullet != null -> {
                    flush()
                    out.add(Block.Item("•", depth(bullet.groupValues[1]), inline(bullet.groupValues[2])))
                }
                number != null -> {
                    flush()
                    out.add(Block.Item(number.groupValues[2], depth(number.groupValues[1]), inline(number.groupValues[3])))
                }
                quoted != null -> {
                    if (paragraph.isNotEmpty()) flush()
                    quote.add(quoted.groupValues[1])
                }
                else -> {
                    if (quote.isNotEmpty()) flush()
                    paragraph.add(line.trimEnd())
                }
            }
            i++
        }
        flush()
        return out
    }

    private fun depth(indent: String) = (indent.length / 2).coerceAtMost(3)

    private fun cells(line: String): List<List<Span>> =
        line.removePrefix("|").let { if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it }
            .split(Regex("(?<!\\\\)\\|")).map { inline(it.trim()) }

    private val LINK = Regex("^\\[([^\\]\n]+)]\\((https?://[^)\\s]+)\\)")
    private const val ESCAPABLE = "\\`*_~[]()#|$>+-.!"

    fun inline(text: String): List<Span> {
        val out = ArrayList<Span>()
        scan(text, Span(""), out)
        return out
    }

    private fun emit(out: MutableList<Span>, style: Span, text: String) {
        if (text.isEmpty()) return
        val last = out.lastOrNull()
        if (last != null && last.copy(text = "") == style) out[out.lastIndex] = last.copy(text = last.text + text)
        else out.add(style.copy(text = text))
    }

    /** Where a closing [mark] is: after a non-space, and for one-character marks not inside a word. */
    private fun closing(text: String, from: Int, mark: String): Int {
        var at = text.indexOf(mark, from)
        while (at >= 0) {
            val before = text[at - 1]
            val after = text.getOrNull(at + mark.length)
            val doubled = mark.length == 1 && (after == mark[0] || before == mark[0])
            if (!before.isWhitespace() && before != '\\' && !doubled &&
                (mark.length > 1 || after == null || !after.isLetterOrDigit())
            ) return at
            at = text.indexOf(mark, at + 1)
        }
        return -1
    }

    private fun scan(text: String, style: Span, out: MutableList<Span>) {
        val plain = StringBuilder()
        fun flush() {
            emit(out, style, plain.toString())
            plain.setLength(0)
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && text.getOrNull(i + 1) == '(') {
                val end = text.indexOf("\\)", i + 2)
                if (end > 0) {
                    plain.append(MathText.render(text.substring(i + 2, end)))
                    i = end + 2
                    continue
                }
            }
            if (c == '\\' && i + 1 < text.length && text[i + 1] in ESCAPABLE) {
                plain.append(text[i + 1])
                i += 2
                continue
            }
            if (c == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flush()
                    emit(out, style.copy(code = true), text.substring(i + 1, end))
                    i = end + 1
                    continue
                }
            }
            // A dollar sign is money unless what it holds looks like a formula.
            if (c == '$') {
                val end = text.indexOf('$', i + 1)
                if (end > i + 1) {
                    val body = text.substring(i + 1, end)
                    if ('\n' !in body && !body.first().isWhitespace() && !body.last().isWhitespace() &&
                        body.any { it in "\\^_={}" } && text.getOrNull(end + 1)?.isDigit() != true
                    ) {
                        plain.append(MathText.render(body))
                        i = end + 1
                        continue
                    }
                }
            }
            if (c == '[') {
                val link = LINK.find(text.substring(i))
                if (link != null) {
                    flush()
                    scan(link.groupValues[1], style.copy(link = link.groupValues[2]), out)
                    i += link.value.length
                    continue
                }
            }
            val mark = when {
                text.startsWith("**", i) -> "**"
                text.startsWith("__", i) -> "__"
                text.startsWith("~~", i) -> "~~"
                c == '*' || c == '_' -> c.toString()
                else -> null
            }
            if (mark != null) {
                val start = i + mark.length
                val opens = start < text.length && !text[start].isWhitespace() && text[start] != c &&
                    (mark == "**" || mark == "~~" || i == 0 || !text[i - 1].isLetterOrDigit())
                val end = if (opens) closing(text, start + 1, mark) else -1
                if (end > 0) {
                    flush()
                    val inner = when (mark) {
                        "**", "__" -> style.copy(bold = true)
                        "~~" -> style.copy(strike = true)
                        else -> style.copy(italic = true)
                    }
                    scan(text.substring(start, end), inner, out)
                    i = end + mark.length
                    continue
                }
                plain.append(mark)
                i += mark.length
                continue
            }
            plain.append(c)
            i++
        }
        flush()
    }

    private fun List<Span>.words() = joinToString("") { it.text }

    /** The words without the marks, for reading aloud. */
    fun plain(text: String): String = parse(text).joinToString("\n") { block ->
        when (block) {
            is Block.Heading -> block.spans.words()
            is Block.Paragraph -> block.spans.words()
            is Block.Item -> (if (block.marker == "•") "" else block.marker + " ") + block.spans.words()
            is Block.Quote -> block.spans.words()
            Block.Rule -> ""
            is Block.Code -> block.text
            is Block.Table -> (listOf(block.header) + block.rows).joinToString("\n") { row ->
                row.joinToString("، ") { it.words() }
            }
            is Block.Math -> block.text
        }
    }.trim()
}
