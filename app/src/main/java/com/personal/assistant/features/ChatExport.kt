package com.personal.assistant.features

/** A conversation as plain text or Markdown (idea 47). */
object ChatExport {
    data class Entry(val fromUser: Boolean, val text: String)

    private val phone = Regex("\\+\\d[\\d \\-]{6,}\\d")
    private val notifications = Regex("\\n(?:الإشعارات|Notifications):\\n[\\s\\S]*$")

    /**
     * What may leave the app: no phone numbers, no notification counts of the morning summary, and amounts
     * hidden when the user hides them. Null when nothing is left.
     */
    fun clean(text: String, fromUser: Boolean, hideAmounts: Boolean): String? {
        var out = text
        if (!fromUser && (out.startsWith("صباح الخير. اليوم ") || out.startsWith("Good morning. Today is "))) {
            out = notifications.replace(out, "")
        }
        if (hideAmounts) out = Amounts.hide(out)
        out = phone.replace(out, "•••")
        return out.trim().ifEmpty { null }
    }

    fun speaker(entry: Entry, arabic: Boolean): String = if (!entry.fromUser) "Anvo" else if (arabic) "أنا" else "Me"

    fun title(arabic: Boolean, date: String): String = (if (arabic) "محادثة Anvo" else "Anvo conversation") + " — " + date

    fun text(entries: List<Entry>, arabic: Boolean, date: String): String =
        title(arabic, date) + "\n\n" + entries.joinToString("\n\n") { "${speaker(it, arabic)}:\n${it.text}" } + "\n"

    /** Two trailing spaces keep the line breaks inside a message. */
    fun markdown(entries: List<Entry>, arabic: Boolean, date: String): String =
        "# " + title(arabic, date) + "\n\n" + entries.joinToString("\n\n") {
            "**${speaker(it, arabic)}:**\n\n" + it.text.replace("\n", "  \n")
        } + "\n"
}
