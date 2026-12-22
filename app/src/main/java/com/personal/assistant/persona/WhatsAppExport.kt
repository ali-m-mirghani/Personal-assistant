package com.personal.assistant.persona

import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneOffset

/** One line of a chat. [at] is the wall-clock time of the export in minutes, read as if it were UTC. */
data class ExportLine(val at: Long, val sender: String, val text: String)

class ParsedChat(val lines: List<ExportLine>) {
    /** Sender names with their message counts, busiest first. */
    val senders: List<Pair<String, Int>> =
        lines.groupingBy { it.sender }.eachCount().toList().sortedByDescending { it.second }

    fun messages(me: String): List<Msg> = lines.map { Msg(it.at, it.sender == me, it.text) }
}

/**
 * Reads the text file of WhatsApp's "export chat", Android and iOS layouts, Arabic or English. System notices
 * and media placeholders are dropped. The file is data only: nothing in it is ever interpreted.
 */
object WhatsAppExport {
    private val BIDI = Regex("[\\u200E\\u200F\\u061C\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]")
    private const val MARK = "([APap]\\.?\\s?[Mm]\\.?|صباحا[ً]?|مساء[ً]?|[صم])"
    private val HEADER = Regex(
        "^\\[?(\\d{1,4})[/.\\-](\\d{1,2})[/.\\-](\\d{1,4})\\s*[,،]?\\s+(?:at\\s+|في\\s+)?(?:$MARK\\s*)?" +
            "(\\d{1,2})[:.](\\d{2})(?:[:.]\\d{2})?\\s*$MARK?(?:\\]\\s*|\\s+[-–—]\\s+)(.*)$"
    )
    private const val MAX_NAME = 80

    private val EDITED = Regex("\\s*<(This message was edited|تم تعديل هذه الرسالة)>$", RegexOption.IGNORE_CASE)
    private val PLACEHOLDER = listOf(
        "<[^>]*(omitted|attached|استبعاد|محذوف|مرفق)[^>]*>",
        "(image|video|audio|sticker|gif|document|contact card) omitted",
        ".*\\((file attached|الملف مرفق)\\)",
        "(this message was deleted|you deleted this message)\\.?",
        "(تم حذف هذه الرسالة|لقد حذفت هذه الرسالة)\\.?",
        "(missed (voice|video) call|مكالمة (صوتية|فيديو) فائتة).*",
        "(location|الموقع): https://\\S+",
        "waiting for this message.*",
        ".*(end-to-end encrypted|مشفرة تمام|مشفّرة تمام).*",
        "null",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    private class Raw(
        val a: String, val b: String, val c: String, val hour: Int, val minute: Int, val mark: String,
        val sender: String?, val text: MutableList<String>,
    )

    private enum class Order { DMY, MDY, YMD }

    private fun westernDigits(s: String) = buildString(s.length) {
        for (ch in s) append(
            when (ch) {
                in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                else -> ch
            }
        )
    }

    /** Returns null when no line looks like a WhatsApp message header. */
    fun parse(content: String): ParsedChat? {
        val raws = ArrayList<Raw>()
        var current: Raw? = null
        for (source in content.lineSequence()) {
            val line = source.replace(BIDI, "").replace('\u202F', ' ').replace('\u00A0', ' ')
            val match = HEADER.find(westernDigits(line))
            if (match == null) {
                current?.text?.add(line)
                continue
            }
            val g = match.groupValues
            // Digits were only mapped one to one, so the body sits at the same place in the original line.
            val body = line.substring(match.groups[8]!!.range.first)
            val colon = body.indexOf(": ")
            val name = if (colon > 0) body.substring(0, colon).trim() else ""
            // Notices have no sender; a quote before the colon is a renamed group, not a person.
            val sender = name.takeIf { it.isNotEmpty() && it.length <= MAX_NAME && it.none { c -> c in "\"“”«»" } }
            val raw = Raw(
                g[1], g[2], g[3], g[5].toInt(), g[6].toInt(), g[4].ifEmpty { g[7] }, sender,
                if (sender == null) mutableListOf() else mutableListOf(body.substring(colon + 2)),
            )
            raws.add(raw)
            current = if (sender == null) null else raw
        }
        if (raws.isEmpty()) return null

        val order = order(raws)
        val lines = raws.mapNotNull { r ->
            val sender = r.sender ?: return@mapNotNull null
            val at = minutes(r, order) ?: return@mapNotNull null
            val text = clean(r.text)
            if (text.isEmpty()) null else ExportLine(at, sender, text)
        }
        return ParsedChat(lines)
    }

    private fun clean(parts: List<String>): String = parts
        .map { it.trim().replace(EDITED, "") }
        .filterNot { part -> PLACEHOLDER.any { it.matches(part) } }
        .joinToString("\n")
        .trim()

    /** Day or month first is not written in the file: a number above 12 settles it, else the order in time. */
    private fun order(raws: List<Raw>): Order {
        if (raws.count { it.a.length == 4 } > raws.size / 2) return Order.YMD
        val first = raws.count { (it.a.toIntOrNull() ?: 0) > 12 && it.a.length <= 2 }
        val second = raws.count { (it.b.toIntOrNull() ?: 0) > 12 }
        if (first != second) return if (first > second) Order.DMY else Order.MDY
        fun backwards(order: Order): Int {
            val times = raws.mapNotNull { minutes(it, order) }
            return (1 until times.size).count { times[it] < times[it - 1] } + (raws.size - times.size)
        }
        return if (backwards(Order.MDY) < backwards(Order.DMY)) Order.MDY else Order.DMY
    }

    private fun minutes(r: Raw, order: Order): Long? {
        val a = r.a.toInt()
        val b = r.b.toInt()
        val c = r.c.toInt()
        var (year, month, day) = when (order) {
            Order.YMD -> Triple(a, b, c)
            Order.DMY -> Triple(c, b, a)
            Order.MDY -> Triple(c, a, b)
        }
        if (year < 100) year += 2000
        var hour = r.hour
        val mark = r.mark.lowercase()
        if (mark.isNotEmpty()) {
            val pm = mark.startsWith("p") || mark.startsWith("م")
            hour = hour % 12 + if (pm) 12 else 0
        }
        return try {
            LocalDateTime.of(year, month, day, hour, r.minute).toEpochSecond(ZoneOffset.UTC) / 60
        } catch (e: DateTimeException) {
            null
        }
    }
}
