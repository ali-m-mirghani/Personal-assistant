package com.personal.assistant.local

import java.util.Locale

/** Speed measured once a second, and a remaining time from the last few seconds so it does not jump around. */
class DownloadMeter(startBytes: Long, startMs: Long) {
    private var bytes = startBytes
    private var time = startMs
    private val recent = ArrayDeque<Long>()

    /** Bytes per second since the previous sample. */
    fun sample(done: Long, nowMs: Long): Long {
        val speed = if (nowMs > time) (done - bytes).coerceAtLeast(0) * 1000 / (nowMs - time) else 0
        bytes = done
        time = nowMs
        recent.addLast(speed)
        if (recent.size > 5) recent.removeFirst()
        return speed
    }

    /** -1 while nothing is arriving. */
    fun etaSeconds(remaining: Long): Long {
        val average = if (recent.isEmpty()) 0L else recent.sum() / recent.size
        return if (average <= 0) -1 else (remaining + average - 1) / average
    }

    companion object {
        /** Megabytes with three decimals, so every kilobyte or so is visible. */
        fun megabytes(bytes: Long): String = String.format(Locale.US, "%.3f", bytes / 1_048_576.0)

        fun duration(seconds: Long): String = when {
            seconds < 0 -> "—"
            seconds >= 3600 -> String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
            else -> String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
        }
    }
}
