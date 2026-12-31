package com.personal.assistant.ai

import com.personal.assistant.actions.PhoneNumbers
import com.personal.assistant.lang.LanguageDetector

/**
 * Two small corrections the phase-7 decision (HANDOFF.md) asks the app to make to tool calls written by the
 * model, before ToolRouter validates them. They never touch calls from the rule router.
 *
 * 1. A phone number written into recipient_query is also given as phone_number. For make_call the query is then
 *    dropped (the number is what is dialed); send_whatsapp_message needs recipient_query, so it keeps it.
 * 2. A missing label of set_alarm or set_timer is filled in with the default word in the command's language.
 *    (The evaluation did not compare labels, and counted a missing one as filled by the app.)
 */
object ToolCallFixups {
    fun apply(call: ToolCall, userText: String): ToolCall {
        val args = LinkedHashMap(call.args)
        var changed = false
        when (call.name) {
            "send_whatsapp_message", "make_call" -> {
                val q = (args["recipient_query"] as? String)?.trim()
                if (q != null && args["phone_number"] == null && PhoneNumbers.isPlausible(q)) {
                    args["phone_number"] = q
                    if (call.name == "make_call") args.remove("recipient_query")
                    changed = true
                }
            }
            "set_alarm", "set_timer" -> {
                val label = args["label"]
                if (label == null || (label is String && label.isBlank())) {
                    args["label"] = defaultLabel(call.name, userText)
                    changed = true
                }
            }
        }
        return if (changed) ToolCall(call.name, args) else call
    }

    fun defaultLabel(tool: String, userText: String): String {
        val arabic = LanguageDetector.detect(userText, "") == "ar"
        return when (tool) {
            "set_alarm" -> if (arabic) "منبه" else "Alarm"
            else -> if (arabic) "مؤقت" else "Timer"
        }
    }
}
