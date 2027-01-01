package com.personal.assistant.contacts

import com.personal.assistant.data.SafeFile
import com.personal.assistant.memory.PersonalMemory
import java.io.File
import java.io.IOException

/**
 * What Anvo learned about who is meant: the contact chosen "always" for a name (idea 1), and how often each
 * number was confirmed, to order look-alike names (idea 2). Numbers are international digits. Stays on the phone.
 */
class People(directory: File) {
    private val choices = PersonalMemory(File(directory, "people.txt"), 200)
    private val counts = File(directory, "frequent.txt")

    fun choose(query: String, number: String) = choices.remember(query, number)

    /** The number chosen for [query], also written "بأمي" or "لأمي". */
    fun chosen(query: String): String? = choices.resolve(query)

    fun forget(query: String): Boolean = choices.forget(query)

    fun all(): List<PersonalMemory.Fact> = choices.all()

    private fun read(): Map<String, Int> = try {
        if (!counts.exists()) emptyMap() else counts.readLines(Charsets.UTF_8).mapNotNull { line ->
            val p = line.split('\t')
            p.getOrNull(1)?.toIntOrNull()?.let { p[0] to it }
        }.toMap()
    } catch (e: IOException) {
        emptyMap()
    }

    fun used(number: String) {
        val all = read().toMutableMap()
        all[number] = (all[number] ?: 0) + 1
        try {
            SafeFile.write(counts,
                all.entries.sortedByDescending { it.value }.take(200).joinToString("") { "${it.key}\t${it.value}\n" }
            )
        } catch (e: IOException) {
            // only the order of a list depends on it
        }
    }

    /** The most used first; equals keep their order. Never picks anyone by itself. */
    fun <T> order(options: List<T>, number: (T) -> String): List<T> {
        val c = read()
        return options.sortedByDescending { c[number(it)] ?: 0 }
    }
}
