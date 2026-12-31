package com.personal.assistant.ai

import com.personal.assistant.lang.TextNormalizer

/**
 * Whether a message that no rule took is a general question, to be offered to the cloud model. Nothing is sent by
 * this: the review card comes first. Questions about the phone, the moment or the user's own lists stay here.
 */
object CloudQuestion {
    private fun words(list: String) = list.split(' ').map { TextNormalizer.normalize(it) }.toSet()

    private val openers = words(
        "what why how who whom where when which explain define compare is are does do did can " +
            "ما ماذا لماذا ليش ليه كيف متى اين أين وين فين من كم هل اشرح فسر عرف عرفني قارن ايه إيه ماهو ماهي شو"
    )
    private val local = words(
        "time date today tomorrow weather battery مهامي مواعيدي ملاحظاتي رسائلي اشعاراتي " +
            "الساعة الوقت التاريخ اليوم الطقس البطارية"
    )
    private val greetings = listOf(
        "how are", "how r", "who are you", "what can you", "can you", "do you",
        "كيف حالك", "كيف الحال", "كيف انت", "من انت", "هل يمكنك", "هل تستطيع", "هل تقدر", "ماذا تستطيع"
    ).map { TextNormalizer.normalize(it) }
    private val ownData = Regex("\\bmy (?:tasks|notes|calendar|messages|notifications|reminders|files)\\b")

    fun matches(text: String): Boolean {
        val n = TextNormalizer.normalize(text)
        val tokens = TextNormalizer.tokens(text)
        if (tokens.size < 3 || tokens.first() !in openers) return false
        if (greetings.any { n == it || n.startsWith("$it ") }) return false
        return tokens.none { it in local } && !ownData.containsMatchIn(n)
    }
}
