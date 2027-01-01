package com.personal.assistant.memory

import com.personal.assistant.lang.TextNormalizer

/**
 * What may not be remembered. Secrets never are; sensitive topics only when the user switched them on.
 * Word lists: they catch the plain ways of saying a thing, not every way.
 */
object Guard {
    private fun list(text: String) = text.split('|').map { TextNormalizer.normalize(it) }

    private val secretPhrases by lazy {
        list(
            "كلمة السر|كلمة المرور|الرقم السري|رمز التحقق|رمز الدخول|رمز القفل|بطاقة الائتمان|رقم البطاقة|رقم الحساب|" +
                "الرقم الوطني|الرقم القومي|رقم الهوية|رقم الجواز|password|passcode|pin|otp|cvv|iban|card number|" +
                "account number|api key|secret|token|passport number"
        )
    }

    private val sensitiveWords by lazy {
        list(
            // health
            "مرض|مريض|مرضي|دوائي|أدويتي|علاجي|طبيبي|صحتي|سكري|السكر|ضغط|ربو|دواء|أدوية|علاج|طبيب|نفسي|اكتئاب|قلق|حساسية|حامل|حمل|سرطان|مستشفى|" +
                "diabetes|diabetic|disease|sick|illness|medication|medicine|doctor|therapy|depression|anxiety|allergy|allergic|pregnant|cancer|" +
                // politics, religion, origin, orientation
                "سياسة|سياسي|حزب|حزبي|انتخاب|انتخابات|ديانتي|مذهبي|طائفتي|مسلم|مسلمة|مسيحي|مسيحية|قبيلتي|عرقي|مثلي|" +
                "politics|political|party|vote|election|religion|muslim|christian|jewish|ethnicity|race|gay|lesbian|" +
                // money
                "راتب|راتبي|دخلي|ديوني|قرض|مديون|salary|income|debt|loan"
        ).toSet()
    }

    fun secret(text: String): Boolean {
        val key = " " + TextNormalizer.normalize(text) + " "
        if (secretPhrases.any { " $it " in key || " و$it " in key }) return true
        // A long run of digits, however it is grouped: a card, an account or an identity number.
        return Regex("\\d(?:[ \\-]?\\d){8,}").containsMatchIn(TextNormalizer.toWesternDigits(text))
    }

    fun sensitive(text: String): Boolean = TextNormalizer.tokens(text).any { word ->
        val bare = word.removePrefix("و").removePrefix("ب").removePrefix("ال")
        listOf(word, word.removePrefix("و"), bare, bare.removeSuffix("ي")).any { it in sensitiveWords }
    }
}
