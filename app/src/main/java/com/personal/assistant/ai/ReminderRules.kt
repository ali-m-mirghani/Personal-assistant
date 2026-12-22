package com.personal.assistant.ai

/**
 * A reminder with a time becomes a timer or an alarm of the clock app, labelled with what to remember.
 * The time itself is read by [DeviceRules] ("wake me ..."). Without a time it stays a free command for the model.
 */
object ReminderRules {
    private val patterns = listOf(
        // time first: "remind me in 10 minutes to call mom" / "ذكرني بعد ساعة أن أذاكر"
        Triple(Regex("""^remind me\s+((?:in|at|after)\s+.+?)\s+to\s+(.+)$""", RegexOption.IGNORE_CASE), 1, 2),
        Triple(Regex("""^[ذد]ك[ّ]?رني\s+((?:بعد|الساعة|الساعه)\s+.+?)\s+(?:أن|ان|إن)\s+(.+)$"""), 1, 2),
        // time last
        Triple(Regex("""^remind me\s+to\s+(.+?)\s+((?:in|at|after)\s+\S.*)$""", RegexOption.IGNORE_CASE), 2, 1),
        Triple(Regex("""^[ذد]ك[ّ]?رني\s+(?:أن|ان|إن)\s+(.+?)\s+((?:بعد|الساعة|الساعه)\s+.+)$"""), 2, 1),
    )

    fun match(text: String): ToolCall? {
        val t = text.trim().trimEnd('.', '!', '؟', '?').replace(Regex("""\s+"""), " ")
        for ((regex, timeGroup, whatGroup) in patterns) {
            val m = regex.matchEntire(t) ?: continue
            val english = t[0] in 'a'..'z' || t[0] in 'A'..'Z'
            val wake = (if (english) "wake me " else "صحيني ") + m.groupValues[timeGroup]
            val call = DeviceRules.match(wake) ?: continue
            if (call.name != "set_timer" && call.name != "set_alarm") continue
            return call.copy(args = call.args + ("label" to m.groupValues[whatGroup].trim()))
        }
        return null
    }
}
