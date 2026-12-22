package com.personal.assistant.local

import java.io.File
import java.io.IOException

/**
 * A marker file that exists while the native model is loading or generating. If it is still there in a new
 * process, the system killed the app during that work (usually out of memory). It is reported once.
 */
class CrashMarker(private val file: File) {
    @Volatile private var active = false

    fun <T> guard(block: () -> T): T {
        active = true
        try {
            file.createNewFile()
        } catch (e: IOException) {
            // without the marker the work still runs
        }
        try {
            return block()
        } finally {
            file.delete()
            active = false
        }
    }

    /** True once after a kill; false while this process is doing the work itself. */
    fun consumeCrash(): Boolean = !active && file.exists() && file.delete()
}
