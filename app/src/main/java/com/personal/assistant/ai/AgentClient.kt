package com.personal.assistant.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class Source { RULE, MODEL }

sealed interface AgentResult {
    data class Reply(val text: String) : AgentResult
    data class ToolProposal(val call: ToolCall, val source: Source) : AgentResult
    object NoModel : AgentResult
    /** The model exists but cannot answer now (low memory, unsupported CPU, damaged file...). Rules still work. */
    data class ModelUnavailable(val issue: ModelIssue) : AgentResult
    object NotUnderstood : AgentResult
    object BackendError : AgentResult
}

/**
 * Flow: RuleRouter first, then LLMBackend, then ToolRouter validation.
 * At most [maxRounds] model calls per request (one retry with a short error message).
 */
class AgentClient(
    private val ruleRouter: RuleRouter,
    private val backend: LLMBackend,
    private val toolRouter: ToolRouter = ToolRouter(),
    private val systemPrompt: String = SystemPrompts.BASE,
    private val maxRounds: Int = 2
) {

    suspend fun handle(
        userText: String, history: List<LlmMessage> = emptyList(), context: String = "", useTools: Boolean = true,
    ): AgentResult {
        // Off the main thread: a rule may read the label of every installed app, which takes seconds.
        val ruleCall = withContext(Dispatchers.Default) { ruleRouter.match(userText) }
        if (ruleCall != null) {
            return when (val v = toolRouter.validate(ruleCall)) {
                is ToolValidation.Valid -> AgentResult.ToolProposal(v.call, Source.RULE)
                is ToolValidation.Invalid -> AgentResult.NotUnderstood
            }
        }

        val messages = ArrayList<LlmMessage>(history)
        messages.add(LlmMessage(Role.USER, userText))

        for (round in 1..maxRounds) {
            val response = try {
                backend.complete(LlmRequest(systemPrompt, ArrayList(messages), if (useTools) toolRouter.schemas else emptyList(), context))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return AgentResult.BackendError
            }

            when (response.stopReason) {
                StopReason.NO_MODEL -> {
                    val issue = response.issue
                    return if (issue == null || issue == ModelIssue.NOT_DOWNLOADED) AgentResult.NoModel
                    else AgentResult.ModelUnavailable(issue)
                }
                StopReason.ERROR -> return AgentResult.BackendError
                else -> Unit
            }

            val call = response.toolCalls.firstOrNull()?.let { ToolCallFixups.apply(it, userText) }
            val text = response.text?.trim()
            if (call != null) {
                when (val v = toolRouter.validate(call)) {
                    is ToolValidation.Valid -> return AgentResult.ToolProposal(v.call, Source.MODEL)
                    is ToolValidation.Invalid -> {
                        messages.add(LlmMessage(Role.ASSISTANT, "${call.name}(${call.args})"))
                        messages.add(LlmMessage(Role.USER, "Tool error: ${v.reason}. Reply with one valid tool call."))
                    }
                }
            } else if (!text.isNullOrEmpty()) {
                return AgentResult.Reply(text)
            } else {
                messages.add(LlmMessage(Role.USER, "Empty reply. Answer or call one tool."))
            }
        }
        return AgentResult.NotUnderstood
    }
}
