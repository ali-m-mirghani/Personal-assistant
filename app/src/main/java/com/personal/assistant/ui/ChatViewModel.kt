package com.personal.assistant.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.assistant.ai.AgentClient
import com.personal.assistant.ai.AgentResult
import com.personal.assistant.ai.LlmMessage
import com.personal.assistant.ai.NoModelBackend
import com.personal.assistant.ai.NoRuleRouter
import com.personal.assistant.ai.Role
import kotlinx.coroutines.launch

class ChatViewModel : ViewModel() {
    private val agent = AgentClient(NoRuleRouter, NoModelBackend())
    private var nextId = 0L

    val messages = mutableStateListOf<ChatMessage>()
    var busy by mutableStateOf(false)
        private set

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || busy) return
        val history = messages.mapNotNull { m ->
            val plain = m.body as? MessageBody.Plain ?: return@mapNotNull null
            LlmMessage(if (m.fromUser) Role.USER else Role.ASSISTANT, plain.text)
        }.takeLast(6)
        messages.add(ChatMessage(nextId++, true, MessageBody.Plain(t)))
        busy = true
        viewModelScope.launch {
            val result = agent.handle(t, history)
            messages.add(ChatMessage(nextId++, false, result.toBody()))
            busy = false
        }
    }

    private fun AgentResult.toBody(): MessageBody = when (this) {
        is AgentResult.Reply -> MessageBody.Plain(text)
        is AgentResult.ToolProposal ->
            MessageBody.ToolProposed("${call.name}(${call.args.entries.joinToString { "${it.key}=${it.value}" }})")
        AgentResult.NoModel -> MessageBody.NoModel
        AgentResult.NotUnderstood -> MessageBody.NotUnderstood
        AgentResult.BackendError -> MessageBody.BackendError
    }
}
