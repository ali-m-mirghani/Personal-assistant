package com.personal.assistant.ai

/**
 * In questions mode, the subject of a plain general-knowledge question: the only words that leave the phone
 * for Wikipedia. Anything that looks personal, has a number, or is not such a question returns null.
 */
object QuestionTopic {
    private const val I = "(?i)"
    private val shapes = listOf(
        Regex(I + "^(?:what|who|where) (?:is|are|was|were) (?:(?:a|an|the) )?(.+)$"),
        Regex(I + "^(?:tell me about|define|explain) (?:(?:a|an|the) )?(.+)$"),
        Regex("^(?:ما|من) (?:هو|هي|هم|هى) (.+)$"),
        Regex("^(?:ما|ماهو|ماهي) (?:معنى )?(.+)$"),
        Regex("^(?:عرفني|عرّفني) (?:على|عن|ب) ?(.+)$"),
        Regex("^(?:أين|اين) (?:تقع|يقع|توجد|يوجد) (.+)$"),
    )
    private val personal = setOf(
        "i", "me", "my", "mine", "we", "us", "our", "you", "your", "he", "him", "his", "she", "her", "they", "their",
        "time", "date", "today", "tomorrow", "weather", "battery", "this", "that", "it",
        "انا", "أنا", "انت", "أنت", "لي", "عندي", "معي", "أمي", "امي", "أبي", "ابي", "أخي", "اخي", "بيتي", "هذا", "هذه",
        "الوقت", "الساعة", "الساعه", "التاريخ", "اليوم", "الطقس", "البطارية", "رقم",
    )

    fun of(text: String): String? {
        val t = text.trim().trimEnd('.', '!', '؟', '?', ' ').replace(Regex("\\s+"), " ")
        val topic = shapes.firstNotNullOfOrNull { it.matchEntire(t)?.groupValues?.get(1) }?.trim() ?: return null
        val words = topic.split(' ')
        if (words.size > 6 || topic.any { it.isDigit() } || '@' in topic) return null
        // An Arabic word of four letters or more that ends in "ي" without "ال" is usually "my ...".
        val mine = words.any { it.lowercase().trim(',', '،', '\'') in personal || (it.length >= 4 && it.endsWith("ي") && !it.startsWith("ال")) }
        return if (mine) null else topic
    }
}
