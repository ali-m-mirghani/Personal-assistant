package com.personal.assistant.features

/**
 * «لسان أنفو»: a playful written language. Each Arabic or Latin letter becomes one syllable, everything else
 * stays. It hides nothing from anyone who has the table, so it is for fun and never for secrets.
 */
object AnvoTongue {
    private fun table(letters: String, consonants: String) =
        letters.mapIndexed { i, c -> c to "${consonants[i / 5]}${"aeiou"[i % 5]}" }

    private val toTongue: Map<Char, String> =
        (table("ءآأؤإئابةتثجحخدذرزسشصضطظعغفقكلمنهوىي", "ktnmrslvdz") +
            table("abcdefghijklmnopqrstuvwxyz", "bgfhpj")).toMap()
    private val fromTongue = toTongue.entries.associate { it.value to it.key }

    fun encode(text: String): String = text.lowercase().map { toTongue[it] ?: it.toString() }.joinToString("")

    fun decode(text: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val letter = if (i + 2 <= text.length) fromTongue[text.substring(i, i + 2).lowercase()] else null
            out.append(letter ?: text[i])
            i += if (letter != null) 2 else 1
        }
        return out.toString()
    }

    private fun rx(p: String) = Regex(p, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val write = rx("^(?:(?:شف[ّ]?ر|اكتب)\\s+(?:بلسان|بلغة)\\s+[أا]نفو|write in anvo)\\s*[:：]\\s*(.+)$")
    private val read = rx("^(?:(?:فك|ترجم من)\\s+(?:لسان|لغة)\\s+[أا]نفو|read anvo)\\s*[:：]\\s*(.+)$")
    private val manual = rx("^(?:دليل\\s+(?:لسان|لغة)\\s+[أا]نفو|anvo manual)$")

    fun reply(text: String): String? {
        val t = text.trim()
        if (t.length > 2000) return null
        if (listOf(write, read, manual).none { it.matches(t) }) return null
        if (!Extras.on(Extra.TONGUE)) return Extras.locked(t.any { it in '\u0600'..'\u06FF' })
        write.matchEntire(t)?.let { return encode(it.groupValues[1]) }
        read.matchEntire(t)?.let { return decode(it.groupValues[1]) }
        if (!manual.matches(t)) return null
        return "لسان أنفو: كل حرف مقطع من حرفين، وما سوى الحروف يبقى كما هو.\n" +
            "للكتابة: «شفر بلسان أنفو: نص». للقراءة: «فك لسان أنفو: نص».\n" +
            "وهو للمتعة، ولا يحمي الأسرار.\n\n" +
            toTongue.entries.joinToString("   ") { "${it.key} = ${it.value}" }
    }
}
