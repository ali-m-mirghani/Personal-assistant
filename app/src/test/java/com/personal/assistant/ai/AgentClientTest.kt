package com.personal.assistant.ai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentClientTest {
    private fun goodAlarm() =
        ToolCall("set_alarm", mapOf("hour" to 7, "minute" to 0, "label" to "wake"))

    private fun badAlarm() =
        ToolCall("set_alarm", mapOf("hour" to 99, "minute" to 0, "label" to "wake"))

    private fun client(backend: LLMBackend, rules: RuleRouter = NoRuleRouter) =
        AgentClient(rules, backend)

    @Test fun textReplyIsReturned() = runBlocking {
        val backend = FakeBackend(LlmResponse(text = " hello "))
        assertEquals(AgentResult.Reply("hello"), client(backend).handle("hi"))
        assertEquals(1, backend.requests.size)
    }

    @Test fun validToolCallBecomesProposal() = runBlocking {
        val backend = FakeBackend(LlmResponse(toolCalls = listOf(goodAlarm()), stopReason = StopReason.TOOL_CALL))
        val r = client(backend).handle("wake me at 7")
        assertTrue(r is AgentResult.ToolProposal && r.source == Source.MODEL && r.call.name == "set_alarm")
    }

    @Test fun invalidThenValidRetriesOnceWithErrorMessage() = runBlocking {
        val backend = FakeBackend(
            LlmResponse(toolCalls = listOf(badAlarm())),
            LlmResponse(toolCalls = listOf(goodAlarm()))
        )
        val r = client(backend).handle("wake me at 7")
        assertTrue(r is AgentResult.ToolProposal)
        assertEquals(2, backend.requests.size)
        assertTrue(backend.requests[1].messages.last().content.contains("invalid value for 'hour'"))
    }

    @Test fun invalidTwiceIsNotUnderstood() = runBlocking {
        val backend = FakeBackend(
            LlmResponse(toolCalls = listOf(badAlarm())),
            LlmResponse(toolCalls = listOf(badAlarm()))
        )
        assertEquals(AgentResult.NotUnderstood, client(backend).handle("x"))
        assertEquals(2, backend.requests.size)
    }

    @Test fun emptyOutputTwiceIsNotUnderstood() = runBlocking {
        val backend = FakeBackend(LlmResponse(text = ""), LlmResponse(text = null))
        assertEquals(AgentResult.NotUnderstood, client(backend).handle("x"))
    }

    @Test fun noModelBackendYieldsNoModel() = runBlocking {
        assertEquals(AgentResult.NoModel, client(NoModelBackend()).handle("anything"))
    }

    @Test fun backendErrorStopReason() = runBlocking {
        val backend = FakeBackend(LlmResponse(stopReason = StopReason.ERROR))
        assertEquals(AgentResult.BackendError, client(backend).handle("x"))
    }

    @Test fun backendExceptionIsCaught() = runBlocking {
        val backend = FakeBackend()
        backend.failWith = IllegalStateException("boom")
        assertEquals(AgentResult.BackendError, client(backend).handle("x"))
    }

    @Test fun ruleMatchSkipsBackend() = runBlocking {
        val backend = FakeBackend()
        val rules = RuleRouter { goodAlarm() }
        val r = client(backend, rules).handle("alarm")
        assertTrue(r is AgentResult.ToolProposal && r.source == Source.RULE)
        assertEquals(0, backend.requests.size)
    }

    @Test fun invalidRuleOutputIsNotUnderstood() = runBlocking {
        val backend = FakeBackend()
        val rules = RuleRouter { badAlarm() }
        assertEquals(AgentResult.NotUnderstood, client(backend, rules).handle("alarm"))
        assertEquals(0, backend.requests.size)
    }

    @Test fun historyIsSentBeforeNewMessage() = runBlocking {
        val backend = FakeBackend(LlmResponse(text = "ok"))
        val history = listOf(LlmMessage(Role.USER, "a"), LlmMessage(Role.ASSISTANT, "b"))
        client(backend).handle("c", history)
        assertEquals(listOf("a", "b", "c"), backend.requests[0].messages.map { it.content })
    }
}
