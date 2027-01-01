package com.personal.assistant.files

import com.personal.assistant.data.SafeFile
import java.io.File

/** The two switches of idea 17 and the chosen folders, in filesDir. Both switches start off. */
class FileAccess(filesDir: File) {
    data class Folder(val uri: String, val name: String)
    data class State(val folders: Boolean = false, val all: Boolean = false, val chosen: List<Folder> = emptyList())

    private val file = File(filesDir, NAME)

    fun load(): State = if (file.isFile) decode(file.readText()) else State()

    fun save(state: State) = SafeFile.write(file, encode(state).toByteArray())

    companion object {
        const val NAME = "file_access.txt"

        fun encode(s: State): String = buildString {
            appendLine("folders=${s.folders}")
            appendLine("all=${s.all}")
            s.chosen.forEach { appendLine("dir=${it.uri}\t${it.name.replace('\t', ' ').replace('\n', ' ')}") }
        }

        fun decode(text: String): State {
            val lines = text.lines()
            fun on(key: String) = "$key=true" in lines
            return State(on("folders"), on("all"), lines.filter { it.startsWith("dir=") && '\t' in it }.map {
                Folder(it.substring(4, it.indexOf('\t')), it.substring(it.indexOf('\t') + 1))
            })
        }

        /** A restored backup never switches access on by itself; the folder names come back. */
        fun restored(bytes: ByteArray): ByteArray =
            encode(decode(bytes.toString(Charsets.UTF_8)).copy(folders = false, all = false)).toByteArray()
    }
}
