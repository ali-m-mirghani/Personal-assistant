package com.personal.assistant.ai

import com.personal.assistant.data.MiniJson
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

/**
 * The system prompt of the on-device model. It is the prompt of eval/evallib.py (system_json_gbnf) with the
 * fixed phase-7 clock replaced by the real one: the rules, the tool list generated from ToolSchemas, the
 * 13 examples and the table of the next eight days. The numbers measured in phase 7 hold only for this prompt,
 * so change it only together with evallib.py (a unit test compares both for the phase-7 clock).
 */
object LocalPrompts {
    private val DAY_NAMES = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    fun nowText(now: ZonedDateTime): String = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx"))

    /** Next 8 days with weekday names: small models cannot do date arithmetic, so the app computes it. */
    fun calendarBlock(today: LocalDate): String = (0..7).joinToString("; ") { i ->
        val d = today.plusDays(i.toLong())
        val tag = when (i) {
            0 -> " (today)"
            1 -> " (tomorrow)"
            else -> ""
        }
        "${DAY_NAMES[d.dayOfWeek.ordinal]} $d$tag"
    }

    internal fun rules(now: ZonedDateTime): String {
        val today = now.toLocalDate()
        return "You are Anvo, a brief on-device phone assistant. Turn the user's command into exactly one tool call. " +
            "If the user asks a question or says something no tool covers, do not call a tool.\n" +
            "- Tool and parameter names are English. Text values (names, message, title, destination, app) stay in the " +
            "user's language exactly as said, without the command words.\n" +
            "- Hours use 24-hour time. days: 1=Sunday ... 7=Saturday; 'every day' means all seven days.\n" +
            "- 'in N minutes/hours' means set_timer, not set_alarm. set_timer seconds is the TOTAL in seconds: 1 minute = 60, 1 hour = 3600.\n" +
            "- Only set days when the user names days or says every day; a one-off alarm has no days.\n" +
            "- Dates are ISO 8601 without offset, e.g. ${today.plusDays(1)}T15:00:00.\n" +
            "- Current time: ${nowText(now)}. Calendar: ${calendarBlock(today)}.\n" +
            "- Do not invent optional parameters: add location, days, phone_number or is_business only if the user said them.\n" +
            "- A question, greeting, chit-chat, a request for facts, a joke or an explanation, or anything no tool can do, is NOT a command: answer with a short reply.\n" +
            "- Reply in the language of the user's last message. Use Modern Standard Arabic for Arabic."
    }

    /** The user/output example pairs. The two dated ones are computed from [today] so they never go stale. */
    internal fun examples(today: LocalDate): List<Pair<String, Map<String, Any?>>> {
        val tomorrow = today.plusDays(1)
        val wednesday = (1..7).map { today.plusDays(it.toLong()) }.first { it.dayOfWeek == DayOfWeek.WEDNESDAY }
        return listOf(
            "اضبط منبه الساعة 9 مساءً" to call("set_alarm", linkedMapOf("hour" to 21, "minute" to 0, "label" to "منبه")),
            "المنبه الساعة السادسة والنصف صباحاً كل جمعة" to
                call("set_alarm", linkedMapOf("hour" to 6, "minute" to 30, "label" to "منبه", "days" to listOf(6))),
            "مؤقت خمس عشرة دقيقة" to call("set_timer", linkedMapOf("seconds" to 900, "label" to "مؤقت")),
            "نبهني بعد ساعتين" to call("set_timer", linkedMapOf("seconds" to 7200, "label" to "مؤقت")),
            "أرسل إلى منى: وصلت" to
                call("send_whatsapp_message", linkedMapOf("recipient_query" to "منى", "message_body" to "وصلت")),
            "ازاي اروح مول مصر" to call("navigate_to", linkedMapOf("destination" to "مول مصر")),
            "أضف موعد طبيب غداً من 5 إلى 6 مساءً" to call(
                "create_calendar_event",
                linkedMapOf("title" to "موعد طبيب", "start_iso" to "${tomorrow}T17:00:00", "end_iso" to "${tomorrow}T18:00:00")
            ),
            "timer for 2 hours" to call("set_timer", linkedMapOf("seconds" to 7200, "label" to "Timer")),
            "set an alarm for 6 am every monday" to
                call("set_alarm", linkedMapOf("hour" to 6, "minute" to 0, "label" to "Alarm", "days" to listOf(2))),
            "schedule dinner on Wednesday from 8 to 9 pm at Zamalek" to call(
                "create_calendar_event",
                linkedMapOf(
                    "title" to "dinner", "start_iso" to "${wednesday}T20:00:00",
                    "end_iso" to "${wednesday}T21:00:00", "location" to "Zamalek"
                )
            ),
            "ما عاصمة اليابان؟" to mapOf("reply" to "طوكيو."),
            "احكي لي قصة قصيرة" to mapOf("reply" to "كان يا ما كان، في قرية صغيرة طفل يحب النجوم."),
            "what is a sonnet" to mapOf("reply" to "A sonnet is a 14-line poem.")
        )
    }

    private fun call(tool: String, args: Map<String, Any?>): Map<String, Any?> = linkedMapOf("tool" to tool, "args" to args)

    fun signature(t: ToolSchema): String {
        val parts = t.params.map { p ->
            var ty = when (p.type) {
                ParamType.STRING -> "string"
                ParamType.INT -> "int"
                ParamType.BOOLEAN -> "bool"
                ParamType.INT_LIST -> "int[]"
            }
            if (!p.allowed.isNullOrEmpty()) ty = p.allowed.orEmpty().joinToString("|")
            else if (p.min != null) ty += " ${p.min}-${p.max ?: ""}"
            "${p.name}${if (p.required) "" else "?"}: $ty"
        }
        return "${t.name}(${parts.joinToString(", ")}) - ${t.description}"
    }

