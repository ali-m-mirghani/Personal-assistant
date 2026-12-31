package com.personal.assistant.ai

/**
 * Actions that delete or send, started only by fixed phrases. They are kept apart from [ToolSchemas] on
 * purpose: the model never sees them and its router rejects them as unknown.
 */
object LocalToolSchemas {
    const val FORGET = "forget_memory"
    const val DELETE_TASKS = "delete_tasks"
    const val SCHEDULE_SMART = "schedule_smart"
    const val CLEAR_NOTIFICATIONS = "clear_notifications"
    const val EDIT_EVENT = "edit_event"
    const val RUN_MACRO = "run_macro"
    const val REPLY = "reply_notification"
    const val FORGET_ABOUT = "forget_about"
    const val IMPORT_MEMORY = "import_memory"
    const val CLEAR_MEMORY = "clear_memory"
    const val CLEAR_SENSITIVE = "clear_sensitive_memory"
    const val LEARN_PHRASE = "learn_phrase"
    const val CLEAR_LEARNED = "clear_learned"
    const val EXPORT_MISSED = "export_missed"
    const val SHARE_CRASH = "share_crash_report"
    const val EXPORT_EXPENSES = "export_expenses"

    private fun str(name: String, required: Boolean = true) = ParamSpec(name, ParamType.STRING, required)

    val all: List<ToolSchema> = listOf(
        ToolSchema(FORGET, "Forget a saved word.", listOf(str("alias")), requiresConfirmation = true),
        ToolSchema(SCHEDULE_SMART, "Schedule a reminder.",
            listOf("title", "at", "every", "kind", "month_day", "prayer", "offset").map { str(it) }, requiresConfirmation = true),
        ToolSchema(EXPORT_EXPENSES, "Export the expenses as a CSV file.", emptyList(), requiresConfirmation = true),
        ToolSchema(FORGET_ABOUT, "Forget facts.", listOf(str("facts")), requiresConfirmation = true),
        ToolSchema(IMPORT_MEMORY, "Save imported facts.", listOf(str("facts")), requiresConfirmation = true),
        ToolSchema(CLEAR_MEMORY, "Erase all memory.", emptyList(), requiresConfirmation = true),
        ToolSchema(CLEAR_SENSITIVE, "Erase sensitive memory.", emptyList(), requiresConfirmation = true),
        ToolSchema(LEARN_PHRASE, "Learn what a phrase means.", listOf(str("said"), str("meant")), requiresConfirmation = true),
        ToolSchema(CLEAR_LEARNED, "Erase what was learned.", emptyList(), requiresConfirmation = true),
        ToolSchema(EXPORT_MISSED, "Share misunderstood commands.", emptyList(), requiresConfirmation = true),
        ToolSchema(SHARE_CRASH, "Share the crash report.", emptyList(), requiresConfirmation = true),
        ToolSchema(DELETE_TASKS, "Delete tasks.", listOf(str("query", required = false)), requiresConfirmation = true),
        ToolSchema(CLEAR_NOTIFICATIONS, "Clear notifications.", emptyList(), requiresConfirmation = true),
        ToolSchema(
            "schedule_repeating", "Repeat a reminder.",
            listOf(str("title"), str("start_iso"), str("every", required = true)), requiresConfirmation = true
        ),
        ToolSchema("delete_item", "Delete saved items.", listOf(str("kind"), str("query", required = false)), requiresConfirmation = true),
        ToolSchema(EDIT_EVENT, "Change one calendar event.", listOf(str("id"), str("begin", required = false), str("end", required = false)), requiresConfirmation = true),
        ToolSchema(RUN_MACRO, "Run the user's own command.", listOf(str("name"), str("steps")), requiresConfirmation = true),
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
