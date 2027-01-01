package com.personal.assistant.desktop

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Proxy
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * The one door from the home network to the model: https with the computer's own certificate, one address,
 * one kind of request, and only with the key. What passes goes to the engine on this computer.
 */
class HomeLink private constructor(private val server: HttpsServer, val url: String, val pin: String) {

    fun close() {
        server.stop(0)
    }

    companion object {
        const val PORT = 8766
        private const val PATH = "/v1/chat/completions"
        private const val MAX_BYTES = 1024 * 1024

        /** The computer's address on the home network, or null. Virtual adapters are passed over. */
        fun address(): InetAddress? = NetworkInterface.getNetworkInterfaces().toList()
            .filter { card ->
                card.isUp && !card.isLoopback && !card.isVirtual &&
                    listOf("virtual", "vmware", "hyper-v", "wsl", "tailscale", "docker").none { it in card.displayName.lowercase() }
            }
            .flatMap { it.inetAddresses.toList() }
            .filter { it is Inet4Address && it.isSiteLocalAddress }
            // Home routers mostly hand out 192.168 addresses, then 10.
            .minByOrNull { if (it.hostAddress.startsWith("192.168.")) 0 else if (it.hostAddress.startsWith("10.")) 1 else 2 }

        fun start(at: InetAddress, storeFile: File, key: String, enginePort: Int, port: Int = PORT): HomeLink {
            // A caller that sends its request too slowly is cut off.
            System.setProperty("sun.net.httpserver.maxReqTime", "30")
            val password = key.toCharArray()
            val store = Certificate.store(storeFile, password)
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, password) }
            val tls = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
            val server = HttpsServer.create(InetSocketAddress(at, port), 16)
            server.httpsConfigurator = HttpsConfigurator(tls)
            server.executor = Executors.newFixedThreadPool(4) { Thread(it).apply { isDaemon = true } }
            server.createContext("/") { exchange -> serve(exchange, key, enginePort) }
            server.start()
            return HomeLink(server, "https://${at.hostAddress}:${server.address.port}/v1", Certificate.fingerprint(store))
        }

        private fun serve(exchange: HttpExchange, key: String, enginePort: Int) {
            try {
                val sent = exchange.requestHeaders.getFirst("Authorization").orEmpty()
                val right = MessageDigest.isEqual(sent.toByteArray(), "Bearer $key".toByteArray())
                when {
                    !right -> reply(exchange, 401, ByteArray(0))
                    exchange.requestMethod != "POST" || exchange.requestURI.path != PATH -> reply(exchange, 404, ByteArray(0))
                    else -> {
                        val body = exchange.requestBody.readNBytes(MAX_BYTES + 1)
                        if (body.size > MAX_BYTES) reply(exchange, 413, ByteArray(0)) else forward(exchange, key, enginePort, body)
                    }
                }
            } catch (e: Exception) {
                runCatching { reply(exchange, 502, ByteArray(0)) }
            } finally {
                exchange.close()
            }
        }

        private fun forward(exchange: HttpExchange, key: String, enginePort: Int, body: ByteArray) {
            val engine = URL("http://127.0.0.1:$enginePort$PATH").openConnection(Proxy.NO_PROXY) as HttpURLConnection
            engine.requestMethod = "POST"
            engine.doOutput = true
            engine.connectTimeout = 3_000
            engine.readTimeout = 600_000
            engine.setRequestProperty("Authorization", "Bearer $key")
            engine.setRequestProperty("Content-Type", "application/json")
            engine.outputStream.use { it.write(body) }
            val code = engine.responseCode
            val stream = if (code < 400) engine.inputStream else engine.errorStream
            reply(exchange, code, stream?.use { it.readBytes() } ?: ByteArray(0))
        }

        private fun reply(exchange: HttpExchange, code: Int, body: ByteArray) {
            exchange.responseHeaders.set("Content-Type", "application/json")
            exchange.sendResponseHeaders(code, if (body.isEmpty()) -1L else body.size.toLong())
            if (body.isNotEmpty()) exchange.responseBody.write(body)
        }
    }
}
