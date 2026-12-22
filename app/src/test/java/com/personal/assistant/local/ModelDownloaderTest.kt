package com.personal.assistant.local

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

/** Runs the real downloader against a local HTTP server that can cut the connection or ignore Range. */
class ModelDownloaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val data = ByteArray(700_000) { (it * 131 + 7).toByte() }
    private lateinit var server: HttpServer
    private val requests = AtomicInteger()
    private val ranges = java.util.Collections.synchronizedList(ArrayList<String?>())

    /** Number of bytes after which the next response is cut (consumed once); -1 = never. */
    @Volatile private var cutAfter = -1
    @Volatile private var honorRange = true
    @Volatile private var status = 200

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/m.gguf") { ex -> serve(ex) }
        server.start()
    }

    @After fun stop() = server.stop(0)

    private fun url() = "http://127.0.0.1:${server.address.port}/m.gguf"

    private fun serve(ex: HttpExchange) {
        requests.incrementAndGet()
        val range = ex.requestHeaders.getFirst("Range")
        ranges.add(range)
        if (status != 200) {
            ex.sendResponseHeaders(status, -1); ex.close(); return
        }
        var from = 0
        var code = 200
        if (range != null && honorRange) {
            from = range.removePrefix("bytes=").substringBefore('-').toInt()
            if (from >= data.size) { ex.sendResponseHeaders(416, -1); ex.close(); return }
            code = 206
            ex.responseHeaders.add("Content-Range", "bytes $from-${data.size - 1}/${data.size}")
        }
        val len = data.size - from
        ex.sendResponseHeaders(code, len.toLong())
        val cut = cutAfter
        cutAfter = -1
        ex.responseBody.use { out ->
            if (cut in 0 until len) {
                out.write(data, from, cut); out.flush()
                ex.close() // the client sees a premature end of the body
            } else out.write(data, from, len)
        }
    }

    private fun downloader() = ModelDownloader(connectTimeoutMs = 2000, readTimeoutMs = 2000, maxAttempts = 4, backoffMs = { 0 }, spaceMarginBytes = 0)

    private fun run(part: java.io.File, cancel: () -> Boolean = { false }, progress: (Long, Long) -> Unit = { _, _ -> }) =
        downloader().download(url(), part, data.size.toLong(), cancel, progress)

    @Test fun downloadsTheWholeFile() {
        val part = tmp.newFile("m.gguf.part").also { it.delete() }
        var last = 0L
        assertEquals(DownloadResult.Done, run(part, progress = { d, _ -> last = d }))
        assertArrayEquals(data, part.readBytes())
        assertEquals(data.size.toLong(), last)
        assertEquals(1, requests.get())
    }

    @Test fun resumesAfterTheConnectionIsCut() {
        val part = tmp.newFile("m.gguf.part").also { it.delete() }
        cutAfter = 250_000
        assertEquals(DownloadResult.Done, run(part))
        assertArrayEquals(data, part.readBytes())
        assertEquals(2, requests.get())
        assertTrue("second request must ask for the rest: $ranges", ranges[1]!!.startsWith("bytes=") && ranges[1] != "bytes=0-")
    }

    @Test fun continuesFromAnExistingPartFile() {
        val part = tmp.newFile("m.gguf.part")
        part.writeBytes(data.copyOf(300_000))
        assertEquals(DownloadResult.Done, run(part))
        assertArrayEquals(data, part.readBytes())
        assertEquals("bytes=300000-", ranges[0])
    }

    @Test fun serverThatIgnoresRangeRestartsFromZero() {
        val part = tmp.newFile("m.gguf.part")
        part.writeBytes(data.copyOf(100_000))
        honorRange = false
        assertEquals(DownloadResult.Done, run(part))
        assertArrayEquals(data, part.readBytes())
    }

    @Test fun oversizedPartFileIsDiscarded() {
        val part = tmp.newFile("m.gguf.part")
        part.writeBytes(ByteArray(data.size + 10))
        assertEquals(DownloadResult.Done, run(part))
        assertArrayEquals(data, part.readBytes())
    }

    @Test fun alreadyCompletePartFileNeedsNoRequest() {
        val part = tmp.newFile("m.gguf.part")
        part.writeBytes(data)
        assertEquals(DownloadResult.Done, run(part))
        assertEquals(0, requests.get())
    }

    @Test fun wrongExpectedSizeIsReportedNotSilentlyAccepted() {
        val part = tmp.newFile("m.gguf.part").also { it.delete() }
        val r = downloader().download(url(), part, data.size + 5L, { false }, { _, _ -> })
        assertTrue(r.toString(), r is DownloadResult.Failed && r.kind == DownloadError.BAD_SIZE)
    }

    @Test fun httpErrorIsAFailureNotARetryLoop() {
        status = 404
        val part = tmp.newFile("m.gguf.part").also { it.delete() }
        val r = run(part)
        assertTrue(r.toString(), r is DownloadResult.Failed && r.kind == DownloadError.HTTP)
        assertEquals(1, requests.get())
    }

    @Test fun serverErrorIsRetriedThenFails() {
        status = 503
        val part = tmp.newFile("m.gguf.part").also { it.delete() }
        val r = run(part)
        assertTrue(r.toString(), r is DownloadResult.Failed && r.kind == DownloadError.NETWORK)
        assertEquals(4, requests.get())
    }

    @Test fun cancelStopsAndKeepsThePartialFile() {
        val part = tmp.newFile("m.gguf.part").also { it.delete() }
        var seen = 0
        val r = run(part, cancel = { seen++ > 2 })
        assertEquals(DownloadResult.Cancelled, r)
        assertTrue(part.length() < data.size)
    }

    @Test fun unreachableServerFailsAfterTheAttempts() {
        val dead = ModelDownloader(connectTimeoutMs = 500, readTimeoutMs = 500, maxAttempts = 2, backoffMs = { 0 }, spaceMarginBytes = 0)
        val part = tmp.newFile("m.gguf.part").also { it.delete() }
        val r = dead.download("http://127.0.0.1:1/m.gguf", part, 10, { false }, { _, _ -> })
        assertTrue(r.toString(), r is DownloadResult.Failed && r.kind == DownloadError.NETWORK)
    }
}
