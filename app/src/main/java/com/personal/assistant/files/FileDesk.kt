package com.personal.assistant.files

import com.personal.assistant.lang.Marks
import com.personal.assistant.features.Extra
import com.personal.assistant.features.Extras
import com.personal.assistant.lang.TextNormalizer
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * The fixed phrases about the attached file. Everything is answered on the phone except the two that name the
 * cloud. Called only while a file is attached, so these words mean nothing else then.
 */
object FileDesk {
    sealed interface Reply {
        data class Say(val text: String) : Reply
        /** Leaves the phone, through the privacy filter; [question] is null for a summary. */
        data class Cloud(val excerpt: String, val question: String?, val cut: Boolean) : Reply
        data class Remove(val text: String) : Reply
    }

    const val CLOUD_CHARS = 5000
    private const val SHOWN_LINES = 30
    private const val SHOWN_ROWS = 15
    private const val LINE_CHARS = 200

    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private fun phrases(vararg p: String) = p.map { TextNormalizer.normalize(it) }.toSet()

    private val overview = phrases("ملخص الملف", "عن الملف", "file overview", "about the file")
    private val show = phrases("اعرض الملف", "show file", "show the file")
    private val remove = phrases("أزل الملف", "احذف الملف", "remove file", "remove the file")
    private val columns = phrases("أعمدة الملف", "الأعمدة", "file columns", "columns")
    private val rowCount = phrases("عدد الصفوف", "كم صف", "row count", "how many rows")
    private val cloudSummary = phrases("لخص الملف بالسحابة", "summarize the file with the cloud")
    private val cloudAsk = rx("^(?:اسأل السحابة عن الملف|ask the cloud about the file)\\s*:\\s*(.+)$")
    /** Study mode: what to ask the cloud model, keyed by the phrase. Group 2, when there, narrows it to a topic. */
    private val study = listOf(
        rx("^(?:[اإ]ختبرني\\s+(?:من|في)\\s+الملف|(quiz) me on the file)(?:\\s+(?:عن|about)\\s+(.+))?$") to
            "Write 5 multiple-choice study questions, then an answer key with a one-line reason for each.",
        rx("^(?:بطاقات\\s+(?:من\\s+)?الملف|(flashcards) from the file)(?:\\s+(?:عن|about)\\s+(.+))?$") to
            "Write up to 10 flashcards, each as a question line followed by its answer line.",
        rx("^(?:[أا]سئلة\\s+المناقشة\\s+من\\s+الملف|(defense) questions from the file)(?:\\s+(?:عن|about)\\s+(.+))?$") to
            "Act as a graduation project examiner: write 8 likely defense questions, each with a short model answer.",
        rx("^(?:ذاكر\\s+لي\\s+الملف|(help) me study the file)(?:\\s+(?:عن|about)\\s+(.+))?$") to
            "Explain the material simply for a student, list the key points, then ask 3 questions to check understanding."
    )
    private val ask = rx("^(?:اسأل الملف|ask the file)\\s*:\\s*(.+)$")
    private val search = rx("^(?:ابحث في الملف عن|search the file for|search file for)\\s+(.+)$")
    private val sum = rx("^(?:مجموع عمود|مجموع العمود|sum of column|sum column)\\s+(.+)$")
    private val average = rx("^(?:متوسط عمود|متوسط العمود|average of column|average column)\\s+(.+)$")
    private val largest = rx("^(?:أكبر قيمة في عمود|اكبر قيمة في عمود|max of column)\\s+(.+)$")
    private val smallest = rx("^(?:أصغر قيمة في عمود|اصغر قيمة في عمود|min of column)\\s+(.+)$")
    private val sort = rx("^(?:رتب الملف حسب|sort the file by|sort file by)\\s+(.+?)(\\s+تنازلي(?:ا|اً)?|\\s+descending)?$")
    private val filter = rx("^(?:صفوف|rows where)\\s+(.+?)\\s*=\\s*(.+)$")

