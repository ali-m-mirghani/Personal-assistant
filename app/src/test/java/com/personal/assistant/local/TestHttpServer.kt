package com.personal.assistant.local

import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Minimal one-request-per-connection HTTP server for tests. Android unit tests compile against
 * android.jar, which has no com.sun.net.httpserver; this mirrors the few calls the tests use.
 */
class HttpServer private constructor(private val socket: ServerSocket) {
    val address: InetSocketAddress get() = InetSocketAddress("127.0.0.1", socket.localPort)
    private var handler: (HttpExchange) -> Unit = {}

    fun createContext(@Suppress("UNUSED_PARAMETER") path: String, h: (HttpExchange) -> Unit) {
        handler = h
    }

    fun start() {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (e: Exception) { break }
                // A client that goes away mid-response (cancel) is expected.
                try { HttpExchange(client).use(handler) } catch (e: Exception) { }
            }
        }
    }

    fun stop(@Suppress("UNUSED_PARAMETER") delay: Int) = socket.close()

    companion object {
        fun create(address: InetSocketAddress, backlog: Int): HttpServer =
            HttpServer(ServerSocket(address.port, backlog, address.address))
    }
}

class Headers {
    private val map = LinkedHashMap<String, String>()
    fun add(name: String, value: String) { map[name] = value }
    fun getFirst(name: String): String? = map.entries.firstOrNull { it.key.equals(name, true) }?.value
    fun lines(): String = map.entries.joinToString("") { "${it.key}: ${it.value}\r\n" }
}

class HttpExchange(private val client: Socket) : java.io.Closeable {
    val requestHeaders = Headers()
    val responseHeaders = Headers()
    val responseBody: OutputStream get() = client.getOutputStream()

    init {
        val reader = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        reader.readLine() // request line
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            requestHeaders.add(line.substringBefore(':'), line.substringAfter(':').trim())
        }
    }

    /** length -1 means no body, as in the JDK server. */
    fun sendResponseHeaders(code: Int, length: Long) {
        val head = "HTTP/1.1 $code X\r\nContent-Length: ${maxOf(length, 0)}\r\n" +
            "Connection: close\r\n${responseHeaders.lines()}\r\n"
        responseBody.write(head.toByteArray(Charsets.ISO_8859_1))
        responseBody.flush()
    }

    override fun close() = client.close()
}
