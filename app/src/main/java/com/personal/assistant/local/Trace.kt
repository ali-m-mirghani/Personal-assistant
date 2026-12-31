package com.personal.assistant.local

import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The debug log: logcat plus a small file on the phone, shown on the diagnostics screen. Never sent anywhere. */
object Trace {
    private const val MAX_BYTES = 200_000L
    private var file: File? = null

    /** Why the last "not enough memory" happened, with its time. */
    @Volatile var lastReason = ""
        private set

    /** Writes the chat itself to the log. Off unless asked for, and off again when the app restarts. */
    @Volatile var chat = false

    @Synchronized
    fun log(message: String) {
        runCatching { Log.w("Anvo", message) } // android.util.Log is a stub in JVM tests
        if (message.startsWith("wrote: ")) return // reply text is not kept
        runCatching {
            val f = file ?: return
            if (f.length() > MAX_BYTES) f.writeText(f.readText().takeLast((MAX_BYTES / 2).toInt()))
            f.appendText("${now()} $message\n")
        }
    }

    fun reason(text: String) {
        lastReason = "${now()} $text"
    }

    @Synchronized
    fun read(): String = runCatching { file?.readText() }.getOrNull().orEmpty()

    @Synchronized
    fun clear() {
        runCatching { file?.writeText("") }
    }

    /** Starts the file and records every time the main thread stops answering for two seconds. */
    @Synchronized
    fun start(dir: File) {
        if (file != null) return
        file = File(dir, "debug.log")
        log("---- app started ----")
        val main = Handler(Looper.getMainLooper())
        Thread({
            while (true) {
                val answered = CountDownLatch(1)
                main.post { answered.countDown() }
                if (!answered.await(2, TimeUnit.SECONDS)) {
                    val at = Looper.getMainLooper().thread.stackTrace.take(15).joinToString("\n  at ")
                    log("screen frozen for 2 s\n  at $at")
                    answered.await()
                    log("screen answers again")
                }
                Thread.sleep(1_000)
            }
        }, "anvo-watchdog").apply { isDaemon = true }.start()
    }

    private fun now() = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date())
}
