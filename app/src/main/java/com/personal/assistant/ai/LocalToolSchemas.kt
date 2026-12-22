package com.personal.assistant.ai

/**
 * Actions that delete or send, started only by fixed phrases. They are kept apart from [ToolSchemas] on
 * purpose: the model never sees them and its router rejects them as unknown.
 */
object LocalToolSchemas {
    const val FORGET = "forget_memory"
    const val DELETE_TASKS = "delete_tasks"
    const val CLEAR_NOTIFICATIONS = "clear_notifications"
    const val REPLY = "reply_notification"

    private fun str(name: String, required: Boolean = true) = ParamSpec(name, ParamType.STRING, required)

    val all: List<ToolSchema> = listOf(
        ToolSchema(FORGET, "Forget a saved word.", listOf(str("alias")), requiresConfirmation = true),
        ToolSchema(DELETE_TASKS, "Delete tasks.", listOf(str("query", required = false)), requiresConfirmation = true),
        ToolSchema(CLEAR_NOTIFICATIONS, "Clear notifications.", emptyList(), requiresConfirmation = true),
        ToolSchema(
            "schedule_repeating", "Repeat a reminder.",
            listOf(str("title"), str("start_iso"), str("every", required = true)), requiresConfirmation = true
        ),
        ToolSchema("delete_item", "Delete saved items.", listOf(str("kind"), str("query", required = false)), requiresConfirmation = true),
        ToolSchema("run_routine", "Run several phone controls.", listOf(str("steps")), requiresConfirmation = true),
        ToolSchema("morning_summary", "Morning summary.", listOf(str("lang")), requiresConfirmation = true),
        ToolSchema("save_shared", "Save shared text.", listOf(str("text")), requiresConfirmation = true),
        ToolSchema(
            "online_action", "Send or change something online.",
            listOf(str("service"), str("a"), str("b", required = false), str("lang")), requiresConfirmation = true
        ),
        ToolSchema(REPLY, "Reply to a notification.", listOf(str("key"), str("text")), requiresConfirmation = true)
    )
}
