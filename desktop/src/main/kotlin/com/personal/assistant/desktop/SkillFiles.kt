package com.personal.assistant.desktop

import com.personal.assistant.skills.Skills
import java.io.File

/** Reading a skill from the computer: a ZIP, .skill or SKILL.md, or a folder. Nothing in it is run. */
object SkillFiles {
    fun read(from: File): Skills.Read? = runCatching {
        if (from.isDirectory) return folder(from)
        if (from.extension.lowercase() !in setOf("zip", "skill", "md") || from.length() > Skills.MAX_BYTES) return null
        Skills.read(from.readBytes(), from.name)
    }.getOrNull()

    private fun folder(root: File): Skills.Read? {
        val inside = root.canonicalPath + File.separator
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        root.walkTopDown().maxDepth(6).filter { it.isFile }.forEach {
            // A link that leads out of the chosen folder is not part of the skill.
            if (!it.canonicalPath.startsWith(inside)) return@forEach
            total += it.length()
            require(files.size < Skills.MAX_FILES && total <= Skills.MAX_BYTES)
            files[it.relativeTo(root).invariantSeparatorsPath] = it.readBytes()
        }
        return Skills.fromFiles(files)
    }
}
