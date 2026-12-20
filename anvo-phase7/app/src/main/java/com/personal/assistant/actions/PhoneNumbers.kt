package com.personal.assistant.actions

import com.personal.assistant.lang.TextNormalizer

/** Phone number cleaning to the international digits-only form used by wa.me. Pure Kotlin. */
object PhoneNumbers {
    private const val MIN_DIGITS = 8
    private const val MAX_DIGITS = 15
    /** A number that already starts with the country code is kept if it is at least this long after it. */
    private const val MIN_NATIONAL_LENGTH = 7

    /** Country code setting as digits only ("+20", "0020" and "20" all become "20"). */
    fun cleanCountryCode(raw: String): String {
        var d = TextNormalizer.toWesternDigits(raw).filter { it in '0'..'9' }
        if (raw.trim().startsWith("00") && d.startsWith("00")) d = d.drop(2)
        return d.trimStart('0')
    }

    /** True for 8 to 15 digits after removing separators, a leading plus and Eastern digits. */
    fun isPlausible(raw: String): Boolean {
        val d = TextNormalizer.toWesternDigits(raw).filter { it != ' ' && it != '-' && it != '+' && it != '(' && it != ')' && it != '.' }
        return d.length in MIN_DIGITS..MAX_DIGITS && d.all { it in '0'..'9' }
    }

    /**
     * Digits-only international number without "+" or "00", or null if it cannot be made valid.
     * Rules: "+" or "00" prefix means already international; a single leading "0" is a trunk
     * prefix replaced by [countryCode]; otherwise the code is prepended unless the number
     * clearly starts with it already.
     */
    fun toInternational(raw: String, countryCode: String): String? {
        val western = TextNormalizer.toWesternDigits(raw).trim()
        val hasPlus = western.startsWith("+")
        val digits = western.filter { it in '0'..'9' }
        if (digits.isEmpty()) return null
        val cc = cleanCountryCode(countryCode)
        val result = when {
            hasPlus -> digits
            digits.startsWith("00") -> digits.drop(2)
            digits.startsWith("0") -> if (cc.isEmpty()) return null else cc + digits.drop(1)
            cc.isEmpty() -> digits
            digits.startsWith(cc) && digits.length >= cc.length + MIN_NATIONAL_LENGTH -> digits
            else -> cc + digits
        }
        return if (result.length in MIN_DIGITS..MAX_DIGITS && !result.startsWith("0")) result else null
    }

    fun display(international: String): String = "+$international"
}
