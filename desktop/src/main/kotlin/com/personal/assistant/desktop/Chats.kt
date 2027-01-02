package com.personal.assistant.desktop

import java.io.File

/** The conversations, one file each, newest first. */
object Chats {
    data class Entry(val file: File, val title: String)

    fun all(folder: File): List<Entry> = folder.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .sortedByDescending { it.lastModified() }
        .map { file -> Entry(file, title(ChatStore.load(file))) }

    fun title(lines: List<Line>): String =
        lines.firstOrNull { it.mine }?.text?.trim()?.lineSequence()?.firstOrNull()?.take(40) ?: tr("محادثة", "Chat")

    /** A file that does not exist yet: it is written with the first line. */
    fun fresh(folder: File, now: Long = System.currentTimeMillis()): File {
        var at = now
        while (File(folder, "$at.json").exists()) at++
        return File(folder, "$at.json")
    }

    /** The single conversation of earlier versions becomes the first of the list. */
    fun adopt(old: File, folder: File) {
        if (!old.isFile) return
        folder.mkdirs()
        old.renameTo(fresh(folder, old.lastModified()))
    }

    /** Question and answer pairs, oldest first, for the model to pick the talk up again. */
    fun turns(lines: List<Line>): List<Pair<String, String>> = lines.zipWithNext()
        .filter { (question, answer) -> question.mine && !answer.mine }
        .flatMap { (question, answer) -> listOf("user" to question.text, "assistant" to answer.text) }
        .takeLast(8)
}
