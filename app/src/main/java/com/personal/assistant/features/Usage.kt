package com.personal.assistant.features

import com.personal.assistant.lang.TextNormalizer
import java.io.File

/** The commands used most, for the start buttons (idea 5). Only short commands that carry no written content. */
class Usage(directory: File) {
    private val file = Lines(File(directory, "usage.txt"), max = 60)

    private fun rows(): List<Pair<Int, String>> = file.all().mapNotNull { line ->
        val p = line.split('\t')
        p.getOrNull(0)?.toIntOrNull()?.let { n -> p.getOrNull(1)?.let { n to it } }
    }

    fun record(text: String) {
        val t = text.trim()
        if (!eligible(t)) return
        val rows = rows()
        val old = rows.firstOrNull { it.second == t }
        val rest = rows.filterNot { it.second == t }.sortedByDescending { it.first }.take(49)
        file.save((rest + ((old?.first ?: 0) + 1 to t)).map { "${it.first}\t${it.second}" })
    }

    /** Commands used at least twice, the most used first. */
    fun top(n: Int = 3): List<String> = rows().filter { it.first >= 2 }.sortedByDescending { it.first }.take(n).map { it.second }

    private val months = Lines(File(directory, "usage_month.txt"), max = 40)

    /** How many messages of [kind] this month (idea 74). No text is kept. */
    fun count(kind: String, date: java.time.LocalDate) {
        val month = java.time.YearMonth.from(date).toString()
        val rows = months.all()
        val old = rows.firstOrNull { it.startsWith("$month\t$kind\t") }
        val n = (old?.substringAfterLast('\t')?.toIntOrNull() ?: 0) + 1
        months.save((rows.filterNot { it == old } + "$month\t$kind\t$n").takeLast(24))
    }

    fun counts(month: java.time.YearMonth): Map<String, Int> = months.all().mapNotNull { line ->
        val p = line.split('\t')
        if (p.size == 3 && p[0] == month.toString()) p[1] to (p[2].toIntOrNull() ?: 0) else null
    }.toMap()

    fun clear() {
        file.save(emptyList())
    }

    companion object {
        /** First words of commands that write, delete or send something of the user's own. */
        private val skip = listOf(
            "remember", "forget", "send", "text", "message", "whatsapp", "reply", "delete", "clear", "remove", "add",
            "create", "note", "take", "i", "spent", "cancel", "my city", "remind", "ask", "watch",
            "تذكر", "احفظ", "انس", "انسي", "أرسل", "ابعت", "ابعث", "راسل", "رد", "احذف", "امسح", "شيل", "الغ",
            "دون", "دوّن", "جدول", "موعد", "دواء", "رسالة", "schedule", "medicine", "ملاحظة", "صرفت", "دفعت", "سلفت", "استلفت", "سددت", "ميزانيتي", "مدينتي", "أضف", "ضيف", "انشئ", "ذكرني", "اسأل", "راقب", "استورد", "import", "قصدت", "لما", "عندما", "when", "عدل", "edit"
        ).map { TextNormalizer.normalize(it) }

        fun eligible(text: String): Boolean {
            if (text.isEmpty() || text.length > 40) return false
            if (text.any { it == ':' || it == '\n' || it == '\t' }) return false
            val key = TextNormalizer.normalize(text) + " "
            return skip.none { key.startsWith("$it ") }
        }
    }
}
