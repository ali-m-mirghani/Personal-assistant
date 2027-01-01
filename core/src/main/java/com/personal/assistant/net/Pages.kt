package com.personal.assistant.net

/** Visible text of a web page, without a HTML library. */
object Pages {
    private val hidden = Regex("<(script|style|noscript|svg|head)[\\s>].*?</\\1>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val tags = Regex("<[^>]+>")

    fun text(html: String): String = html.replace(hidden, " ").replace(tags, " ")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&amp;", "&").replace(Regex("\\s+"), " ").trim()

    /** What a watch compares: the whole text, or what follows [word] (a price, say). Null: the word is gone. */
    fun watched(html: String, word: String): String? {
        val text = text(html)
        if (word.isEmpty()) return text
        val at = text.indexOf(word, ignoreCase = true)
        return if (at < 0) null else text.substring(at, minOf(text.length, at + word.length + 80))
    }
}
