package com.personal.assistant.lang

/** Detects "ar" or "en" by the share of Arabic vs Latin letters. Ties and no letters use [fallback]. */
object LanguageDetector {
    fun detect(text: String, fallback: String): String {
        var arabic = 0
        var latin = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (!Character.isLetter(cp)) continue
            if (isArabic(cp)) arabic++ else if (isLatin(cp)) latin++
        }
        return when {
            arabic > latin -> "ar"
            latin > arabic -> "en"
            else -> fallback
        }
    }

    private fun isArabic(cp: Int) =
        cp in 0x0600..0x06FF || cp in 0x0750..0x077F || cp in 0x08A0..0x08FF ||
            cp in 0xFB50..0xFDFF || cp in 0xFE70..0xFEFF

    private fun isLatin(cp: Int) = cp in 0x41..0x5A || cp in 0x61..0x7A || cp in 0xC0..0x24F
}
