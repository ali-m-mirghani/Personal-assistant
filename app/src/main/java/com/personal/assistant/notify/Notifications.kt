package com.personal.assistant.notify

import com.personal.assistant.actions.AppAliases
import com.personal.assistant.actions.AppMatcher
import com.personal.assistant.lang.TextNormalizer

data class NotificationItem(
    val app: String,
    val title: String,
    val text: String,
    val time: Long,
    /** Identifies the notification on the status bar; [canReply] when it offers a text reply. */
    val key: String = "",
    val canReply: Boolean = false
)

sealed interface NotificationCommand {
    data class Read(val app: String = "") : NotificationCommand
    object Summary : NotificationCommand
    object Clear : NotificationCommand
    data class Reply(val to: String, val text: String) : NotificationCommand
}

/** Android side of notification reading. Items are read on request only and never stored. */
interface NotificationSource {
    fun hasAccess(): Boolean
    /** Null while the system has not connected the listener yet. */
    fun current(): List<NotificationItem>?
    fun openAccessSettings()
    fun clear(): Boolean = false
    fun reply(key: String, text: String): Boolean = false
}

object NotificationRules {
    private val phrases = listOf(
        "اقرا الاشعارات", "اقرا اشعاراتي", "اعرض الاشعارات", "ماهي الاشعارات", "ما هي الاشعارات", "ايش الاشعارات",
        "read notifications", "read my notifications", "show notifications", "show my notifications",
        "what are my notifications"
    ).map { TextNormalizer.normalize(it) }.toSet()

    private fun set(vararg p: String) = p.map { TextNormalizer.normalize(it) }.toSet()
    private val summary = set("لخص الإشعارات", "لخص اشعاراتي", "ملخص الإشعارات", "summarize notifications", "summarize my notifications")
    private val clear = set("امسح الإشعارات", "امسح اشعاراتي", "احذف الإشعارات", "clear notifications", "clear my notifications")
    private val ofApp = listOf(
        Regex("^(?:اقرأ|اقرا|اعرض)\\s+(?:إشعارات|اشعارات)\\s+(.+)$"),
        Regex("^(?:read|show)\\s+(?:my\\s+)?(.+?)\\s+notifications$", RegexOption.IGNORE_CASE)
    )
    private val reply = Regex("^(?:رد على|رد علي|reply to)\\s+(.+?)\\s*(?::|\\s+تقول\\s|\\s+saying\\s)\\s*(.+)$", RegexOption.IGNORE_CASE)

    fun matches(text: String): Boolean = TextNormalizer.normalize(text) in phrases

    fun parse(text: String): NotificationCommand? {
        val t = text.trim()
        reply.matchEntire(t)?.let { return NotificationCommand.Reply(it.groupValues[1], it.groupValues[2]) }
        val plain = t.trimEnd('.', '!', '؟', '?')
        val key = TextNormalizer.normalize(plain)
        if (matches(plain)) return NotificationCommand.Read()
        if (key in summary) return NotificationCommand.Summary
        if (key in clear) return NotificationCommand.Clear
        for (p in ofApp) p.matchEntire(plain)?.let { return NotificationCommand.Read(it.groupValues[1]) }
        return null
    }
}

object NotificationFormatter {
    private const val MAX_ITEMS = 10
    private const val MAX_CHARS = 120

    /** One line per app with its count, the busiest first. */
    fun summary(items: List<NotificationItem>): List<String> = items
        .filter { it.title.isNotBlank() || it.text.isNotBlank() }
        .groupBy { it.app }
        .entries.sortedByDescending { it.value.size }
        .map { (app, list) -> "$app: ${list.size}" }

    /** Items of one app; the name may be written in Arabic or English. */
    fun ofApp(items: List<NotificationItem>, app: String): List<NotificationItem> {
        if (app.isBlank()) return items
        val wanted = AppMatcher.key(app)
        val names = AppAliases.table.firstOrNull { a -> a.names.any { AppMatcher.key(it) == wanted } }
            ?.names?.map { AppMatcher.key(it) }.orEmpty() + wanted
        return items.filter { item -> AppMatcher.key(item.app).let { k -> names.any { it.isNotEmpty() && k.contains(it) } } }
    }

    /** Newest first, without empty or repeated entries, each cut to a short line. */
    fun lines(items: List<NotificationItem>): List<String> = items
        .filter { it.title.isNotBlank() || it.text.isNotBlank() }
        .sortedByDescending { it.time }
        .map { item ->
            val content = listOf(item.title, item.text).filter { it.isNotBlank() }.joinToString(": ")
                .replace('\n', ' ')
            "${item.app} — " + if (content.length > MAX_CHARS) content.take(MAX_CHARS) + "…" else content
        }
        .distinct()
        .take(MAX_ITEMS)
}
