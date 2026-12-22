package com.personal.assistant.actions

import com.personal.assistant.ai.ToolCall

/**
 * "youtube" or "play Spotify" opens the app, only when the words are exactly an installed app's name or a
 * known alias of it. Anything else ("play despacito") is left to the model.
 */
object AppShortcut {
    private val playVerbs = setOf("play", "شغل", "شغلي")
    private const val MAX_WORDS = 4

    fun match(text: String, installed: () -> List<InstalledApp>): ToolCall? {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty() || words.size > MAX_WORDS) return null
        val apps by lazy(installed)
        fun exact(name: String): InstalledApp? {
            val key = AppMatcher.key(name)
            if (key.isEmpty()) return null
            val known = AppAliases.table.any { a -> a.names.any { AppMatcher.key(it) == key } }
            return if (known) AppMatcher.resolve(name, apps) else apps.firstOrNull { AppMatcher.key(it.label) == key }
        }
        val app = exact(words.joinToString(" "))
            ?: if (words.size > 1 && words[0].lowercase() in playVerbs) exact(words.drop(1).joinToString(" ")) else null
        return app?.let { ToolCall("open_app", mapOf("app_name" to it.label)) }
    }
}
