package com.personal.assistant.ai

/** Used when no model is downloaded or memory is insufficient. The UI shows the localized message. */
class NoModelBackend : LLMBackend {
    override suspend fun complete(request: LlmRequest): LlmResponse =
        LlmResponse(stopReason = StopReason.NO_MODEL)
}
