package com.personal.assistant.ai

import com.personal.assistant.actions.DeviceCommand

/** The one place that says what may happen without the user's confirmation (SPEC.md sections 6 and 9). */
object ConfirmationGate {
    /** These always show a preview of their own, whoever proposed them. */
    val SENSITIVE: Set<String> =
        setOf(
            "send_whatsapp_message", "make_call", "set_alarm", "set_timer", "create_calendar_event",
            "schedule_task", "read_notifications", "remember_fact"
        )

    /** Local actions (see [LocalToolSchemas]): each one waits for its card. */
    val SENSITIVE_LOCAL: Set<String> = LocalToolSchemas.all.map { it.name }.toSet()

    /** A model call with no preview of its own gets the generic one first (policy of models.json). */
    fun needsModelPreview(toolName: String, source: Source, confirmAllModelCalls: Boolean, confirmed: Boolean): Boolean =
        source == Source.MODEL && confirmAllModelCalls && !confirmed && toolName !in SENSITIVE

    /** Last check before a command runs without a card. Anything not listed here needs one. */
    fun mayRunUnconfirmed(command: DeviceCommand): Boolean =
        command is DeviceCommand.OpenApp || command is DeviceCommand.OpenSettingsPanel || command is DeviceCommand.Navigate
}
