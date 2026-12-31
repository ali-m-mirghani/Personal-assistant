package com.personal.assistant.ai

import com.personal.assistant.lang.TextNormalizer

/**
 * The words a command is made of. A message with none of them is chat, and the local model answers it with the
 * short prompt. This list can be finished, unlike a list of the ways to say hello. A word too many only costs
 * time (the full prompt is read); a missing one makes a command look like chat.
 */
object CommandHints {
    /** Looked for anywhere inside an Arabic word, which may carry prefixes and suffixes. */
    private val arabic = listOf(
        "منبه", "نبهني", "صحيني", "صحني", "ايقظ", "فوقني", "موقت", "تايمر", "تيمر", "تنازلي", "ساعه", "دقيق", "دقايق", "ثواني",
        "ذكرني", "ذكريني", "فكرني", "تذكر", "احفظ", "سجل", "اتصل", "اتصال", "كلم", "مكالم", "رنلي", "افتح", "تفتح",
        "فتحلي", "شغل", "اطفي", "اقفل", "سكر", "ادخل", "اطلق", "تطبيق", "برنامج", "اعدادا", "اعدادت", "انترنت",
        "وايفاي", "بلوتوث", "شبك", "صوت", "ارسل", "ترسل", "ابعت", "تبعت", "ابعث", "راسل", "رساله", "رسايل", "رسائل",
        "واتس", "خدني", "خذني", "وديني", "وصلني", "اوصل", "وجهني", "دلني", "اروح", "اذهب", "طريق", "اتجاه", "ملاح",
        "موعد", "مواعيد", "اجتماع", "تقويم", "مقابله", "رقم", "جهات", "اشعار", "تنبيه", "اضبط", "ظبط", "ضبط",
        "اضف", "ضيف", "انشئ", "اعمل", "حطلي"
    ).map { TextNormalizer.normalize(it) }

    /** Too short to look for inside other words. */
    private val arabicWords = setOf("رن", "ارن", "نت", "النت", "واي", "الواي", "حط", "حدث")

    /** The start of an English word. */
    private val english = listOf(
        "alarm", "wake", "timer", "countdown", "remind", "remember", "save", "note", "call", "phone", "dial", "ring",
        "buzz", "open", "launch", "start", "run", "app", "setting", "wifi", "wi", "internet", "network", "volume",
        "sound", "bluetooth", "data", "send", "text", "messag", "msg", "whatsapp", "navigat", "direction", "drive",
        "route", "schedul", "calendar", "meeting", "appointment", "event", "contact", "number", "notification",
        "set", "add", "create", "turn", "take", "go", "get", "minute", "min", "hour", "second"
    )

    /** Short ones must be the whole word: "go" is not "good", "app" is not "apple". */
    private const val WHOLE_WORD_UP_TO = 3

    fun any(text: String): Boolean {
        if (text.any { it.isDigit() }) return true
        return TextNormalizer.tokens(text).any { w ->
            w in arabicWords || arabic.any { it in w } ||
                english.any { if (it.length <= WHOLE_WORD_UP_TO) w == it || w == it + "s" else w.startsWith(it) }
        }
    }

    /** True when the newest message may be a command, or answers a question about an earlier one. */
    fun mayBeCommand(turns: List<LlmMessage>): Boolean {
        val last = turns.lastOrNull() ?: return false
        if (any(last.content)) return true
        val asked = turns.getOrNull(turns.size - 2)?.takeIf { it.role == Role.ASSISTANT }?.content?.trim().orEmpty()
        if (!asked.endsWith("?") && !asked.endsWith("؟")) return false
        return turns.dropLast(1).lastOrNull { it.role == Role.USER }?.let { any(it.content) } == true
    }
}
