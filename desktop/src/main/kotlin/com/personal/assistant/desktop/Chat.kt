package com.personal.assistant.desktop

import java.io.File

/** [rich] marks a model's answer, the only text whose Markdown is drawn: file names keep their marks. */
data class Line(val mine: Boolean, val text: String, val rich: Boolean = false)

/** The conversation, kept in the user's folder so that closing the window does not lose it. */
object ChatStore {
    private const val KEEP = 400

    fun load(file: File): List<Line> = runCatching {
        (Json.read(file.readText()) as List<*>).map { it as Map<*, *> }
            .map { Line(it["mine"] as Boolean, it["text"] as String, it["rich"] == true) }
    }.getOrDefault(emptyList())

    fun save(file: File, lines: List<Line>) {
        runCatching {
            file.absoluteFile.parentFile.mkdirs()
            // Written beside and then moved, so a stop in the middle leaves the old one whole.
            val next = File(file.path + ".new")
            next.writeText(Json.write(lines.takeLast(KEEP).map {
                if (it.rich) mapOf("mine" to it.mine, "text" to it.text, "rich" to true)
                else mapOf("mine" to it.mine, "text" to it.text)
            }))
            if (!next.renameTo(file)) {
                file.delete()
                next.renameTo(file)
            }
        }
    }
}
