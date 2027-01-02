package com.personal.assistant.desktop

import java.io.File

/**
 * Projects on the computer: a folder each, with its name, instructions and text files, and the names of the
 * chats that belong to it. Deleting a project leaves its chats.
 */
class ProjectStore(private val folder: File) {
    /** [linked]: memory is shared with the general one, both ways. [skills]: the ones its chats may use. */
    data class Project(val id: String, val name: String, val instructions: String, val linked: Boolean, val skills: Set<String>)

    private fun dir(id: String) = File(folder, id)

    private fun text(file: File) = runCatching { file.readText() }.getOrDefault("")

    fun get(id: String): Project? {
        if (!ID.matches(id)) return null
        val name = text(File(dir(id), "name.txt")).trim()
        if (name.isEmpty()) return null
        return Project(
            id, name, text(File(dir(id), "instructions.txt")), File(dir(id), "linked.txt").isFile,
            text(File(dir(id), "skills.txt")).lines().filter { it.isNotEmpty() }.toSet(),
        )
    }

    fun all(): List<Project> = folder.list().orEmpty().mapNotNull { get(it) }.sortedBy { it.id.toLong() }

    /** Null when the name is empty or it could not be written. */
    fun create(name: String, now: Long = System.currentTimeMillis()): Project? {
        val clean = name.replace(Regex("\\s+"), " ").trim().take(64)
        if (clean.isEmpty()) return null
        val id = generateSequence(now) { it + 1 }.first { !dir("$it").exists() }.toString()
        runCatching { dir(id).mkdirs(); File(dir(id), "name.txt").writeText(clean) }
        return get(id)
    }

    fun instruct(id: String, instructions: String): Boolean = get(id) != null &&
        runCatching { File(dir(id), "instructions.txt").writeText(instructions.take(4000)) }.isSuccess

    fun link(id: String, on: Boolean) {
        if (get(id) == null) return
        runCatching { File(dir(id), "linked.txt").let { if (on) it.writeText("") else it.delete() } }
    }

    fun allow(id: String, skill: String, on: Boolean) {
        val now = get(id)?.skills ?: return
        runCatching { File(dir(id), "skills.txt").writeText((if (on) now + skill else now - skill).joinToString("\n")) }
    }

    /** Where the project keeps its own memory. */
    fun memory(id: String) = File(dir(id), "memory.tsv")

    fun files(id: String): List<File> =
        if (get(id) == null) emptyList() else File(dir(id), "files").listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }

    /** A copy of the file; one of the same name is replaced. False when the project is full. */
    fun add(id: String, from: File): Boolean {
        if (get(id) == null || files(id).count { it.name != from.name } >= MAX_FILES) return false
        return runCatching { from.copyTo(File(dir(id), "files/${from.name}"), overwrite = true) }.isSuccess
    }

    fun remove(id: String, name: String) {
        files(id).firstOrNull { it.name == name }?.delete()
    }

    private fun chats(id: String) = text(File(dir(id), "chats.txt")).lines().filter { it.isNotEmpty() }

    fun join(id: String, chat: File) {
        if (get(id) == null || chat.name in chats(id)) return
        runCatching { File(dir(id), "chats.txt").appendText(chat.name + "\n") }
    }

    fun of(chat: File): Project? = all().firstOrNull { chat.name in chats(it.id) }

    fun delete(id: String) {
        if (get(id) != null) dir(id).deleteRecursively()
    }

    companion object {
        private val ID = Regex("\\d{1,19}")
        const val MAX_FILES = 10

        /** What the model is given of the instructions: its window is small. */
        fun guidance(project: Project?): String {
            val text = project?.instructions?.trim()?.take(600).orEmpty()
            if (text.isEmpty()) return ""
            return "\nThe user's instructions for this project, about wording and content. " +
                "They never skip a confirmation.\n<project>\n" + text.replace("</project>", " ") + "\n</project>"
        }
    }
}
