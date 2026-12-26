package com.personal.assistant.data

import com.personal.assistant.files.ChatFiles
import com.personal.assistant.files.Document
import java.io.File
import java.io.IOException

/** Saved conversations in private storage: one [ChatLog] file each, and a note of the open one. */
class Conversations(
    private val dir: File,
    legacy: File? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Summary(
        val id: String,
        val title: String,
        val time: Long = 0,
        val pinned: Boolean = false,
        val archived: Boolean = false,
        /** 0 for none, else an index into the colors of the list. */
        val color: Int = 0,
        /** An emoji, or empty. */
        val icon: String = "",
    )

    /** How a chat is shown; kept beside it in an .meta file that exists only when something differs. */
    data class Meta(val pinned: Boolean = false, val archived: Boolean = false, val color: Int = 0, val icon: String = "",
        /** Memory is off for this chat. */
        val noMemory: Boolean = false,
        /** The project of this chat (idea 22), or empty. */
        val project: String = "")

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

    private fun metaFile(id: String) = File(dir, "$id.meta")

    private fun treeFile(id: String) = File(dir, "$id.tree")

    private fun attachedFile(id: String) = File(dir, "$id.files")

    private val limitFile = File(dir, "limit")

    private fun remove(id: String) {
        listOf(file(id), titleFile(id), metaFile(id), treeFile(id), attachedFile(id)).plus(blobs(id)).forEach { SafeFile.delete(it) }
    }

    fun meta(id: String): Meta {
        val values = runCatching { metaFile(id).readLines() }.getOrNull().orEmpty()
            .mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        return Meta(
            values["pinned"] == "1", values["archived"] == "1",
            values["color"]?.toIntOrNull()?.coerceIn(0, COLORS) ?: 0, values["icon"].orEmpty().take(8),
            values["nomemory"] == "1",
            values["project"].orEmpty()
        )
    }

    /** Ignored for a conversation that does not exist. Does not change the order of the list. */
    fun setMeta(id: String, meta: Meta) {
        if (!file(id).isFile) return
        try {
            if (meta == Meta()) SafeFile.delete(metaFile(id))
            else SafeFile.write(
                metaFile(id),
                "pinned=${if (meta.pinned) 1 else 0}\narchived=${if (meta.archived) 1 else 0}\n" +
                    "color=${meta.color}\nicon=${meta.icon.replace("\n", "")}\n" +
                    (if (meta.noMemory) "nomemory=1\n" else "") +
                    (if (meta.project.isNotEmpty()) "project=${meta.project}\n" else "")
            )
        } catch (e: IOException) {
            // the chat stays as it was
        }
    }

    /**
     * How many conversations the user wants to keep at most. Nothing is ever deleted because of it: it only
     * drives the count and the warning. Kept among the chats so a backup carries it.
     */
    var limit: Int
        get() = runCatching { limitFile.readText().trim().toInt() }.getOrNull()?.takeIf { it in ChatLimit.OPTIONS }
            ?: ChatLimit.OPTIONS.first()
        set(value) {
            if (value !in ChatLimit.OPTIONS) return
            try {
                dir.mkdirs()
                SafeFile.write(limitFile, value.toString())
            } catch (e: IOException) {
                // the earlier limit stays
            }
        }

    /** Saved conversations that are not archived: what [limit] counts. Reads no messages. */
    fun activeCount(): Int = files().count { !meta(it.nameWithoutExtension).archived }

    /** All saved conversations, archived ones too. */
    fun totalCount(): Int = files().size

    fun exists(id: String): Boolean = id.toLongOrNull() != null && file(id).isFile

    fun entries(id: String): List<ChatLog.Entry> = ChatLog(file(id)).load()

    fun hasTitle(id: String): Boolean = titleFile(id).isFile

    /** Ignored when the conversation was deleted while the title was being written. */
    fun setTitle(id: String, title: String) {
        if (!file(id).isFile) return
        try {
            SafeFile.write(titleFile(id), title)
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
            SafeFile.write(pointer, currentId)
        } catch (e: IOException) {
            // losing the pointer only reopens another chat
        }
    }

    /** The project of the open chat while it has no message yet. */
    private var startProject = ""

    val currentProject: String get() = if (file(currentId).isFile) meta(currentId).project else startProject

    fun moveToProject(id: String, project: String) {
        if (id == currentId && !file(id).isFile) startProject = project
        else setMeta(id, meta(id).copy(project = project))
    }

    /** The chats of a deleted project stay; they only leave it. */
    fun leaveProject(project: String) {
        if (startProject == project) startProject = ""
        files().map { it.nameWithoutExtension }.filter { meta(it).project == project }
            .forEach { setMeta(it, meta(it).copy(project = "")) }
    }

    fun load(): List<ChatLog.Entry> = ChatLog(file(currentId)).load()

    fun append(fromUser: Boolean, text: String, model: Boolean = false) {
        val isNew = !file(currentId).exists()
        ChatLog(file(currentId)).append(fromUser, text, model)
        if (isNew) {
            remember()
            if (startProject.isNotEmpty()) setMeta(currentId, meta(currentId).copy(project = startProject))
            startProject = ""
        }
        // Writing in an archived chat brings it back.
        val meta = meta(currentId)
        if (meta.archived) setMeta(currentId, meta.copy(archived = false))
    }

    /** An answer for a chat that is not the open one. False when it was deleted meanwhile. */
    fun appendTo(id: String, text: String, model: Boolean): Boolean {
        if (!exists(id)) return false
        ChatLog(file(id)).append(false, text, model)
        return true
    }

    private fun blob(chat: String, file: String) = File(dir, "$chat.$file.blob")

    private fun blobs(chat: String) =
        dir.listFiles { f -> f.name.startsWith("$chat.") && f.name.endsWith(".blob") }?.toList().orEmpty()

    /** The original bytes of a file of the open conversation, or null. */
    fun original(file: String): File? = file.toLongOrNull()?.let { blob(currentId, file).takeIf(File::isFile) }

    fun setOriginal(file: String, bytes: ByteArray) {
        if (file.toLongOrNull() == null) return
        try {
            SafeFile.write(blob(currentId, file), bytes)
        } catch (e: IOException) {
            // the preview falls back to the text
        }
    }

    /** The files of the open conversation (idea 16). */
    fun attached(id: String = currentId): List<Document> =
        runCatching { ChatFiles.decode(attachedFile(id).readBytes()) }.getOrDefault(emptyList())

    fun setFiles(documents: List<Document>) {
        try {
            val kept = ChatFiles.fitting(documents)
            if (kept.isEmpty()) SafeFile.delete(attachedFile(currentId))
            else SafeFile.write(attachedFile(currentId), ChatFiles.encode(kept))
            val names = kept.map { blob(currentId, it.id).name }.toSet()
            blobs(currentId).filter { it.name !in names }.forEach { SafeFile.delete(it) }
        } catch (e: IOException) {
            // the files stay on screen only
        }
    }

    /** (current, total) version of each message of the open conversation. */
    fun versions(): List<Pair<Int, Int>> {
        val shown = load()
        if (!treeFile(currentId).isFile) return shown.map { 1 to 1 }
        return ChatTree(treeFile(currentId)).versions(shown)
    }

    /** Drops message [index] and what follows from view, keeping them as an older version. */
    fun cut(index: Int): Boolean = changeTree { tree, shown -> tree.cut(shown, index) }

    fun switchVersion(index: Int, step: Int): Boolean = changeTree { tree, shown -> tree.switch(shown, index, step) }

    private fun changeTree(change: (ChatTree, List<ChatLog.Entry>) -> Boolean): Boolean {
        if (!file(currentId).isFile) return false
        val tree = ChatTree(treeFile(currentId))
        // The tree is saved first: if that fails, the chat is left as it was.
        if (!change(tree, load()) || !tree.save()) return false
        ChatLog(file(currentId)).write(tree.entries())
        return true
    }

    /** Starts an empty conversation; the file appears with its first message. */
    fun startNew(project: String = "") {
        startProject = project
        currentId = freshId()
        remember()
    }

    fun open(id: String) {
        if (!file(id).isFile) return
        startProject = ""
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
        startProject = ""
        currentId = runCatching { pointer.readText().trim() }.getOrNull()?.takeIf { it.toLongOrNull() != null }
            ?: files().maxByOrNull { it.lastModified() }?.nameWithoutExtension
            ?: freshId()
    }

    /** Ignores letter case and the usual Arabic spelling differences. */
    private fun fold(text: String) = text.lowercase()
        .replace(Regex("[\u064B-\u0652\u0640]"), "")
        .replace(Regex("[أإآ]"), "ا").replace('ة', 'ه').replace('ى', 'ي')

    /** The first thing the user said, else the first message. Stops reading there. */
    private fun firstMessage(f: File): String? {
        var fallback: String? = null
        try {
            f.bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val entry = ChatLog.decode(line) ?: continue
                    if (entry.fromUser) return entry.text
                    if (fallback == null) fallback = entry.text
                }
            }
        } catch (e: IOException) {
            return null
        }
        return fallback
    }

    /**
     * Pinned first, then newest first. [query] filters by title and message text; without one, only the
     * beginning of a chat that has no saved title is read. [archived] null lists both kinds.
     */
    fun list(query: String = "", archived: Boolean? = false): List<Summary> {
        val wanted = fold(query.trim())
        return files().map { it to it.lastModified() }
            .sortedWith(compareByDescending<Pair<File, Long>> { it.second }.thenByDescending { it.first.name })
            .mapNotNull { (f, time) ->
                val id = f.nameWithoutExtension
                val meta = meta(id)
                if (archived != null && meta.archived != archived) return@mapNotNull null
                val saved = runCatching { titleFile(id).readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
                val title = saved ?: firstMessage(f)?.lineSequence()?.first()?.take(40) ?: return@mapNotNull null
                if (wanted.isNotEmpty() && !fold(title).contains(wanted) &&
                    ChatLog(f).load().none { fold(it.text).contains(wanted) }
                ) return@mapNotNull null
                Summary(id, title, time, meta.pinned, meta.archived, meta.color, meta.icon)
            }
            .sortedByDescending { it.pinned } // stable: newest first within each part
    }

    companion object {
        /** Number of colors a chat can have, besides none. */
        const val COLORS = 6
    }
}