    private val lockShape = Regex("^(?:(شف[ّ]?ر|lock)|(فك|unlock))\\s+(?:بهذا الملف|with this file)\\s*[:：]\\s*(.+)$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /** Read from the text as typed, so line breaks survive the lock. */
    private fun keyLock(document: Document, text: String): Reply? {
        val m = lockShape.matchEntire(text.trim()) ?: return null
        val ar = text.any { it in '\u0600'..'\u06FF' }
        fun say(a: String, e: String) = Reply.Say(if (ar) a else e)
        if (!Extras.on(Extra.KEYLOCK)) return Reply.Say(Extras.locked(ar))
        val key = document.lines.joinToString("\n")
        if (key.length < KeyLock.MIN_KEY_CHARS) {
            return say("ملف المفتاح قصير. اختر ملفاً نصه 64 حرفاً على الأقل.", "The key file needs at least 64 characters of text.")
        }
        val body = m.groupValues[3]
        if (m.groupValues[1].isNotEmpty()) return Reply.Say(KeyLock.lock(key, body))
        return KeyLock.open(key, body)?.let { Reply.Say(it) }
            ?: say("لم ينفتح: الملف ليس المفتاح أو النص تالف.", "Could not open: wrong key file or damaged text.")
    }

    /** Null when [text] is not about the file. */
    fun plan(document: Document, text: String): Reply? {
        keyLock(document, text)?.let { return it }
        val t = text.trim().trimEnd('.', '!', '؟', '?').replace(Regex("\\s+"), " ")
        if (t.isEmpty() || t.length > 500) return null
        val key = TextNormalizer.normalize(t)
        val ar = t.any { it in '\u0600'..'\u06FF' }
        fun say(a: String, e: String) = Reply.Say(if (ar) a else e)
        fun excerpt(question: String?): Reply.Cloud {
            val whole = document.lines.joinToString("\n")
            val part = if (whole.length <= CLOUD_CHARS) whole
            else if (question == null) whole.take(CLOUD_CHARS)
            else passages(document, question, CLOUD_CHARS).ifEmpty { whole.take(CLOUD_CHARS) }
            return Reply.Cloud(part, question, part.length < whole.length)
        }

        if (key in remove) return Reply.Remove(if (ar) "أزلت الملف «${document.name}»." else "Removed “${document.name}”.")
        if (key in overview) return Reply.Say(describe(document, ar))
        if (key in show) return Reply.Say(head(document, ar))
        if (key in cloudSummary) return excerpt(null)
        for ((shape, task) in study) {
            val m = shape.matchEntire(t) ?: continue
            if (!Extras.on(Extra.STUDY)) return Reply.Say(Extras.locked(ar))
            val topic = m.groupValues[2].ifEmpty { null }
            return excerpt(topic).copy(question = task + if (topic == null) "" else " Topic: $topic")
        }
        cloudAsk.matchEntire(t)?.let { return excerpt(it.groupValues[1]) }
        search.matchEntire(t)?.let { return Reply.Say(found(document, it.groupValues[1], ar)) }
        ask.matchEntire(t)?.let {
            val part = passages(document, it.groupValues[1], 1200)
            return if (part.isEmpty()) say(
                "لم أجد كلمات السؤال في الملف. جرّب «اسأل السحابة عن الملف: …».",
                "The words of the question are not in the file. Try “ask the cloud about the file: …”."
            ) else say("أقرب المقاطع (من الملف كما هي):\n$part", "Closest passages (as written in the file):\n$part")
        }

        val table = document.table
        val tableAsk = key in columns || key in rowCount ||
            listOf(sum, average, largest, smallest, sort, filter).any { it.matches(t) }
        if (!tableAsk) return null
        if (table == null) return say("هذا الأمر للجداول (CSV وXLSX).", "That works on tables (CSV and XLSX).")
        val names = table.header.joinToString("، ")
        if (key in columns) return say("الأعمدة: $names", "Columns: $names")
        if (key in rowCount) return say("عدد الصفوف: ${table.rows.size}", "Rows: ${table.rows.size}")

        fun unknown(name: String) = say("لا أعرف العمود «$name». الأعمدة: $names", "No column “$name”. Columns: $names")
        sort.matchEntire(t)?.let { m ->
            val c = table.column(m.groupValues[1]) ?: return unknown(m.groupValues[1])
            return Reply.Say(rows(table, table.sorted(c, m.groupValues[2].isNotEmpty()), ar))
        }
        filter.matchEntire(t)?.let { m ->
            val c = table.column(m.groupValues[1]) ?: return unknown(m.groupValues[1])
            return Reply.Say(rows(table, table.where(c, m.groupValues[2]), ar))
        }
        val (match, op) = listOf(sum to 0, average to 1, largest to 2, smallest to 3)
            .firstNotNullOf { (r, op) -> r.matchEntire(t)?.let { it to op } }
        val name = match.groupValues[1]
        val c = table.column(name) ?: return unknown(name)
        val figures = table.figures(c)
        if (figures.values.isEmpty()) return say("لا أرقام في العمود «${table.header[c]}».", "No numbers in column “${table.header[c]}”.")
        val value = when (op) {
            0 -> figures.sum
            1 -> figures.average!!
            2 -> figures.values.maxOf { it }
            else -> figures.values.minOf { it }
        }
        val label = if (ar) listOf("المجموع", "المتوسط", "الأكبر", "الأصغر")[op] else listOf("Sum", "Average", "Largest", "Smallest")[op]
        val skipped = if (figures.skipped == 0) "" else
            if (ar) "\nتنبيه: تُركت ${figures.skipped} خلية ليست أرقاماً." else "\nWarning: left out ${figures.skipped} cells that are not numbers."
        val count = if (ar) "من ${figures.values.size} قيمة" else "of ${figures.values.size} values"
        return Reply.Say("$label «${table.header[c]}»: ${plain(value)} ($count)$skipped")
    }

    private val asked = listOf(
        phrases("مجموع", "اجمالي", "المجموع", "الاجمالي", "sum", "total"),
        phrases("متوسط", "المتوسط", "معدل", "average", "mean"),
        phrases("أكبر", "أعلى", "الأكبر", "الأعلى", "max", "maximum", "largest", "highest"),
        phrases("أصغر", "أقل", "الأصغر", "الأقل", "min", "minimum", "smallest", "lowest"),
    )
    /** Words that change nothing about which cells are counted. */
    private val filler = phrases(
        "ما", "ماهو", "كم", "هو", "هي", "في", "من", "الملف", "الملفات", "الملفين", "عمود", "العمود", "قيمة", "احسب",
        "what", "is", "the", "of", "in", "file", "files", "column", "value", "calculate",
    )

    /**
     * A question in ordinary words for a total, average, largest or smallest of one whole column. Null when
     * any other word is left, since it could narrow the rows.
     */
    fun compute(documents: List<Document>, question: String): String? {
        val words = TextNormalizer.tokens(question).filter { it !in filler }
        val op = asked.indices.singleOrNull { i -> words.any { it in asked[i] } } ?: return null
        val name = words.filter { it !in asked[op] }.joinToString(" ")
        if (name.isEmpty()) return null
        fun key(text: String) = TextNormalizer.tokens(text).joinToString(" ") { it.removePrefix("ال") }
        val ar = question.any { it in '\u0600'..'\u06FF' }
        val found = documents.mapNotNull { d ->
            val table = d.table ?: return@mapNotNull null
            val c = table.header.indices.singleOrNull { key(table.header[it]) == key(name) } ?: return@mapNotNull null
            val figures = table.figures(c)
            if (figures.values.isEmpty()) return@mapNotNull null
            val value = when (op) {
                0 -> figures.sum
                1 -> figures.average!!
                2 -> figures.values.maxOf { it }
                else -> figures.values.minOf { it }
            }
            val label = if (ar) listOf("المجموع", "المتوسط", "الأكبر", "الأصغر")[op] else listOf("Sum", "Average", "Largest", "Smallest")[op]
            val count = if (ar) "من ${figures.values.size} قيمة" else "of ${figures.values.size} values"
            val skipped = if (figures.skipped == 0) "" else
                if (ar) " تنبيه: تُركت ${figures.skipped} خلية ليست أرقاماً." else " Warning: left out ${figures.skipped} cells that are not numbers."
            "${d.name} — $label «${table.header[c]}»: ${plain(value)} ($count)$skipped"
        }
        return found.ifEmpty { null }?.joinToString("\n")
    }

    private fun plain(v: BigDecimal) = v.setScale(minOf(maxOf(v.scale(), 0), 4), RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private fun cell(line: String) = if (line.length > LINE_CHARS) line.take(LINE_CHARS) + "…" else line

    fun describe(document: Document, ar: Boolean): String {
        val out = ArrayList<String>()
        out.add("${document.name} — ${document.kind.name}")
        val table = document.table
        if (table != null) {
            out.add(if (ar) "الصفوف: ${table.rows.size}، الأعمدة: ${table.header.joinToString("، ")}" else "Rows: ${table.rows.size}, columns: ${table.header.joinToString(", ")}")
        } else {
            out.add(if (ar) "الأسطر: ${document.lines.size}" else "Lines: ${document.lines.size}")
        }
        document.warnings.forEach { w ->
            out.add(Marks.warning + " " + when (w) {
                Document.Warning.NOT_VALID_JSON -> if (ar) "بنية JSON غير سليمة، فقرأته نصاً." else "Not valid JSON, so it is read as text."
                Document.Warning.UNEVEN_ROWS -> if (ar) "بعض الصفوف لا تطابق عدد الأعمدة." else "Some rows do not match the number of columns."
                Document.Warning.TOO_MANY_LINES -> if (ar) "قرأت أول ${Document.MAX_LINES} سطر فقط." else "Only the first ${Document.MAX_LINES} lines were read."
                Document.Warning.TABLE_FIRST_SHEET -> if (ar) "أوامر الأعمدة والحساب على الورقة الأولى. البقية تُقرأ وتُبحث." else "Column and total commands use the first sheet. The others are read and searched."
                Document.Warning.FIRST_PAGES_ONLY -> if (ar) "قرأت الصفحات الأولى فقط." else "Only the first pages were read."
                Document.Warning.FROM_OCR -> if (ar) "قرأت المكتوب في الصورة فقط (لا أفهم ما تصوره)، فقد يحوي أخطاء. راجع الأرقام بنفسك." else "Only the words in the picture were read (not what it shows), so there may be mistakes. Check the numbers yourself."
                Document.Warning.GUESSED_ENCODING -> if (ar) "خمّنت ترميز الملف (Windows-1256)." else "The encoding was guessed (Windows-1256)."
            })
        }
        return out.joinToString("\n")
    }

    private fun head(document: Document, ar: Boolean): String {
        val part = document.lines.take(SHOWN_LINES).joinToString("\n", transform = ::cell)
        val rest = document.lines.size - SHOWN_LINES
        return if (rest <= 0) part else part + if (ar) "\n… وبقي $rest سطر لم أعرضه." else "\n… $rest more lines not shown."
    }

    private fun words(query: String) = TextNormalizer.tokens(query).filter { it.length > 2 }.map { it.removePrefix("ال") }.toSet()

    /** The lines sharing most words with [query], in their order, numbered, within [max] characters. */
    private fun passages(document: Document, query: String, max: Int): String {
        val wanted = words(query)
        if (wanted.isEmpty()) return ""
        var used = 0
        return document.lines.indices
            .map { i -> val line = TextNormalizer.normalize(document.lines[i]); i to wanted.count { line.contains(it) } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
            .takeWhile { used += cell(document.lines[it]).length + 8; used <= max }
            .sorted()
            .joinToString("\n") { "${it + 1}: ${cell(document.lines[it])}" }
    }

    private fun found(document: Document, query: String, ar: Boolean): String {
        val wanted = TextNormalizer.normalize(query)
        val hits = document.lines.indices.filter { wanted.isNotEmpty() && TextNormalizer.normalize(document.lines[it]).contains(wanted) }
        if (hits.isEmpty()) return if (ar) "لا نتيجة لـ«$query» في الملف." else "Nothing for “$query” in the file."
        val head = if (ar) "وجدت ${hits.size} سطراً:" else "${hits.size} matching lines:"
        val body = hits.take(SHOWN_ROWS).joinToString("\n") { "${it + 1}: ${cell(document.lines[it])}" }
        val more = if (hits.size > SHOWN_ROWS) if (ar) "\n… وأعرض أول $SHOWN_ROWS فقط." else "\n… only the first $SHOWN_ROWS are shown." else ""
        return "$head\n$body$more"
    }

    private fun rows(table: Table, rows: List<List<String>>, ar: Boolean): String {
        if (rows.isEmpty()) return if (ar) "لا صفوف مطابقة." else "No matching rows."
        val body = rows.take(SHOWN_ROWS).joinToString("\n") { cell(it.joinToString(" | ")) }
        val more = if (rows.size > SHOWN_ROWS) if (ar) "\n… ${rows.size} صفاً، وأعرض أول $SHOWN_ROWS." else "\n… ${rows.size} rows, first $SHOWN_ROWS shown." else ""
        return table.header.joinToString(" | ") + "\n" + body + more
    }
}
