package com.personal.assistant.memory

import com.personal.assistant.lang.TextNormalizer

sealed interface MemoryCommand {
    data class Remember(val alias: String, val name: String) : MemoryCommand
    data class Forget(val alias: String) : MemoryCommand
    object ListAll : MemoryCommand
}

/** "تذكر أن أمي هي فاطمة" / "remember that mom is Fatima". Only a complete match counts. */
object MemoryRules {
    private val rememberVerbs = setOf("تذكر", "احفظ", "remember")
    private val forgetVerbs = setOf("انسي", "انس", "forget")
    private val links = setOf("هي", "هو", "اسمها", "اسمه", "is")
    private val listPhrases = setOf("ماذا تتذكر", "ايش تتذكر", "what do you remember")

    fun parse(text: String): MemoryCommand? {
        val raw = text.trim().trimEnd('.', '!', '؟', '?').split(Regex("\\s+")).filter { it.isNotEmpty() }
        val kws = raw.map { TextNormalizer.normalize(it) }
        if (kws.joinToString(" ") in listPhrases) return MemoryCommand.ListAll
        if (kws.size < 2) return null

        if (kws[0] in forgetVerbs) {
            val alias = raw.drop(1)
            return if (alias.size <= 3) MemoryCommand.Forget(alias.joinToString(" ")) else null
        }
        if (kws[0] !in rememberVerbs) return null
        val start = if (kws[1] == "ان" || kws[1] == "that") 2 else 1
        val link = (start + 1 until kws.size - 1).firstOrNull { kws[it] in links } ?: return null
        val alias = raw.subList(start, link)
        val name = raw.subList(link + 1, raw.size)
        if (alias.size > 3 || name.size > 4 || name.any { w -> w.any { it.isDigit() } }) return null
        return MemoryCommand.Remember(alias.joinToString(" "), name.joinToString(" "))
    }
}
