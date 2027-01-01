package com.personal.assistant.data

import java.io.File
import java.io.IOException

/**
 * Optional conversation log in the app's private storage, one message per line. Every message is kept
 * (idea 168): what the model is sent is bounded where it is sent, not here. The bounds are for callers that
 * want a short log. Every failure is ignored: losing the log must never break the chat.
 */
class ChatLog(
    private val file: File,
    private val maxEntries: Int = Int.MAX_VALUE,
    private val maxBytes: Int = Int.MAX_VALUE,
) {
    /** [model]: a reply of the model, which may be asked for again. */
    data class Entry(val fromUser: Boolean, val text: String, val model: Boolean = false)

    fun load(): List<Entry> = synchronized(LOCK) {
        try {
            if (!file.exists()) emptyList() else file.readLines(Charsets.UTF_8).mapNotNull(::decode)
        } catch (e: IOException) {
            emptyList()
        }
    }

    fun append(fromUser: Boolean, text: String, model: Boolean = false) {
        if (text.isBlank()) return
        synchronized(LOCK) {
            write(load() + Entry(fromUser, text, model))
        }
    }

    /** Puts [entries] in place of the log, within the same bounds. */
    fun write(entries: List<Entry>) {
        synchronized(LOCK) {
            val lines = entries.map(::encode)
            var bytes = 0
            val kept = lines.takeLast(maxEntries).asReversed()
                .takeWhile { bytes += it.toByteArray(Charsets.UTF_8).size + 1; bytes <= maxBytes }
                .asReversed()
            try {
                SafeFile.write(file, kept.joinToString("") { it + "\n" })
            } catch (e: IOException) {
                // ignored, see above
            }
        }
    }

    fun clear() {
        synchronized(LOCK) { SafeFile.delete(file) }
    }

    companion object {
        fun encode(e: Entry): String =
            (if (e.fromUser) "U" else if (e.model) "M" else "A") + "\t" +
                e.text.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "")

        /** One stored line, or null for a line that is not a message. */
        fun decode(line: String): Entry? {
            if (line.length < 2 || line[1] != '\t') return null
            val text = Regex("""\\(.)""").replace(line.substring(2)) { if (it.groupValues[1] == "n") "\n" else it.groupValues[1] }
            return Entry(line[0] == 'U', text, line[0] == 'M')
        }

        /** Shared: the launcher and the assistant activities each hold their own instance. */
        private val LOCK = Any()
    }
}
