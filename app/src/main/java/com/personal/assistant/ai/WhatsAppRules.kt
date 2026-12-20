package com.personal.assistant.ai

import com.personal.assistant.lang.TextNormalizer

/** One way of cutting "send Ahmed Ali good evening" into a recipient name and a message body. */
data class MessageSplit(
    val recipient: String,
    val body: String,
    /** True when the Arabic preposition "ل" was removed from the first word ("لأحمد" -> "أحمد"). */
    val strippedPrefix: Boolean = false
) {
    val nameWords: Int get() = recipient.trim().split(Regex("\\s+")).size
}

/**
 * Narrow bilingual patterns for "send <person> <text>" (phase 3). Phase 6 widens the coverage.
 * The text is split into words, so the message body always keeps the user's own words.
 * When the cut between name and body is not marked (a colon, "saying", "تقول"), every cut
 * with a name of one to three words is returned and the caller chooses by looking in the contacts.
 */
object WhatsAppRules {
    private const val MAX_NAME_WORDS = 3

    private val verbs = setOf("send", "text", "message", "msg", "whatsapp", "ارسل", "ابعت", "ابعث", "راسل")
    private val politeOpeners = setOf("please", "pls", "kindly")
    private val politePairs = setOf("من" to "فضلك", "لو" to "سمحت")
    private val skipWords = setOf("a", "an", "whatsapp", "message", "msg", "text", "to", "رساله", "واتساب", "واتس", "الي", "ل")
    private val leadWords = setOf("saying", "say", "says", "that", "تقول", "نصها", "مفادها", "يقول")
    private val otherChannels = setOf("email", "mail", "sms", "ايميل", "الايميل", "بريد", "البريد")

    fun parse(text: String): List<MessageSplit> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        val raw = trimmed.split(Regex("\\s+"))
        val kws = raw.map { TextNormalizer.normalize(it) }
        if (kws.any { it in otherChannels } || TextNormalizer.tokens(trimmed).any { it in otherChannels }) return emptyList()

        var i = 0
        while (i < kws.size && kws[i] in politeOpeners) i++
        if (i + 1 < kws.size && (kws[i] to kws[i + 1]) in politePairs) i += 2
        if (i >= kws.size) return emptyList()

        // "note to self buy milk"
        if (i + 3 < kws.size && kws[i] == "note" && kws[i + 1] == "to" && kws[i + 2] == "self") {
            val body = raw.subList(i + 3, raw.size).joinToString(" ")
            return listOf(MessageSplit("note to self", body))
        }

        if (kws[i] !in verbs) return emptyList()
        i++
        while (i < kws.size - 2 && kws[i] in skipWords) i++
        val rest = raw.subList(i, raw.size)
        val restKw = kws.subList(i, kws.size)
        if (rest.size < 2) return emptyList()

        // Explicit separator: "send Ahmed: good evening"
        for (j in 0 until minOf(MAX_NAME_WORDS, rest.size - 1)) {
            val w = rest[j]
            if (w.endsWith(":") || w.endsWith("：")) {
                val name = (rest.subList(0, j) + w.trimEnd(':', '：')).joinToString(" ")
                val body = rest.subList(j + 1, rest.size).joinToString(" ")
                if (name.isBlank() || body.isBlank()) return emptyList()
                return withPrefixVariants(name, body)
            }
        }

        val out = ArrayList<MessageSplit>()
        for (k in 1..minOf(MAX_NAME_WORDS, rest.size - 1)) {
            if (restKw.subList(0, k).any { it in leadWords || it.isEmpty() }) break
            val bodyStart = skipLead(restKw, k)
            if (bodyStart >= rest.size) continue
            val name = rest.subList(0, k).joinToString(" ")
            val body = rest.subList(bodyStart, rest.size).joinToString(" ")
            out.addAll(withPrefixVariants(name, body))
        }
        return out
    }

    /** Index where the real body starts, after "saying", "تقول", "a message" or "رسالة". */
    private fun skipLead(kws: List<String>, from: Int): Int {
        var s = from
        while (s < kws.size - 1) {
            s = when {
                kws[s] in leadWords || kws[s] == "رساله" -> s + 1
                kws[s] == "a" && kws[s + 1] == "message" && s + 2 < kws.size -> s + 2
                else -> return s
            }
        }
        return s
    }

    private fun withPrefixVariants(name: String, body: String): List<MessageSplit> {
        val first = name.trim().split(Regex("\\s+"))[0]
        if (first.length > 2 && first.startsWith("ل")) {
            val stripped = name.trim().removePrefix("ل")
            return listOf(MessageSplit(stripped, body, strippedPrefix = true), MessageSplit(name.trim(), body))
        }
        return listOf(MessageSplit(name.trim(), body))
    }

    /** The order in which the contacts are searched: longest name first, the unchanged word before the stripped one. */
    fun searchOrder(splits: List<MessageSplit>): List<MessageSplit> =
        splits.sortedWith(compareByDescending<MessageSplit> { it.nameWords }.thenBy { it.strippedPrefix })
}

/**
 * Phase 3 and 5 router: the "send a WhatsApp message" command, then the small device patterns of
 * [DeviceRules]. Phase 6 replaces it with the full RuleRouter and keeps WhatsAppRules.
 */
object BasicRuleRouter : RuleRouter {
    override fun match(text: String): ToolCall? {
        val first = WhatsAppRules.parse(text).firstOrNull()
        if (first != null) {
            return ToolCall(
                "send_whatsapp_message",
                mapOf("recipient_query" to first.recipient, "message_body" to first.body)
            )
        }
        return DeviceRules.match(text)
    }
}
