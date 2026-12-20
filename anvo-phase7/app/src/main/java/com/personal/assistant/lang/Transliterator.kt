package com.personal.assistant.lang

/**
 * Approximate Arabic <-> Latin matching for names ("أحمد" vs "Ahmed").
 * Both sides are reduced to a consonant skeleton, so the match is deliberately loose:
 * a match found only through [skeleton] must always go to a choice card, never be auto-selected.
 */
object Transliterator {

    private val arabicToLatin = mapOf(
        'ا' to "a", 'ب' to "b", 'ت' to "t", 'ث' to "th", 'ج' to "j", 'ح' to "h", 'خ' to "kh",
        'د' to "d", 'ذ' to "dh", 'ر' to "r", 'ز' to "z", 'س' to "s", 'ش' to "sh", 'ص' to "s",
        'ض' to "d", 'ط' to "t", 'ظ' to "z", 'ع' to "a", 'غ' to "gh", 'ف' to "f", 'ق' to "k",
        'ك' to "k", 'ل' to "l", 'م' to "m", 'ن' to "n", 'ه' to "h", 'و' to "w", 'ي' to "y",
        'ء' to "", 'پ' to "b", 'چ' to "sh", 'ڤ' to "f", 'گ' to "j"
    )

    /** Rough Latin spelling of an Arabic name (for matching only, not for display). */
    fun toLatin(arabic: String): String {
        val n = TextNormalizer.normalizeArabic(arabic)
        val sb = StringBuilder()
        for (c in n) sb.append(arabicToLatin[c] ?: c.toString())
        return sb.toString()
    }

    /** Consonant skeleton of one normalized token (Arabic or Latin). Empty if nothing remains. */
    fun skeletonToken(token: String): String {
        var latin = if (token.any { TextNormalizer.isArabicLetter(it) }) toLatin(token) else token
        latin = latin.lowercase()
            .replace("sh", "S").replace("ch", "S").replace("kh", "K").replace("th", "T")
            .replace("dh", "D").replace("gh", "G").replace("ph", "f").replace("ck", "k")
            .replace('q', 'k').replace('g', 'j').replace('x', 'k').replace('v', 'f')
            .replace('p', 'b').replace('c', 'k')
        // Doubled letters written next to each other ("ss", "ll") are one sound; letters separated
        // by a vowel ("Layla") stay two, so "Layla" and "Ali" do not collide.
        val doubled = StringBuilder()
        for (c in latin) if (doubled.isEmpty() || doubled.last() != c) doubled.append(c)
        val noVowels = doubled.toString().filter { it !in "aeiouyw" && it.isLetterOrDigit() }
        return if (noVowels.length > 1 && noVowels.endsWith("h")) noVowels.dropLast(1) else noVowels
    }
    /** Skeleton of every token of a name; blank tokens are dropped. */
    fun skeleton(name: String): List<String> =
        TextNormalizer.tokens(name).map { skeletonToken(it) }.filter { it.isNotEmpty() }
}
