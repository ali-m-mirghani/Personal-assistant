package com.personal.assistant.features

/** Matching for the search box of the settings screen (idea 120). */
object SettingsSearch {
    private val MARKS = Regex("[\u064B-\u065F\u0670\u0640]")
    private val ALEF = Regex("[أإآٱ]")
    private val SPACES = Regex("\\s+")

    /** Ignores letter case, diacritics, hamza forms, taa marbuta and alef maqsura. */
    fun fold(text: String): String = text.lowercase()
        .replace(MARKS, "")
        .replace(ALEF, "ا")
        .replace('ؤ', 'و').replace('ئ', 'ي').replace("ء", "")
        .replace('ة', 'ه').replace('ى', 'ي')

    /** True when one of the [titles] holds every word of [query]; a leading "ال" may be missing in the title. */
    fun matches(query: String, titles: List<String>): Boolean {
        val words = fold(query).split(SPACES).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        return titles.any { title ->
            val folded = fold(title)
            words.all { folded.contains(it) || (it.length > 3 && it.startsWith("ال") && folded.contains(it.drop(2))) }
        }
    }
}
