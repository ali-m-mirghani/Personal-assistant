package com.personal.assistant.ai

/** First stage of every request: a known command becomes a tool call at once, without a model. */
fun interface RuleRouter {
    fun match(text: String): ToolCall?
}

object NoRuleRouter : RuleRouter {
    override fun match(text: String): ToolCall? = null
}

/**
 * The rule router of phase 6 (section 14.4 of SPEC.md). Order: the "send a WhatsApp message" command
 * ([WhatsAppRules]), then the device tools ([DeviceRules]: alarm, timer, settings panel, navigation,
 * call, open app). Patterns live in those two files, the time language in [TimeRules].
 * It never executes anything: its output goes through ToolRouter and the confirmation gate like any
 * other tool call. Precision over coverage: a sentence that does not match completely returns null.
 */
object DefaultRuleRouter : RuleRouter {
    override fun match(text: String): ToolCall? {
        val first = WhatsAppRules.parse(text).firstOrNull()
        if (first != null) {
            return ToolCall(
                "send_whatsapp_message",
                mapOf("recipient_query" to first.recipient, "message_body" to first.body)
            )
        }
        return ReminderRules.match(text) ?: CalendarRules.match(text) ?: DeviceRules.match(text)
    }
}
