package com.personal.assistant.lang

import java.text.Normalizer

/** Name and text normalization for Arabic and English (section 14.5 of SPEC.md). Pure Kotlin. */
object TextNormalizer {

    /** Converts Eastern Arabic (U+0660..U+0669) and Persian (U+06F0..U+06F9) digits to 0-9. */
    fun toWesternDigits(s: String): String {
        if (s.none { it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' }) return s
        val sb = StringBuilder(s.length)
        for (c in s) {
            sb.append(
                when (c) {
                    in '\u0660'..'\u0669' -> '0' + (c - '\u0660')
                    in '\u06F0'..'\u06F9' -> '0' + (c - '\u06F0')
                    else -> c
                }
            )
        }
        return sb.toString()
    }

    /**
     * Arabic: removes diacritics and tatweel, unifies hamza forms, teh marbuta, alef maksura
     * and hamza-on-carrier letters. Other characters are untouched.
     */
    fun normalizeArabic(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            when (c) {
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit
                '\u0623', '\u0625', '\u0622', '\u0671' -> sb.append('\u0627') // أ إ آ ٱ -> ا
                '\u0629' -> sb.append('\u0647')                               // ة -> ه
                '\u0649' -> sb.append('\u064A')                               // ى -> ي
                '\u0624' -> sb.append('\u0648')                               // ؤ -> و
                '\u0626' -> sb.append('\u064A')                               // ئ -> ي
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /**
     * Full normalization used before any comparison: western digits, Arabic rules, lower case,
     * Latin accents removed, punctuation dropped, whitespace collapsed.
     */
    fun normalize(s: String): String {
        val arabic = normalizeArabic(toWesternDigits(s)).lowercase()
        val noMarks = Normalizer.normalize(arabic, Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        val sb = StringBuilder(noMarks.length)
        for (c in noMarks) sb.append(if (c.isLetterOrDigit()) c else ' ')
        return sb.toString().trim().replace(Regex("\\s+"), " ")
    }

    fun tokens(s: String): List<String> {
        val n = normalize(s)
        return if (n.isEmpty()) emptyList() else n.split(' ')
    }

    fun isArabicLetter(c: Char): Boolean = c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F'
}
