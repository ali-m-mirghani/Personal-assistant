package com.personal.assistant.ai

enum class Role { USER, ASSISTANT }

data class LlmMessage(val role: Role, val content: String)

data class ToolCall(val name: String, val args: Map<String, Any?>)

enum class StopReason { END, TOOL_CALL, NO_MODEL, ERROR }

/** Why no model answered. Shown to the user as a clear message while the rule router keeps working. */
enum class ModelIssue {
    NOT_DOWNLOADED, TIER_NO_MODEL, DISABLED, LOW_MEMORY, CPU_UNSUPPORTED, LOAD_FAILED, MODEL_CORRUPT, CRASHED
}

data class LlmRequest(
    val system: String,
    val messages: List<LlmMessage>,
    val tools: List<ToolSchema>,
    /** Memory and earlier turns. Only an on-device backend may use it. */
    val context: String = ""
)

data class LlmResponse(
    val text: String? = null,
    val toolCalls: List<ToolCall> = emptyList(),
    val stopReason: StopReason = StopReason.END,
    /** Set with [StopReason.NO_MODEL] by the local backend; null means the plain "no model downloaded" case. */
    val issue: ModelIssue? = null
)

/** The only door to any model. AgentClient never knows which engine sits behind it. */
interface LLMBackend {
    suspend fun complete(request: LlmRequest): LlmResponse
}
