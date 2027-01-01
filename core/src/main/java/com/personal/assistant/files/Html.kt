package com.personal.assistant.files

/** The words of a page: scripts, styles and tags removed. Not a browser; good enough to search and quote. */
object Html {
    private val hidden = Regex("(?is)<(script|style|noscript|template)\\b.*?(</\\1\\s*>|$)|<!--.*?(-->|$)")
    private val breaks = Regex("(?i)<(br|/p|/div|/li|/tr|/h[1-6]|/title)\\b[^>]*>")
    private val tag = Regex("<[^>]*>")
    private val entity = Regex("&(#x?[0-9a-fA-F]{1,6}|amp|lt|gt|quot|apos|nbsp);")

    fun text(html: String): String {
        val plain = tag.replace(breaks.replace(hidden.replace(html, " "), "\n"), "")
        return entity.replace(plain) { m ->
            when (val e = m.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                else -> {
                    val code = if (e.startsWith("#x")) e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull()
                    code?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) } ?: m.value
                }
            }
        }.lines().map { it.replace(Regex("[ \t\u00A0]+"), " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }
}
