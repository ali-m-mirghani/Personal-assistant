package com.personal.assistant.files

import com.personal.assistant.lang.TextNormalizer
import java.math.BigDecimal
import java.math.RoundingMode

/** Idea 16: figures of a CSV file are computed here, never guessed by a model. */
class Table(val header: List<String>, val rows: List<List<String>>, val uneven: Boolean) {

    /** [skipped]: cells that hold something other than a number, so the user knows what was left out. */
    class Figures(val values: List<BigDecimal>, val skipped: Int) {
        val sum: BigDecimal get() = values.fold(BigDecimal.ZERO, BigDecimal::add)
        val average: BigDecimal? get() = if (values.isEmpty()) null else sum.divide(values.size.toBigDecimal(), 4, RoundingMode.HALF_UP)
    }

    private fun key(text: String) = TextNormalizer.normalize(text.trim()).removePrefix("ال")

    /** By name (spelling variants ignored) or by number starting at 1; null when unknown or ambiguous. */
    fun column(name: String): Int? {
        val wanted = key(name)
        val exact = header.indices.filter { key(header[it]) == wanted }
        if (exact.isNotEmpty()) return exact.singleOrNull()
        number(name)?.toInt()?.let { return (it - 1).takeIf { i -> i in header.indices } }
        return header.indices.filter { wanted.isNotEmpty() && key(header[it]).contains(wanted) }.singleOrNull()
    }

    fun figures(column: Int): Figures {
        val cells = rows.map { it.getOrElse(column) { "" }.trim() }.filter { it.isNotEmpty() }
        val values = cells.mapNotNull(::number)
        return Figures(values, cells.size - values.size)
    }

    fun where(column: Int, value: String): List<List<String>> = rows.filter { key(it.getOrElse(column) { "" }) == key(value) }

    /** Numbers by size, then the rest by letters; empty cells last in both directions. */
    fun sorted(column: Int, descending: Boolean): List<List<String>> {
        val (empty, full) = rows.partition { it.getOrElse(column) { "" }.isBlank() }
        val (numbers, words) = full.partition { number(it[column]) != null }
        val a = numbers.sortedBy { number(it[column]) }
        val b = words.sortedBy { key(it[column]) }
        return (if (descending) a.asReversed() + b.asReversed() else a + b) + empty
    }

    companion object {
        private val plain = Regex("-?(\\d+|\\d{1,3}(,\\d{3})+)(\\.\\d+)?")

        /** "1,234.50", Arabic digits and separators; "1,5" is not taken for a number. */
        fun number(text: String): BigDecimal? {
            val western = text.trim().map {
                when (it) {
                    in '\u0660'..'\u0669' -> '0' + (it - '\u0660')
                    in '\u06F0'..'\u06F9' -> '0' + (it - '\u06F0')
                    '\u066B' -> '.'
                    '\u066C' -> ','
                    else -> it
                }
            }.joinToString("")
            if (western.length > 30 || !plain.matches(western)) return null
            return BigDecimal(western.replace(",", ""))
        }

        /** Quoted cells may hold the separator, quotes and line breaks. */
        fun parse(text: String, separator: Char? = null): Table? {
            val first = text.substringBefore('\n')
            val sep = separator ?: listOf(',', ';', '\t', '|').maxByOrNull { c ->
                var quoted = false
                first.count { if (it == '"') quoted = !quoted; !quoted && it == c }
            }!!
            val records = ArrayList<List<String>>()
            var record = ArrayList<String>()
            val cell = StringBuilder()
            var quoted = false
            var i = 0
            fun endRecord() {
                record.add(cell.toString())
                cell.clear()
                if (record.any { it.isNotBlank() }) records.add(record)
                record = ArrayList()
            }
            while (i < text.length) {
                val c = text[i]
                when {
                    quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                    quoted && c == '"' -> quoted = false
                    quoted -> cell.append(c)
                    c == '"' && cell.isEmpty() -> quoted = true
                    c == sep -> { record.add(cell.toString()); cell.clear() }
                    c == '\n' -> endRecord()
                    else -> cell.append(c)
                }
                i++
            }
            endRecord()
            val header = records.firstOrNull()?.map { it.trim() } ?: return null
            val rows = records.drop(1)
            return Table(header, rows, rows.any { it.size != header.size })
        }
    }
}
