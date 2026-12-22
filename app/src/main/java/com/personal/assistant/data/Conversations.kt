package com.personal.assistant.data

import java.io.File
import java.io.IOException

/** Saved conversations in private storage: one [ChatLog] file each, and a note of the open one. */
class Conversations(
    private val dir: File,
    legacy: File? = null,
    private val maxChats: Int = 100,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Summary(val id: String, val title: String)

    private val pointer = File(dir, "current")
    var currentId: String
        private set

    init {
        dir.mkdirs()
        // The single history file of earlier versions becomes the first conversation.
        if (legacy != null && legacy.isFile && files().isEmpty()) legacy.renameTo(file(freshId()))
        val saved = runCatching { pointer.readText().trim() }.getOrNull()
        currentId = saved?.takeIf { it.toLongOrNull() != null }
            ?: files().maxByOrNull { it.lastModified() }?.nameWithoutExtension
            ?: freshId()
    }

    private fun file(id: String) = File(dir, "$id.chat")

    private fun files(): List<File> = dir.listFiles { f -> f.name.endsWith(".chat") }?.toList().orEmpty()

    private fun freshId(): String {
        var id = clock()
        while (file(id.toString()).exists() || (pointer.isFile && pointer.readText().trim() == id.toString())) id++
        return id.toString()
    }

    private fun remember() {
        try {
            pointer.writeText(currentId)
        } catch (e: IOException) {
            // losing the pointer only reopens another chat
        }
    }

    fun load(): List<ChatLog.Entry> = ChatLog(file(currentId)).load()

    fun append(fromUser: Boolean, text: String) {
        val isNew = !file(currentId).exists()
        ChatLog(file(currentId)).append(fromUser, text)
        if (isNew) {
            remember()
            files().sortedByDescending { it.lastModified() }.drop(maxChats)
                .filter { it.nameWithoutExtension != currentId }.forEach { it.delete() }
        }
    }

    /** Starts an empty conversation; the file appears with its first message. */
    fun startNew() {
        currentId = freshId()
        remember()
    }

    fun open(id: String) {
        if (!file(id).isFile) return
        currentId = id
        remember()
    }

    fun delete(id: String) {
        file(id).delete()
        if (id == currentId) startNew()
    }

    fun clearAll() {
        files().forEach { it.delete() }
        startNew()
    }

    /** Newest first; the title is the first thing the user said. */
    fun list(): List<Summary> = files().sortedByDescending { it.lastModified() }.mapNotNull { f ->
        val entries = ChatLog(f).load()
        val first = entries.firstOrNull { it.fromUser } ?: entries.firstOrNull() ?: return@mapNotNull null
        Summary(f.nameWithoutExtension, first.text.lineSequence().first().take(40))
    }
}
