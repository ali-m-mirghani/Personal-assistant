package com.personal.assistant.local

import android.util.Log

/** Temporary (until the silent model is fixed): one line per step of the local model, read by the log screen. */
object Trace {
    fun log(message: String) {
        runCatching { Log.w("Anvo", message) } // android.util.Log is a stub in JVM tests
    }
}