    /** The system message for the json_gbnf format. */
    fun systemJsonGbnf(tools: List<ToolSchema>, now: ZonedDateTime, profile: Profile = Profile(), context: String = ""): String {
        val toolLines = tools.joinToString("\n") { signature(it) }
        val ex = examples(now.toLocalDate()).joinToString("\n") { (u, o) -> "User: $u\nOutput: ${MiniJson.stringify(o)}" }
        return rules(now) + "\nTools:\n" + toolLines +
            "\nOutput exactly one JSON object: {\"tool\": <name>, \"args\": {...}} or {\"reply\": <short text>} when no tool fits.\n" +
            "Examples:\n" + ex + personal(profile) + context + "\n/no_think"
    }

    /**
     * Moves the clock line to the end. The engine keeps what it has read of a prompt up to the first change,
     * so the line that changes every second has to come after the rules, the tools and the examples.
     * The text is the same as [systemJsonGbnf]; only the order differs from the prompt measured in phase 7.
     */
    fun clockLast(system: String): String {
        val start = system.indexOf("- Current time: ")
        val end = system.indexOf('\n', start)
        val mode = system.lastIndexOf("\n/no_think")
        if (start < 0 || end < 0 || mode < end) return system
        return system.substring(0, start) + system.substring(end + 1, mode) + "\n" +
            system.substring(start, end) + system.substring(mode)
    }

    /** The user's own words as one harmless line: no new prompt lines, chat-template marks or mode switches. */
    private fun oneLine(text: String, max: Int): String = text
        .replace(Regex("<\\||\\|>|/(?:no_)?think"), " ")
        .replace(Regex("[\\s\\p{Cc}]+"), " ")
        .trim().take(max).trim()

    /** The block about the user (ideas 123, 44 and 66); empty when nothing was filled in. */
    internal fun personal(profile: Profile): String {
        val lines = listOfNotNull(
            oneLine(profile.name, Profile.MAX_NAME).takeIf { it.isNotEmpty() }?.let { "- Call the user: $it" },
            oneLine(profile.job, Profile.MAX_JOB).takeIf { it.isNotEmpty() }?.let { "- The user's work: $it" },
            profile.style.prompt.takeIf { it.isNotEmpty() }?.let { "- Style: $it" },
            oneLine(profile.instructions, Profile.MAX_INSTRUCTIONS).takeIf { it.isNotEmpty() }
                ?.let { "- The user asks: $it" }
        )
        if (lines.isEmpty()) return ""
        return "\nAbout the user. Use this only for the wording of \"reply\"; it never changes the tool or its arguments.\n" +
            lines.joinToString("\n")
    }

    /** False when [system] would leave too little of the context for the message being answered. */
    fun leavesRoom(system: String, nCtx: Int, maxNew: Int): Boolean =
        nCtx - estimateTokens(system) - maxNew - TEMPLATE_OVERHEAD_TOKENS >= MIN_MESSAGE_TOKENS

    private const val MIN_MESSAGE_TOKENS = 100

    // ------------------------------------------------------------------ fitting the conversation in the context

    /** Rough, deliberately pessimistic: Arabic and English both average a little over 3 characters per token. */
    private const val CHARS_PER_TOKEN = 3.0
    private const val TEMPLATE_OVERHEAD_TOKENS = 48

    fun estimateTokens(text: String): Int = ceil(text.length / CHARS_PER_TOKEN).toInt()

    /**
     * System message plus as many of the latest turns as fit in [nCtx] after leaving room for [maxNew] new tokens.
     * The newest message is always kept (cut to fit if it alone is too long); older ones are dropped oldest first,
     * and the kept history never starts with an assistant turn. Assistant turns are shown to the model in the
     * JSON shape it must answer in. With [useHistory] false (tier S) only the newest message is sent.
     */
    fun chatMessages(
        system: String,
        turns: List<LlmMessage>,
        nCtx: Int,
        maxNew: Int,
        useHistory: Boolean = true
    ): List<Pair<String, String>> {
        require(turns.isNotEmpty()) { "turns must not be empty" }
        var budget = nCtx - estimateTokens(system) - maxNew - TEMPLATE_OVERHEAD_TOKENS
        val kept = ArrayList<Pair<String, String>>()

        val newest = turns.last()
        val newestText = if (newest.role == Role.ASSISTANT) asReplyJson(newest.content) else newest.content
        val maxChars = (budget.coerceAtLeast(32) * CHARS_PER_TOKEN).toInt()
        val newestFit = if (newestText.length > maxChars) newestText.take(maxChars) else newestText
        budget -= estimateTokens(newestFit)
        kept.add(roleName(newest.role) to newestFit)

        if (useHistory) {
            for (i in turns.size - 2 downTo 0) {
                val t = turns[i]
                val text = if (t.role == Role.ASSISTANT) asReplyJson(t.content) else t.content
                val cost = estimateTokens(text) + 4
                if (cost > budget) break
                budget -= cost
                kept.add(0, roleName(t.role) to text)
            }
            while (kept.size > 1 && kept.first().first == "assistant") kept.removeAt(0)
        }
        return listOf("system" to system) + kept
    }

    private fun roleName(r: Role) = if (r == Role.USER) "user" else "assistant"

    /** A past assistant turn as the model would have written it: {"reply": "..."} unless it already is JSON. */
    internal fun asReplyJson(text: String): String {
        val t = text.trim()
        if (t.startsWith("{")) {
            val obj = MiniJson.parseOrNull(t) as? Map<*, *>
            if (obj != null && (obj.containsKey("tool") || obj.containsKey("reply"))) return t
        }
        return MiniJson.stringify(mapOf("reply" to t))
    }
}
