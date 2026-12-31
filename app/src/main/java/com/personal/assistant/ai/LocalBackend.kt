package com.personal.assistant.ai

import com.personal.assistant.local.EngineJob
import com.personal.assistant.local.EngineOutcome
import com.personal.assistant.local.ModelSpec
import com.personal.assistant.local.Resolution
import com.personal.assistant.local.TextEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.ZonedDateTime

/**
 * LLMBackend for the on-device model (SPEC.md 14.1 and 14.2). It builds the local prompt and grammar from the
 * request's tools, asks the engine, and turns the JSON the model wrote into a tool call or a reply.
 *
 * It ignores [LlmRequest.system]: the local prompt is the phase-7 one (see [LocalPrompts]), generated from the
 * tools and the real clock. Output the model got wrong is not repaired here: an unreadable reply comes back as
 * an empty answer, AgentClient asks once more, and after the second failure the user sees "not understood".
 */
class LocalBackend(
    private val engine: TextEngine,
    private val clock: () -> ZonedDateTime = { ZonedDateTime.now() },
    private val profile: () -> Profile = { Profile() },
) : LLMBackend {

    private val partialText = MutableStateFlow("")

    /** The reply being written right now; empty when there is none. */
    val partial: StateFlow<String> get() = partialText

    override suspend fun complete(request: LlmRequest): LlmResponse = try {
        partialText.value = ""
        answer(request)
    } finally {
        partialText.value = ""
    }

    /** The instructions of the short chat path, read ahead of the first message (see LocalEngine.warmUp). */
    fun primer(assistantPrefix: String, format: String = ToolCallParsers.FORMAT_JSON_GBNF): EngineJob =
        if (format == ToolCallParsers.FORMAT_FUNCTIONGEMMA) {
            EngineJob(FunctionGemmaPrompt.messages(ToolSchemas.all, clock(), "hi"), "", "", 1)
        } else EngineJob(
            listOf("system" to LocalPrompts.clockLast(SmallTalk.system(profile())), "user" to "hi"),
            "", assistantPrefix, 1,
        )

    private suspend fun answer(request: LlmRequest): LlmResponse {
        val spec = when (val r = engine.resolve()) {
            is Resolution.Unavailable -> return LlmResponse(stopReason = StopReason.NO_MODEL, issue = r.issue)
            is Resolution.Ready -> r.spec
        }
        if (spec.format == ToolCallParsers.FORMAT_FUNCTIONGEMMA && request.messages.isNotEmpty()) {
            return commandOnly(spec, request)
        }
        if (spec.format != ToolCallParsers.FORMAT_JSON_GBNF || request.messages.isEmpty()) {
            return LlmResponse(stopReason = StopReason.ERROR)
        }
        val maxNew = engine.maxNewTokens()
        val now = clock()
        val personal = LocalPrompts.systemJsonGbnf(request.tools, now, profile())
        // The personal lines are dropped rather than cutting the user's message.
        val full = LocalPrompts.systemJsonGbnf(request.tools, now, profile(), request.context)
        // Small talk skips the tools: reading them takes far longer than the answer.
        val quick = request.tools.isNotEmpty() &&
            (SmallTalk.matches(request.messages.last().content) || !CommandHints.mayBeCommand(request.messages))
        val turns = if (quick) request.messages.takeLast(SmallTalk.TURNS) else request.messages
        // A request without tools (a question about a file) brings its own instructions and nothing else.
        // What is remembered about the user goes with chat too, when there is room for it.
        val chat = SmallTalk.system(profile(), request.context)
        val system = if (quick) {
            if (LocalPrompts.leavesRoom(chat, spec.nCtx, maxNew)) chat else SmallTalk.system(profile())
        }
        else if (request.tools.isEmpty()) request.system + "\nOutput exactly one JSON object: {\"reply\": <text>}.\n/no_think"
        else if (LocalPrompts.leavesRoom(full, spec.nCtx, maxNew)) full
        else if (LocalPrompts.leavesRoom(personal, spec.nCtx, maxNew)) personal
        else LocalPrompts.systemJsonGbnf(request.tools, now)
        val messages = LocalPrompts.chatMessages(
            LocalPrompts.clockLast(system), turns, spec.nCtx, maxNew, useHistory = spec.nCtx > 1024
        )
        val job = EngineJob(messages, GrammarBuilder.build(if (quick) emptyList() else request.tools), spec.assistantPrefix, maxNew) { raw ->
            PartialReply.of(raw)?.let { partialText.value = it }
        }

        val outcome = try {
            engine.generate(spec, job)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return LlmResponse(stopReason = StopReason.ERROR)
        }
        return when (outcome) {
            is EngineOutcome.Unavailable -> LlmResponse(stopReason = StopReason.NO_MODEL, issue = outcome.issue)
            is EngineOutcome.Failed -> LlmResponse(stopReason = StopReason.ERROR)
            is EngineOutcome.Text -> when (val p = ToolCallParsers.parse(spec.format, outcome.text, request.tools)) {
                is ParsedModelOutput.Call ->
                    LlmResponse(toolCalls = listOf(ToolCall(p.name, p.args)), stopReason = StopReason.TOOL_CALL)
                is ParsedModelOutput.Reply -> LlmResponse(text = p.text)
                is ParsedModelOutput.Invalid -> LlmResponse(text = RunawayReply.salvage(outcome.text))
            }
        }
    }

    /**
     * The command model (fine-tuned FunctionGemma): English commands only, no conversation. It is not asked
     * about anything that has no command word, which is where it made most of its wrong calls.
     */
    private suspend fun commandOnly(spec: ModelSpec, request: LlmRequest): LlmResponse {
        if (request.tools.isEmpty()) return LlmResponse(text = NO_QUESTIONS)
        // AgentClient's second try after a rejected call ends with its own error note. This model would only
        // write the same call again, so it is not asked twice.
        val last = request.messages.lastOrNull { it.role == Role.USER }?.content.orEmpty()
        if (last.startsWith("Tool error:")) return LlmResponse(text = NOT_A_COMMAND)
        val text = last
        if (text.count { it in '\u0600'..'\u06FF' } > text.count { it in 'a'..'z' || it in 'A'..'Z' }) {
            return LlmResponse(text = ARABIC_ONLY_RULES)
        }
        if (!CommandHints.any(text)) return LlmResponse(text = NOT_A_COMMAND)
        val job = EngineJob(
            FunctionGemmaPrompt.messages(request.tools, clock(), text), "", "",
            minOf(engine.maxNewTokens(), COMMAND_TOKENS),
        )
        val outcome = try {
            engine.generate(spec, job)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return LlmResponse(stopReason = StopReason.ERROR)
        }
        return when (outcome) {
            is EngineOutcome.Unavailable -> LlmResponse(stopReason = StopReason.NO_MODEL, issue = outcome.issue)
            is EngineOutcome.Failed -> LlmResponse(stopReason = StopReason.ERROR)
            is EngineOutcome.Text -> when (val p = ToolCallParsers.parse(spec.format, outcome.text, request.tools)) {
                is ParsedModelOutput.Call ->
                    if (saidByUser(p.args, text)) {
                        LlmResponse(toolCalls = listOf(ToolCall(p.name, p.args)), stopReason = StopReason.TOOL_CALL)
                    } else LlmResponse(text = NOT_A_COMMAND)
                else -> LlmResponse(text = NOT_A_COMMAND)
            }
        }
    }

    /** Names, messages and places must come from what the user wrote: the model sometimes invents them ("the user"). */
    private fun saidByUser(args: Map<String, Any?>, text: String): Boolean {
        val said = text.lowercase()
        return args.filterKeys { it in GROUNDED }.values.all { value ->
            val words = value.toString().lowercase().split(Regex("[^\\p{L}\\p{N}+]+")).filter { it.length >= 2 }
            words.isEmpty() || words.count { it in said } * 2 >= words.size
        }
    }

    companion object {
        private val GROUNDED = setOf("recipient_query", "phone_number", "message_body", "app_name", "destination", "query")
        private const val COMMAND_TOKENS = 128
        const val NOT_A_COMMAND = "I did not find a phone command in that. This model only carries out commands."
        const val NO_QUESTIONS = "I can look up general facts (\"what is ...\", \"who is ...\"). Switch questions mode off to give commands."
        const val ARABIC_ONLY_RULES = "لم أفهم هذا الأمر. النموذج الحالي للأوامر الإنجليزية فقط."
    }
}
