package com.personal.assistant.ai

import com.personal.assistant.data.ChatLog
import com.personal.assistant.local.EngineJob
import com.personal.assistant.local.EngineOutcome
import com.personal.assistant.local.Resolution
import com.personal.assistant.local.TextEngine

/** Asks the on-device model for a short conversation title. Null when no model is ready or the reply is unusable. */
class ChatTitler(private val engine: TextEngine) {
    suspend fun title(entries: List<ChatLog.Entry>): String? {
        if (entries.none { it.fromUser }) return null
        val spec = (engine.resolve() as? Resolution.Ready)?.spec ?: return null
        // The command model cannot write a title.
        if (spec.format == ToolCallParsers.FORMAT_FUNCTIONGEMMA) return null
        val talk = entries.take(4).joinToString("\n") { (if (it.fromUser) "User: " else "Assistant: ") + it.text.take(200) }
        val job = EngineJob(
            listOf(
                "system" to "Write a title of 2 to 5 words for the conversation, in the language the user wrote. " +
                    "Output only the title.",
                "user" to talk,
            ),
            grammar = "", assistantPrefix = spec.assistantPrefix, maxTokens = 24,
        )
        val outcome = engine.generate(spec, job) as? EngineOutcome.Text ?: return null
        return clean(outcome.text)
    }

    companion object {
        private val THINK = Regex("(?s)<think>.*?(</think>|$)")
        private val EDGES = charArrayOf(' ', '"', '\'', '“', '”', '«', '»', '*', '#', '.', '،', ':', '-')

        fun clean(raw: String): String? = raw.replace(THINK, "").trim().lineSequence().firstOrNull().orEmpty()
            .removePrefix("Title:").removePrefix("العنوان:").trim(*EDGES)
            .split(Regex("\\s+")).take(6).joinToString(" ").take(40).trim()
            .takeIf { it.isNotEmpty() }
    }
}
