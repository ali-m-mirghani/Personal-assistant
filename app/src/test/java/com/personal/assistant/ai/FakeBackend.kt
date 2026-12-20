package com.personal.assistant.ai

class FakeBackend(vararg responses: LlmResponse) : LLMBackend {
    private val queue = ArrayDeque(responses.toList())
    val requests = mutableListOf<LlmRequest>()
    var failWith: Exception? = null

    override suspend fun complete(request: LlmRequest): LlmResponse {
        requests.add(request)
        val failure = failWith
        if (failure != null) throw failure
        return queue.removeFirstOrNull() ?: LlmResponse(text = "default")
    }
}
