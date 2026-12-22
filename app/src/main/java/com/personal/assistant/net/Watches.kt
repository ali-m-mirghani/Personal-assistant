package com.personal.assistant.net

import com.personal.assistant.features.Lines
import java.io.File
import java.io.IOException

data class Watch(val url: String, val word: String, val seen: String)

/** Pages the user asked to be told about. Only a fingerprint of each page is kept. */
class Watches(directory: File) {
    private val file = Lines(File(directory, "watches.txt"), max = MAX)

    fun all(): List<Watch> = file.all().mapNotNull { line ->
        line.split('\t').takeIf { it.size == 3 }?.let { Watch(it[0], it[1], it[2]) }
    }

    fun add(url: String, word: String, seen: String): Boolean {
        val rest = all().filterNot { it.url == url }
        return rest.size < MAX && save(rest + Watch(url, word.replace('\t', ' '), seen))
    }

    fun clear() = save(emptyList())

    private fun save(items: List<Watch>) = file.save(items.map { "${it.url}\t${it.word}\t${it.seen}" })

    /** Blocking. Returns the watches whose content changed since the last check. */
    fun check(transport: Transport): List<Watch> {
        val changed = ArrayList<Watch>()
        val next = all().map { watch ->
            val now = try {
                fingerprint(transport.fetch(watch.url), watch.word)
            } catch (e: IOException) {
                return@map watch
            }
            if (now == watch.seen) watch else watch.copy(seen = now).also { changed.add(it) }
        }
        if (changed.isNotEmpty()) save(next)
        return changed
    }

    companion object {
        const val MAX = 10
        fun fingerprint(html: String, word: String): String =
            Pages.watched(html, word)?.let { "${it.length}:${it.hashCode()}" } ?: "gone"
    }
}
