package com.personal.assistant.ai

enum class ParamType { STRING, INT, BOOLEAN, INT_LIST }

data class ParamSpec(
    val name: String,
    val type: ParamType,
    val required: Boolean = true,
    val min: Int? = null,
    val max: Int? = null,
    val allowed: List<String>? = null
)

data class ToolSchema(
    val name: String,
    val description: String,
    val params: List<ParamSpec>,
    val requiresConfirmation: Boolean,
    val oneOfRequired: List<String> = emptyList()
)

/** Single source of truth for tools (section 6 of SPEC.md). Descriptions are short English. */
object ToolSchemas {
    private fun str(name: String, required: Boolean = true, allowed: List<String>? = null) =
        ParamSpec(name, ParamType.STRING, required, allowed = allowed)

    private fun int(name: String, min: Int? = null, max: Int? = null, required: Boolean = true) =
        ParamSpec(name, ParamType.INT, required, min, max)

    val all: List<ToolSchema> = listOf(
        ToolSchema(
            "send_whatsapp_message", "Send a WhatsApp message.",
            listOf(
                str("recipient_query"),
                str("phone_number", required = false),
                str("message_body"),
                ParamSpec("is_business", ParamType.BOOLEAN, required = false)
            ),
            requiresConfirmation = true
        ),
        ToolSchema(
            "make_call", "Call a contact or number.",
            listOf(str("recipient_query", required = false), str("phone_number", required = false)),
            requiresConfirmation = true,
            oneOfRequired = listOf("recipient_query", "phone_number")
        ),
        ToolSchema(
            "set_alarm", "Set an alarm.",
            listOf(
                int("hour", 0, 23),
                int("minute", 0, 59),
                str("label"),
                ParamSpec("days", ParamType.INT_LIST, required = false, min = 1, max = 7)
            ),
            requiresConfirmation = true
        ),
        ToolSchema(
            "set_timer", "Set a timer.",
            listOf(int("seconds", 1, 86400), str("label")),
            requiresConfirmation = true
        ),
        ToolSchema("open_app", "Open an app.", listOf(str("app_name")), requiresConfirmation = false),
        ToolSchema(
            "open_settings_panel", "Open a settings panel.",
            listOf(str("panel", allowed = listOf("wifi", "internet", "volume"))),
            requiresConfirmation = false
        ),
        ToolSchema("navigate_to", "Navigate to a place.", listOf(str("destination")), requiresConfirmation = false),
        ToolSchema(
            "create_calendar_event", "Create a calendar event.",
            listOf(str("title"), str("start_iso"), str("end_iso"), str("location", required = false)),
            requiresConfirmation = true
        ),
        ToolSchema("lookup_contact", "Look up a contact locally.", listOf(str("query")), requiresConfirmation = false),
        ToolSchema(
            "schedule_task", "Remind about something on a date.",
            listOf(str("title"), str("start_iso")),
            requiresConfirmation = true
        ),
        ToolSchema(
            "read_notifications", "Show phone notifications.",
            listOf(str("mode", allowed = listOf("list", "summary")), str("app_name", required = false)),
            requiresConfirmation = true
        ),
        ToolSchema(
            "remember_fact", "Save a fact the user asks to remember.",
            listOf(str("key"), str("value")),
            requiresConfirmation = true
        )
    )

    fun find(name: String): ToolSchema? = all.firstOrNull { it.name == name }
}
