package com.personal.assistant.ai

enum class Role { USER, ASSISTANT }

data class LlmMessage(val role: Role, val content: String)

data class ToolCall(val name: String, val args: Map<String, Any?>)

enum class StopReason { END, TOOL_CALL, NO_MODEL, ERROR }

data class LlmRequest(
    val system: String,
    val messages: List<LlmMessage>,
    val tools: List<ToolSchema>
)

data class LlmResponse(
    val text: String? = null,
    val toolCalls: List<ToolCall> = emptyList(),
    val stopReason: StopReason = StopReason.END
)

/** The only door to any model. AgentClient never knows which engine sits behind it. */
interface LLMBackend {
    suspend fun complete(request: LlmRequest): LlmResponse
}
