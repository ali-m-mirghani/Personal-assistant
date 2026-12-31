package com.personal.assistant.ai

import com.personal.assistant.local.EngineJob
import com.personal.assistant.local.EngineOutcome
import com.personal.assistant.local.ModelSpec
import com.personal.assistant.local.Resolution
import com.personal.assistant.local.TextEngine
import com.personal.assistant.local.Tier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class LocalBackendTest {
    private fun spec(format: String = "json_gbnf", nCtx: Int = 2048) = ModelSpec(
        Tier.M, "Qwen3 0.6B", "tools_chat", format, "m.gguf", "https://h/m.gguf", 100, "a".repeat(64), "Apache-2.0", nCtx,
        "<think>\n\n</think>\n\n"
    )

    private class FakeEngine(
        var resolution: Resolution,
        private val outcomes: ArrayDeque<EngineOutcome>,
        var maxNew: Int = 200,
    ) : TextEngine {
        val jobs = mutableListOf<EngineJob>()
        override fun resolve() = resolution
        override fun maxNewTokens() = maxNew
        override suspend fun generate(spec: ModelSpec, job: EngineJob): EngineOutcome {
            jobs.add(job)
            return outcomes.removeFirstOrNull() ?: EngineOutcome.Text("""{"reply": "default"}""", null)
        }
    }

    private fun engine(vararg o: EngineOutcome, resolution: Resolution = Resolution.Ready(spec())) =
        FakeEngine(resolution, ArrayDeque(o.toList()))

    private val clock = { ZonedDateTime.parse("2026-12-20T10:00:00+02:00") }
    private fun text(s: String) = EngineOutcome.Text(s, null)
    private fun request(vararg turns: LlmMessage) = LlmRequest("ignored", turns.toList(), ToolSchemas.all)
    private fun user(s: String) = LlmMessage(Role.USER, s)

    @Test fun toolJsonBecomesAToolCall() = runBlocking {
        val e = engine(text("""{"tool": "set_timer", "args": {"seconds": 5400}}"""))
        val r = LocalBackend(e, clock).complete(request(user("ذكّرني بعد ساعة ونصف")))
        assertEquals(StopReason.TOOL_CALL, r.stopReason)
        assertEquals(ToolCall("set_timer", mapOf("seconds" to 5400L)), r.toolCalls.single())
    }

    @Test fun replyJsonBecomesText() = runBlocking {
        val r = LocalBackend(engine(text("""{"reply": "طوكيو."}"""))).complete(request(user("ما عاصمة اليابان؟")))
        assertEquals("طوكيو.", r.text)
        assertTrue(r.toolCalls.isEmpty())
    }

    @Test fun unreadableOutputIsAnEmptyAnswerSoAgentClientRetries() = runBlocking {
        val r = LocalBackend(engine(text("oops"))).complete(request(user("x")))
        assertNull(r.text)
        assertEquals(StopReason.END, r.stopReason)
    }

    @Test fun missingModelReportsTheIssue() = runBlocking {
        for (issue in ModelIssue.entries) {
            val e = engine(resolution = Resolution.Unavailable(issue))
            val r = LocalBackend(e).complete(request(user("x")))
            assertEquals(StopReason.NO_MODEL, r.stopReason)
            assertEquals(issue, r.issue)
            assertTrue(e.jobs.isEmpty()) // nothing was generated
        }
    }

    @Test fun engineSaysUnavailableAfterResolveLowMemoryDuringLoad() = runBlocking {
        val e = engine(EngineOutcome.Unavailable(ModelIssue.LOW_MEMORY))
        val r = LocalBackend(e).complete(request(user("x")))
        assertEquals(StopReason.NO_MODEL, r.stopReason)
        assertEquals(ModelIssue.LOW_MEMORY, r.issue)
    }

    @Test fun engineFailureAndExceptionsBecomeErrorNotACrash() = runBlocking {
        assertEquals(StopReason.ERROR, LocalBackend(engine(EngineOutcome.Failed("boom"))).complete(request(user("x"))).stopReason)
        val throwing = object : TextEngine {
            override fun resolve() = Resolution.Ready(spec())
            override fun maxNewTokens() = 200
            override suspend fun generate(spec: ModelSpec, job: EngineJob): EngineOutcome = throw IllegalStateException("native")
        }
        assertEquals(StopReason.ERROR, LocalBackend(throwing).complete(request(user("x"))).stopReason)
    }

    @Test fun cancellationIsNotSwallowed() {
        val cancelling = object : TextEngine {
            override fun resolve() = Resolution.Ready(spec())
            override fun maxNewTokens() = 200
            override suspend fun generate(spec: ModelSpec, job: EngineJob): EngineOutcome = throw CancellationException("stop")
        }
        try {
            runBlocking { LocalBackend(cancelling).complete(request(user("x"))) }
            throw AssertionError("cancellation must propagate")
        } catch (e: CancellationException) {
            // expected
        }
    }

    @Test fun unsupportedFormatOrEmptyRequestIsAnError() = runBlocking {
        val fg = engine(resolution = Resolution.Ready(spec(format = "needle")))
        assertEquals(StopReason.ERROR, LocalBackend(fg).complete(request(user("x"))).stopReason)
        assertEquals(StopReason.ERROR, LocalBackend(engine()).complete(request()).stopReason)
    }

    @Test fun jobCarriesThePhase7PromptTheGrammarAndThePrefix() = runBlocking {
        val e = engine(text("""{"reply": "ok"}"""))
        LocalBackend(e, clock).complete(request(user("open the door")))
        val job = e.jobs.single()
        assertEquals("system", job.messages.first().first)
        assertEquals(LocalPrompts.clockLast(LocalPrompts.systemJsonGbnf(ToolSchemas.all, clock())), job.messages.first().second)
        assertEquals("user" to "open the door", job.messages.last())
        assertEquals(GrammarBuilder.build(ToolSchemas.all), job.grammar)
        assertEquals("<think>\n\n</think>\n\n", job.assistantPrefix)
        assertEquals(200, job.maxTokens)
    }

    @Test fun powerSaverShortensTheReply() = runBlocking {
        val e = engine(text("""{"reply": "ok"}""")).also { it.maxNew = 96 }
        LocalBackend(e).complete(request(user("hello")))
        assertEquals(96, e.jobs.single().maxTokens)
    }

    @Test fun smallContextSendsNoHistory() = runBlocking {
        val e = engine(text("""{"reply": "ok"}"""), resolution = Resolution.Ready(spec(nCtx = 1024)))
        LocalBackend(e).complete(request(user("old"), LlmMessage(Role.ASSISTANT, "reply"), user("now")))
        assertEquals(listOf("system", "user"), e.jobs.single().messages.map { it.first })
    }

    @Test fun historyIsSentWhenTheContextAllows() = runBlocking {
        val e = engine(text("""{"reply": "ok"}"""))
        LocalBackend(e).complete(request(user("old"), LlmMessage(Role.ASSISTANT, "reply"), user("now")))
        assertEquals(listOf("system", "user", "assistant", "user"), e.jobs.single().messages.map { it.first })
    }

    @Test fun smallTalkSendsAShortPromptWithoutTools() = runBlocking {
        for (words in listOf("hi", "Hello!", "مرحباً", "السلام عليكم", "لماذا السماء زرقاء؟")) {
            val e = engine(text("""{"reply": "ok"}"""))
            assertEquals("ok", LocalBackend(e, clock).complete(request(user(words))).text)
            val job = e.jobs.single()
            assertEquals(GrammarBuilder.build(emptyList()), job.grammar)
            assertTrue(words, job.messages.first().second.length < 400)
        }
    }

    @Test fun anythingThatMayBeACommandKeepsTheTools() {
        for (words in listOf("hi, set an alarm", "مرحبا اتصل بمنى", "why don't you call mom", "لماذا لا تفتح الكاميرا", "open chrome")) {
            assertTrue(words, !SmallTalk.matches(words))
        }
    }

    @Test fun theClockLineComesAfterEverythingThatStaysTheSame() {
        val full = LocalPrompts.systemJsonGbnf(ToolSchemas.all, clock())
        val moved = LocalPrompts.clockLast(full)
        assertEquals(full.lines().sorted(), moved.lines().sorted())
        val tail = moved.lines().takeLast(2)
        assertTrue(tail[0].startsWith("- Current time: "))
        assertEquals("/no_think", tail[1])
        assertEquals("x", LocalPrompts.clockLast("x"))
    }

    // ---------------------------------------------------------------- through AgentClient

    private fun agent(e: TextEngine) = AgentClient(NoRuleRouter, LocalBackend(e, clock))

    @Test fun agentFillsTheMissingLabelOfAModelTimer() = runBlocking {
        val e = engine(text("""{"tool": "set_timer", "args": {"seconds": 5400}}"""))
        val r = agent(e).handle("ذكّرني بعد ساعة ونصف")
        assertTrue(r.toString(), r is AgentResult.ToolProposal && r.source == Source.MODEL)
        assertEquals("مؤقت", (r as AgentResult.ToolProposal).call.args["label"])
    }

    @Test fun agentRetriesOnceAfterGarbageThenGivesUp() = runBlocking {
        val e = engine(text("garbage"), text("more garbage"))
        assertEquals(AgentResult.NotUnderstood, agent(e).handle("x"))
        assertEquals(2, e.jobs.size)
        assertTrue(e.jobs[1].messages.last().second.isNotBlank())
    }

    @Test fun agentRecoversWhenTheSecondAnswerIsValid() = runBlocking {
        val e = engine(text("garbage"), text("""{"tool": "open_app", "args": {"app_name": "chrome"}}"""))
        val r = agent(e).handle("open chrome please")
        assertTrue(r.toString(), r is AgentResult.ToolProposal && r.call.name == "open_app")
    }

    @Test fun agentSurfacesWhyTheModelIsUnavailable() = runBlocking {
        assertEquals(AgentResult.NoModel, agent(engine(resolution = Resolution.Unavailable(ModelIssue.NOT_DOWNLOADED))).handle("x"))
        assertEquals(
            AgentResult.ModelUnavailable(ModelIssue.LOW_MEMORY),
            agent(engine(resolution = Resolution.Unavailable(ModelIssue.LOW_MEMORY))).handle("x")
        )
    }

    @Test fun agentKeepsRuleAnswersWithoutTouchingTheModel() = runBlocking {
        val e = engine()
        val r = AgentClient(DefaultRuleRouter, LocalBackend(e, clock)).handle("منبه الساعة 6")
        assertTrue(r.toString(), r is AgentResult.ToolProposal && r.source == Source.RULE)
        assertTrue(e.jobs.isEmpty())
    }

    private fun fgEngine(vararg o: EngineOutcome) = engine(*o, resolution = Resolution.Ready(spec(format = "functiongemma")))

    @Test fun commandModelReadsARawPromptAndMakesTheCall() = runBlocking {
        val e = fgEngine(text("<start_function_call>call:make_call{recipient_query:<escape>Mom<escape>}<end_function_call><start_function_response>"))
        val r = LocalBackend(e, clock).complete(request(user("call mom")))
        assertEquals("make_call", r.toolCalls.single().name)
        assertEquals("Mom", r.toolCalls.single().args["recipient_query"])
        assertEquals(listOf(FunctionGemmaPrompt.RAW), e.jobs.single().messages.map { it.first })
        assertEquals("", e.jobs.single().grammar)
    }

    @Test fun commandModelIsNotAskedAboutWhatIsNotACommand() = runBlocking {
        val e = fgEngine()
        assertEquals(LocalBackend.NOT_A_COMMAND, LocalBackend(e, clock).complete(request(user("can fish sleep"))).text)
        assertEquals(LocalBackend.ARABIC_ONLY_RULES, LocalBackend(e, clock).complete(request(user("ما هو المطر"))).text)
        assertTrue(e.jobs.isEmpty())
    }

    @Test fun commandModelsTextAnswerIsNotShownAsIs() = runBlocking {
        val e = fgEngine(text("No phone action is needed."))
        assertEquals(LocalBackend.NOT_A_COMMAND, LocalBackend(e, clock).complete(request(user("set the mood"))).text)
    }

    @Test fun inventedMessageIsNotOffered() = runBlocking {
        val e = fgEngine(text("<start_function_call>call:send_whatsapp_message{message_body:<escape>the user<escape>,recipient_query:<escape>user<escape>}<end_function_call>"))
        assertEquals(LocalBackend.NOT_A_COMMAND, LocalBackend(e, clock).complete(request(user("send it"))).text)
    }

    @Test fun rejectedCallIsNotAskedForAgain() = runBlocking {
        val e = fgEngine()
        val r = LocalBackend(e, clock).complete(request(user("send it"), user("Tool error: missing recipient_query")))
        assertEquals(LocalBackend.NOT_A_COMMAND, r.text)
        assertTrue(e.jobs.isEmpty())
    }
}
