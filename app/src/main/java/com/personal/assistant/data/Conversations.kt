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

    private fun titleFile(id: String) = File(dir, "$id.title")

    private fun remove(id: String) {
        file(id).delete()
        titleFile(id).delete()
    }

    fun entries(id: String): List<ChatLog.Entry> = ChatLog(file(id)).load()

    fun hasTitle(id: String): Boolean = titleFile(id).isFile

    /** Ignored when the conversation was deleted while the title was being written. */
    fun setTitle(id: String, title: String) {
        if (!file(id).isFile) return
        try {
            titleFile(id).writeText(title)
        } catch (e: IOException) {
            // the first message stays as the title
        }
    }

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
                .filter { it.nameWithoutExtension != currentId }.forEach { remove(it.nameWithoutExtension) }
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
        remove(id)
        if (id == currentId) startNew()
    }

    fun clearAll() {
        files().forEach { remove(it.nameWithoutExtension) }
        startNew()
    }

    /** Re-reads which conversation is open, after a restore. */
    fun reload() {
        dir.mkdirs()
        currentId = runCatching { pointer.readText().trim() }.getOrNull()?.takeIf { it.toLongOrNull() != null }
            ?: files().maxByOrNull { it.lastModified() }?.nameWithoutExtension
            ?: freshId()
    }

    /** Ignores letter case and the usual Arabic spelling differences. */
    private fun fold(text: String) = text.lowercase()
        .replace(Regex("[\u064B-\u0652\u0640]"), "")
        .replace(Regex("[أإآ]"), "ا").replace('ة', 'ه').replace('ى', 'ي')

    /** Newest first; the title is the saved one, else the first thing the user said. [query] filters. */
    fun list(query: String = ""): List<Summary> = files().sortedByDescending { it.lastModified() }.mapNotNull { f ->
        val entries = ChatLog(f).load()
        val first = entries.firstOrNull { it.fromUser } ?: entries.firstOrNull() ?: return@mapNotNull null
        val id = f.nameWithoutExtension
        val saved = runCatching { titleFile(id).readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        val title = saved ?: first.text.lineSequence().first().take(40)
        val wanted = fold(query.trim())
        if (wanted.isNotEmpty() && !fold(title).contains(wanted) && entries.none { fold(it.text).contains(wanted) }) {
            return@mapNotNull null
        }
        Summary(id, title)
    }
}
