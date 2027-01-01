package com.personal.assistant.desktop

import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.URL
import java.security.SecureRandom

/**
 * A model run by llama.cpp's own server (built from the same source as the phone's engine), as a
 * child process that listens to this computer only and asks for a key made fresh each time.
 */
class LocalModel private constructor(private val process: Process, private val port: Int, private val key: String) {

    /** [turns] are (role, text) pairs, oldest first. Blocks until the whole answer is written. */
    fun ask(turns: List<Pair<String, String>>): String {
        val body = Json.write(mapOf("messages" to turns.map { mapOf("role" to it.first, "content" to it.second) }, "max_tokens" to 800))
        val connection = open("/v1/chat/completions")
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.readTimeout = 600_000
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(body.toByteArray()) }
        val code = connection.responseCode
        check(code == 200) { "HTTP $code " + connection.errorStream?.use { it.readBytes().decodeToString().take(300) }.orEmpty() }
        return content(connection.inputStream.use { it.readBytes().decodeToString() })
    }

    fun close() {
        process.destroy()
    }

    private fun open(path: String): HttpURLConnection {
        // No proxy: the request must not leave the computer even if one is configured.
        val connection = URL("http://127.0.0.1:$port$path").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        connection.setRequestProperty("Authorization", "Bearer $key")
        connection.connectTimeout = 3_000
        return connection
    }

    private fun healthy(): Boolean = runCatching {
        open("/health").apply { readTimeout = 3_000 }.responseCode == 200
    }.getOrDefault(false)

    companion object {
        fun content(response: String): String {
            val choice = ((Json.read(response) as Map<*, *>)["choices"] as List<*>).first() as Map<*, *>
            return ((choice["message"] as Map<*, *>)["content"] as? String).orEmpty().trim()
        }

        /** The port the phone is pointed at. It stays the same so that it is set up only once. */
        const val SHARE_PORT = 8765

        fun newKey(): String = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

        /**
         * Starts the engine and waits until the model is loaded. Throws with the end of the log if it cannot.
         * With [shareKey] it listens on [SHARE_PORT] for that key, for the phone to reach through Tailscale;
         * it still listens to this computer only.
         */
        fun start(engine: File, model: File, log: File, shareKey: String? = null, seconds: Int = 180): LocalModel {
            check(engine.isFile) { "Engine not found: $engine" }
            check(model.isFile) { "Model not found: $model" }
            log.absoluteFile.parentFile.mkdirs()
            val wanted = if (shareKey == null) 0 else SHARE_PORT
            // Binding first also makes sure that no other program answers in the engine's place.
            val port = runCatching { ServerSocket(wanted, 1, InetAddress.getLoopbackAddress()).use { it.localPort } }
                .getOrElse { error("Port $wanted is in use") }
            val key = shareKey ?: newKey()
            val builder = ProcessBuilder(
                engine.absolutePath, "-m", model.absolutePath, "--host", "127.0.0.1", "--port", "$port",
                "-c", "8192", "--no-ui", "--offline", "--reasoning", "off",
            ).redirectErrorStream(true).redirectOutput(log)
            // In the environment, not on the command line, where other programs could read it.
            builder.environment()["LLAMA_API_KEY"] = key
            val process = builder.start()
            Runtime.getRuntime().addShutdownHook(Thread { process.destroy() })
            val server = LocalModel(process, port, key)
            val end = System.currentTimeMillis() + seconds * 1000L
            while (process.isAlive && System.currentTimeMillis() < end) {
                if (server.healthy()) return server
                Thread.sleep(300)
            }
            server.close()
            error(log.readText().takeLast(600))
        }
    }
}
