package com.personal.assistant.learning

import com.personal.assistant.data.SafeFile
import java.io.File

/**
 * The last crashes of the app (idea 31). Only types and places in the code are written: an exception's message
 * may quote what the user typed, so it is never kept.
 */
class CrashLog(directory: File) {
    private val file = File(directory, "crash.txt")

    fun record(error: Throwable, version: String, device: String, time: String) {
        val out = StringBuilder("== $time | Anvo $version | $device\n")
        var cause: Throwable? = error
        var depth = 0
        while (cause != null && depth++ < 4) {
            out.append(cause.javaClass.name).append('\n')
            cause.stackTrace.take(12).forEach { out.append("  at ${it.className}.${it.methodName}:${it.lineNumber}\n") }
            cause = cause.cause
        }
        runCatching {
            val old = report().split(Regex("(?m)^(?=== )")).filter { it.isNotBlank() }.takeLast(KEPT - 1)
            SafeFile.write(file, old.joinToString("") + out)
        }
    }

    fun report(): String = runCatching { if (file.exists()) file.readText(Charsets.UTF_8) else "" }.getOrDefault("")

    private companion object {
        const val KEPT = 5
    }
}
