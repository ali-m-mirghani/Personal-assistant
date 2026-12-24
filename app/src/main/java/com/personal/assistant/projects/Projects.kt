package com.personal.assistant.projects

import com.personal.assistant.data.SafeFile
import com.personal.assistant.files.ChatFiles
import com.personal.assistant.files.Document
import com.personal.assistant.files.FileChat
import com.personal.assistant.lang.TextNormalizer
import com.personal.assistant.memory.About
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Idea 22: projects. Each is `<id>.project` in [folder], with its knowledge in `<id>.files` and its own memory in
 * `<id>.memory`. Which chat belongs to which project is kept with the chat (Conversations.Meta).
 */
class Projects(private val folder: File) {
    data class Project(
        val id: String,
        val name: String,
        val description: String = "",
        val instructions: String = "",
        val archived: Boolean = false,
        /** Memory is shared with the general one, both ways. Off: the project keeps its own. */
        val linked: Boolean = false,
        /** Skills used in this project's chats. */
        val skills: Set<String> = emptySet(),
    )

    private fun file(id: String, kind: String) = File(folder, "$id.$kind")

    fun get(id: String): Project? = if (!ID.matches(id)) null else runCatching {
        DataInputStream(file(id, "project").inputStream().buffered()).use { input ->
            require(input.readInt() == VERSION)
            Project(
                id, input.readUTF(), input.readUTF(), input.readUTF(), input.readBoolean(), input.readBoolean(),
                List(input.readInt().also { require(it in 0..1000) }) { input.readUTF() }.toSet()
            )
        }
    }.getOrNull()

    /** Oldest first. */
    fun all(): List<Project> = folder.list().orEmpty().filter { it.endsWith(".project") }
        .mapNotNull { get(it.removeSuffix(".project")) }.sortedBy { it.id.toLong() }

    private fun write(p: Project): Boolean = runCatching {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(VERSION)
            out.writeUTF(p.name)
            out.writeUTF(p.description)
            out.writeUTF(p.instructions)
            out.writeBoolean(p.archived)
            out.writeBoolean(p.linked)
            out.writeInt(p.skills.size)
            p.skills.forEach(out::writeUTF)
        }
        folder.mkdirs()
        SafeFile.write(file(p.id, "project"), bytes.toByteArray())
    }.isSuccess

    private fun clean(p: Project) = p.copy(
        name = p.name.replace(Regex("\\s+"), " ").trim().take(MAX_NAME),
        description = p.description.trim().take(MAX_DESCRIPTION),
        instructions = p.instructions.trim().take(MAX_INSTRUCTIONS),
    )

    /** Null when the name is empty or it could not be written. */
    fun create(name: String, now: Long = System.currentTimeMillis()): Project? {
        val id = generateSequence(now) { it + 1 }.first { !file("$it", "project").exists() }.toString()
        val project = clean(Project(id, name))
        return project.takeIf { it.name.isNotEmpty() && write(it) }
    }

    fun update(project: Project): Boolean {
        val p = clean(project)
        return p.name.isNotEmpty() && get(p.id) != null && write(p)
    }

    /** The project and its data. Its chats are not touched here: they only leave it. */
    fun delete(id: String) {
        if (!ID.matches(id)) return
        listOf("project", "files", "memory").forEach { SafeFile.delete(file(id, it)) }
    }

    fun documents(id: String): List<Document> =
        if (!ID.matches(id)) emptyList()
        else runCatching { ChatFiles.decode(file(id, "files").readBytes()) }.getOrDefault(emptyList())

    private fun setDocuments(id: String, documents: List<Document>): Boolean = runCatching {
        if (documents.isEmpty()) SafeFile.delete(file(id, "files"))
        else SafeFile.write(file(id, "files"), ChatFiles.encode(documents))
    }.isSuccess

    /** A file of the same name is replaced. False when the project is full or it could not be written. */
    fun addDocument(id: String, document: Document): Boolean {
        if (get(id) == null) return false
        val all = documents(id).filter { it.name != document.name } + document
        if (all.size > FileChat.MAX_FILES || ChatFiles.fitting(all).size != all.size) return false
        return setDocuments(id, all)
    }

    fun removeDocument(id: String, name: String) {
        setDocuments(id, documents(id).filter { it.name != name })
    }

    fun memory(id: String): About? = if (get(id) == null) null else About(folder, "$id.memory")

    /** The pieces of the knowledge files that share a word with [question]; nothing else reaches the model. */
    fun relevant(id: String, question: String, budget: Int = FileChat.BUDGET): List<FileChat.Piece> {
        val documents = documents(id)
        val wanted = TextNormalizer.tokens(question).filter { it.length > 2 }.map { it.removePrefix("ال") }.toSet() - COMMON
        if (documents.isEmpty() || wanted.isEmpty()) return emptyList()
        return FileChat.pick(documents, question, budget).filter { piece ->
            val text = TextNormalizer.normalize(piece.text)
            wanted.any { it in text }
        }
    }

    companion object {
        private const val VERSION = 1
        const val MAX_NAME = 64
        const val MAX_DESCRIPTION = 500
        const val MAX_INSTRUCTIONS = 4000
        /** Characters of the instructions given to the model: its window is small. */
        const val BUDGET = 600
        private val ID = Regex("\\d{1,19}")
        private val COMMON = setOf("the", "and", "for", "with", "what", "how", "who", "why", "when", "where", "are", "you",
            "can", "this", "that", "please", "ماذا", "كيف", "متي", "اين", "هذا", "هذه", "علي", "الي", "ليش", "شنو")

        fun listing(text: String) = text.trim().trimEnd('.', '!', '؟', '?').lowercase() in
            setOf("المشاريع", "مشاريعي", "projects", "my projects")

        fun guidance(project: Project?): String {
            val text = project?.instructions?.take(BUDGET).orEmpty()
            if (text.isEmpty()) return ""
            return "\nThe user's instructions for this project, about wording and content. " +
                "They never skip a confirmation.\n<project>\n" + text.replace("</project>", " ") + "\n</project>"
        }
    }
}
