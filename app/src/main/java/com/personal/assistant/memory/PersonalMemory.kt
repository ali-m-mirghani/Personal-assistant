package com.personal.assistant.memory

import com.personal.assistant.data.SafeFile
import com.personal.assistant.lang.TextNormalizer
import java.io.File
import java.io.IOException

/** What the user asked Anvo to remember: "mom" means a contact name. Stays in the app's private storage. */
class PersonalMemory(private val file: File, private val maxEntries: Int = 50) {
    data class Fact(val alias: String, val name: String)

    fun all(): List<Fact> = try {
        if (!file.exists()) emptyList() else file.readLines(Charsets.UTF_8).mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size == 2) Fact(parts[0], parts[1]) else null
        }
    } catch (e: IOException) {
        emptyList()
    }

    /** False when it could not be written. */
    fun remember(alias: String, name: String): Boolean =
        save((all().filter { key(it.alias) != key(alias) } + Fact(alias, name)).takeLast(maxEntries))

    /** The name saved under exactly this word, which is what [forget] would delete. */
    fun nameOf(alias: String): String? = all().firstOrNull { key(it.alias) == key(alias) }?.name

    fun forget(alias: String): Boolean {
        val facts = all()
        val kept = facts.filter { key(it.alias) != key(alias) }
        return kept.size < facts.size && save(kept)
    }

    /** The contact name behind [query], also written as "بأمي", "لأمي" or "my mom"; null if unknown. */
    fun resolve(query: String): String? {
        val wanted = key(query)
        if (wanted.isEmpty()) return null
        val facts = all()
        fun find(k: String) = facts.firstOrNull { key(it.alias) == k }?.name
        return find(wanted)
            ?: if (wanted.length > 2 && (wanted[0] == 'ب' || wanted[0] == 'ل')) find(wanted.substring(1)) else null
    }

    private fun key(s: String): String = TextNormalizer.normalize(s).removePrefix("my ")

    private fun save(facts: List<Fact>): Boolean = try {
        SafeFile.write(file, facts.joinToString("") { "${it.alias}\t${it.name}\n" })
        true
    } catch (e: IOException) {
        false
    }
}
