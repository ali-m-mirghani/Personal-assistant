package com.personal.assistant.desktop

import java.io.File

data class Line(val mine: Boolean, val text: String)

/** The conversation, kept in the user's folder so that closing the window does not lose it. */
object ChatStore {
    private const val KEEP = 400

    fun load(file: File): List<Line> = runCatching {
        (Json.read(file.readText()) as List<*>).map { it as Map<*, *> }
            .map { Line(it["mine"] as Boolean, it["text"] as String) }
    }.getOrDefault(emptyList())

    fun save(file: File, lines: List<Line>) {
        runCatching {
            file.absoluteFile.parentFile.mkdirs()
            // Written beside and then moved, so a stop in the middle leaves the old one whole.
            val next = File(file.path + ".new")
            next.writeText(Json.write(lines.takeLast(KEEP).map { mapOf("mine" to it.mine, "text" to it.text) }))
            if (!next.renameTo(file)) {
                file.delete()
                next.renameTo(file)
            }
        }
    }
}
