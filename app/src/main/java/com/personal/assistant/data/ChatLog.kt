package com.personal.assistant.data

import java.io.File
import java.io.IOException

/**
 * Optional conversation log in the app's private storage, one message per line. Bounded by count and size;
 * the oldest messages are dropped. Every failure is ignored: losing the log must never break the chat.
 */
class ChatLog(
    private val file: File,
    private val maxEntries: Int = 200,
    private val maxBytes: Int = 64 * 1024,
) {
    data class Entry(val fromUser: Boolean, val text: String)

    fun load(): List<Entry> = synchronized(LOCK) {
        try {
            if (!file.exists()) emptyList() else file.readLines(Charsets.UTF_8).mapNotNull(::decode)
        } catch (e: IOException) {
            emptyList()
        }
    }

    fun append(fromUser: Boolean, text: String) {
        if (text.isBlank()) return
        synchronized(LOCK) {
            val lines = load().map(::encode) + encode(Entry(fromUser, text))
            var bytes = 0
            val kept = lines.takeLast(maxEntries).asReversed()
                .takeWhile { bytes += it.toByteArray(Charsets.UTF_8).size + 1; bytes <= maxBytes }
                .asReversed()
            try {
                file.writeText(kept.joinToString("") { it + "\n" }, Charsets.UTF_8)
            } catch (e: IOException) {
                // ignored, see above
            }
        }
    }

    fun clear() {
        synchronized(LOCK) { file.delete() }
    }

    private fun encode(e: Entry): String =
        (if (e.fromUser) "U" else "A") + "\t" + e.text.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "")

    private fun decode(line: String): Entry? {
        if (line.length < 2 || line[1] != '\t') return null
        val text = Regex("""\\(.)""").replace(line.substring(2)) { if (it.groupValues[1] == "n") "\n" else it.groupValues[1] }
        return Entry(line[0] == 'U', text)
    }

    private companion object {
        /** Shared: the launcher and the assistant activities each hold their own instance. */
        val LOCK = Any()
    }
}
