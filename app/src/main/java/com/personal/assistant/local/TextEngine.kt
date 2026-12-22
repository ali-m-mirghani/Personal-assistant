package com.personal.assistant.local

import com.personal.assistant.ai.ModelIssue

/** One generation request: the chat messages (role to text), the GBNF grammar and the assistant prefix. */
data class EngineJob(
    val messages: List<Pair<String, String>>,
    val grammar: String,
    val assistantPrefix: String,
    val maxTokens: Int,
    /** Receives everything generated so far, on the engine thread. */
    val onPartial: ((String) -> Unit)? = null,
)

sealed interface EngineOutcome {
    data class Text(val text: String, val stats: GenerationStats?) : EngineOutcome
    /** The model cannot answer now (memory, damaged file...). The rule router keeps working. */
    data class Unavailable(val issue: ModelIssue) : EngineOutcome
    data class Failed(val message: String) : EngineOutcome
}

sealed interface Resolution {
    data class Ready(val spec: ModelSpec) : Resolution
    data class Unavailable(val issue: ModelIssue) : Resolution
}

/**
 * What LocalBackend needs from the inference engine. The real implementation (LocalEngine) wraps llama.cpp;
 * tests use a fake, so the backend's logic runs in plain JVM tests.
 */
interface TextEngine {
    /** Which model would answer now, or why none can. Cheap: it loads nothing. */
    fun resolve(): Resolution

    /** The reply length limit now (shorter on power saver or a hot phone). */
    fun maxNewTokens(): Int

    /** Loads the model if needed (after the memory check), generates, and keeps the model for a while. */
    suspend fun generate(spec: ModelSpec, job: EngineJob): EngineOutcome
}
