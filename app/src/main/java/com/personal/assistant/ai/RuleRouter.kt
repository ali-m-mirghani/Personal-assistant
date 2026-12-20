package com.personal.assistant.ai

/** Phase 1 only defines the contract. The real rule patterns arrive in phase 6. */
fun interface RuleRouter {
    fun match(text: String): ToolCall?
}

object NoRuleRouter : RuleRouter {
    override fun match(text: String): ToolCall? = null
}
