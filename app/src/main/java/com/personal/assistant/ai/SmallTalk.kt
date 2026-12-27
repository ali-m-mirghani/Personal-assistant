package com.personal.assistant.ai

/**
 * Messages that cannot be a command: greetings, thanks and a few openers that only ask for words. They are
 * answered with a short prompt and no tools, so the phone does not read the whole tool prompt first.
 * Precision over coverage: anything not listed here takes the full path.
 */
object SmallTalk {
    private val PHRASES = listOf(
        "hi", "hello", "hey", "good morning", "good evening", "good night", "how are you", "thanks", "thank you",
        "bye", "who are you", "tell me a joke",
        "مرحبا", "اهلا", "هلا", "هاي", "السلام عليكم", "صباح الخير", "مساء الخير", "تصبح على خير",
        "كيف حالك", "ازيك", "شكرا", "شكرا لك", "مع السلامة", "من أنت", "انت مين", "قل لي نكتة"
    ).map(::normalize).toSet()

    private val OPENERS = listOf("why", "explain", "لماذا", "اشرح", "ما معنى", "احكي لي", "احك لي")
        .map { normalize(it) + " " }

    /** "Why don't you call her" is a request, not a question. */
    private val REQUESTS = listOf("why don't", "why not", "why can't", "لماذا لا", "لماذا لم")
        .map(::normalize)

    fun matches(text: String): Boolean {
        val t = normalize(text)
        if (t in PHRASES) return true
        return OPENERS.any { t.startsWith(it) } && REQUESTS.none { t.startsWith(it) }
    }

    /** Lower case, one spelling for the Arabic letters people mix, no vowel marks, punctuation or emoji. */
    private fun normalize(text: String): String = text.lowercase()
        .replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ى', 'ي').replace('ة', 'ه')
        .replace('’', '\'')
        .replace(Regex("[^\\p{L}\\p{N}']+"), " ")
        .trim()

    /** The whole system message of the short path. */
    fun system(profile: Profile, context: String = ""): String =
        "You are Anvo, a brief on-device phone assistant. Reply briefly in the language of the user's last message. " +
            "Use Modern Standard Arabic for Arabic." + LocalPrompts.personal(profile) +
            "\nOutput exactly one JSON object: {\"reply\": <short text>}." + context + "\n/no_think"

    /** Earlier turns sent with it: enough to follow on, few enough to read quickly. */
    const val TURNS = 3
}
