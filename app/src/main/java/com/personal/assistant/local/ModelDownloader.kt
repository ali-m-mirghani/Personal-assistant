package com.personal.assistant.local

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class DownloadError { NO_SPACE, NETWORK, HTTP, BAD_SIZE }

sealed interface DownloadResult {
    /** The part file holds exactly the expected number of bytes. The caller still verifies the SHA-256. */
    object Done : DownloadResult
    object Cancelled : DownloadResult
    data class Failed(val kind: DownloadError, val detail: String) : DownloadResult
}

/**
 * Downloads one file with resume. This is the only network code in the app (SPEC.md phase 9 greps for it) and
 * it is used only by LocalModelManager, once, when the user asks for the model. It is plain JVM code so a unit
 * test can run it against a local server.
 *
 * The bytes go to [part]. An interrupted transfer (the phone leaves Wi-Fi, the server drops the connection)
 * is retried with `Range: bytes=<already there>-` up to [maxAttempts] times; a server that ignores Range
 * (answers 200) makes the file start again from zero.
 */
class ModelDownloader(
    private val connectTimeoutMs: Int = 20_000,
    private val readTimeoutMs: Int = 30_000,
    private val maxAttempts: Int = 4,
    private val backoffMs: (attempt: Int) -> Long = { it * 2_000L },
    private val spaceMarginBytes: Long = 50L * 1024 * 1024,
) {
    fun download(
        url: String,
        part: File,
        expectedBytes: Long,
        isCancelled: () -> Boolean,
        onProgress: (done: Long, total: Long) -> Unit,
    ): DownloadResult {
        part.parentFile?.mkdirs()
        var lastError = "no attempt was made"
        for (attempt in 1..maxAttempts) {
            if (isCancelled()) return DownloadResult.Cancelled
            var have = part.length()
            if (have > expectedBytes) {
                part.delete()
                have = 0
            }
            if (have == expectedBytes) return DownloadResult.Done
            val free = part.parentFile?.usableSpace ?: Long.MAX_VALUE
            if (free < expectedBytes - have + spaceMarginBytes) {
                return DownloadResult.Failed(DownloadError.NO_SPACE, "free=$free need=${expectedBytes - have + spaceMarginBytes}")
            }
            try {
                val r = transfer(url, part, have, expectedBytes, isCancelled, onProgress)
                if (r != null) return r
                if (part.length() == expectedBytes) return DownloadResult.Done
                lastError = "the transfer ended early at ${part.length()} of $expectedBytes bytes"
            } catch (e: IOException) {
                lastError = e.message ?: e.javaClass.simpleName
            }
            if (attempt < maxAttempts && !sleepUnlessCancelled(backoffMs(attempt), isCancelled)) return DownloadResult.Cancelled
        }
        return DownloadResult.Failed(DownloadError.NETWORK, lastError)
    }

    /** null means "the connection ended normally; check the length"; a result means "stop here". */
    private fun transfer(
        url: String,
        part: File,
        startAt: Long,
        expected: Long,
        isCancelled: () -> Boolean,
        onProgress: (Long, Long) -> Unit,
    ): DownloadResult? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Accept-Encoding", "identity") // a gzip layer would break the byte counts
            if (startAt > 0) conn.setRequestProperty("Range", "bytes=$startAt-")
            val code = conn.responseCode
            val append: Boolean
            when {
                code == 206 -> {
                    append = true
                    val total = contentRangeTotal(conn.getHeaderField("Content-Range"))
                    if (total != null && total != expected) {
                        return DownloadResult.Failed(DownloadError.BAD_SIZE, "server says $total bytes, expected $expected")
                    }
                }
                code == 200 -> {
                    append = false // the server ignored Range: start again from the first byte
                    val len = conn.contentLengthLong
                    if (len >= 0 && len != expected) {
                        return DownloadResult.Failed(DownloadError.BAD_SIZE, "server says $len bytes, expected $expected")
                    }
                }
                code == 416 -> {
                    part.delete()
                    throw IOException("the server refused the range; starting over")
                }
                code >= 500 -> throw IOException("HTTP $code")
                else -> return DownloadResult.Failed(DownloadError.HTTP, "HTTP $code")
            }
            var done = if (append) startAt else 0L
            var lastReport = 0L
            FileOutputStream(part, append).use { out ->
                conn.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) return DownloadResult.Cancelled
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done > expected) {
                            return DownloadResult.Failed(DownloadError.BAD_SIZE, "more than $expected bytes arrived")
                        }
                        val now = System.nanoTime()
                        if (now - lastReport > 200_000_000L) {
                            lastReport = now
                            onProgress(done, expected)
                        }
                    }
                }
            }
            onProgress(done, expected)
            return null
        } finally {
            conn.disconnect()
        }
    }

    private fun contentRangeTotal(header: String?): Long? =
        header?.substringAfterLast('/')?.trim()?.toLongOrNull()

    private fun sleepUnlessCancelled(ms: Long, isCancelled: () -> Boolean): Boolean {
        var left = ms
        while (left > 0) {
            if (isCancelled()) return false
            val step = minOf(left, 100L)
            try {
                Thread.sleep(step)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
            left -= step
        }
        return !isCancelled()
    }
}
