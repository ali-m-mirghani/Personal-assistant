package com.personal.assistant.ai

import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * The prompt of the fine-tuned FunctionGemma model (format "functiongemma"): its own tool declarations, written
 * out here because the llama.cpp chat template call cannot carry tools. It must stay the text the model was
 * trained on; FunctionGemmaPromptTest compares it with the prompt llama-server built from the model's template.
 */
object FunctionGemmaPrompt {
    /** The role that tells the native engine to read the text as it is, without a chat template. */
    const val RAW = "raw"

    /** The tools the model was trained on, in the order it saw them. */
    private val TRAINED = listOf(
        "send_whatsapp_message", "make_call", "set_alarm", "set_timer", "open_app", "open_settings_panel",
        "navigate_to", "create_calendar_event", "lookup_contact", "schedule_task", "read_notifications", "remember_fact",
    )

    fun messages(tools: List<ToolSchema>, now: ZonedDateTime, text: String) = listOf(RAW to prompt(tools, now, text))

    fun prompt(tools: List<ToolSchema>, now: ZonedDateTime, text: String): String {
        // Training always showed ten o'clock. A fixed hour also keeps the prompt the same all day, so what the
        // engine has already read of it is used again.
        val day = now.truncatedTo(ChronoUnit.DAYS).withHour(10)
        val declarations = TRAINED.mapNotNull { name -> tools.firstOrNull { it.name == name } }.joinToString("") { declaration(it) }
        // Chat-template marks in the user's words would end their turn.
        val user = text.replace("<", " <").replace(Regex("<(?=[a-z_]+>|start_|end_|escape)"), "").trim()
        return "<start_of_turn>developer\n" + LocalPrompts.rules(day) + declarations + "<end_of_turn>\n" +
            "<start_of_turn>user\n" + user + "<end_of_turn>\n<start_of_turn>model\n"
    }

    private fun quoted(s: String) = "<escape>$s<escape>"

    private fun declaration(t: ToolSchema): String {
        val properties = t.params.sortedBy { it.name }.joinToString(",") { p ->
            val type = when (p.type) {
                ParamType.STRING -> "STRING"
                ParamType.INT -> "INTEGER"
                ParamType.BOOLEAN -> "BOOLEAN"
                ParamType.INT_LIST -> "ARRAY"
            }
            val extra = when {
                p.type == ParamType.INT_LIST -> "items:{type:${quoted("INTEGER")}},"
                !p.allowed.isNullOrEmpty() -> "enum:[" + p.allowed.orEmpty().joinToString(",") { quoted(it) } + "],"
                else -> ""
            }
            "${p.name}:{description:${quoted("")},$extra" + "type:${quoted(type)}}"
        }
        val required = t.params.filter { it.required }.joinToString(",") { quoted(it.name) }
        val requiredPart = if (required.isEmpty()) "" else "required:[$required],"
        return "<start_function_declaration>declaration:${t.name}{description:${quoted(t.description)}," +
            "parameters:{properties:{$properties},${requiredPart}type:${quoted("OBJECT")}}}<end_function_declaration>"
    }
}
