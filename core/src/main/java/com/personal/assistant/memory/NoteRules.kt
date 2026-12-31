package com.personal.assistant.memory

import com.personal.assistant.lang.TextNormalizer

/** General facts ("remember that my plate is 1234"). Contact nicknames stay with [MemoryRules]. */
object NoteRules {
    private val save = Regex(
        "^(?:تذكر|احفظ|remember)\\s+(?:(?:أن|ان|that)\\s+)?(.+?)\\s+(?:هي|هو|is)\\s+(.+)$", RegexOption.IGNORE_CASE
    )
    private val ask = Regex("^(?:ما هي|ما هو|ماهي|ماهو|what is|what's)\\s+(.+)$", RegexOption.IGNORE_CASE)

    private fun clean(text: String) = text.trim().trimEnd('.', '!', '؟', '?').replace(Regex("\\s+"), " ")

    /** Key and value, or null. */
    fun parseSave(text: String): Pair<String, String>? {
        val m = save.matchEntire(clean(text)) ?: return null
        val key = m.groupValues[1]
        val value = m.groupValues[2]
        return if (key.split(' ').size <= 6 && value.length <= 200) key to value else null
    }

    /** The key asked about. The caller answers only when that key was saved. */
    fun parseQuestion(text: String): String? =
        ask.matchEntire(clean(text))?.groupValues?.get(1)?.takeIf { TextNormalizer.normalize(it).isNotEmpty() }
}
