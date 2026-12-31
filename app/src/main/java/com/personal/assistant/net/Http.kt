package com.personal.assistant.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class HttpStatusException(val code: Int) : IOException("HTTP $code")

/** [headers] keys are lower case. */
class HttpReply(val code: Int, val text: String, val headers: Map<String, String> = emptyMap())

interface Transport {
    fun send(method: String, url: String, headers: Map<String, String> = emptyMap(), body: String? = null): HttpReply

    /** GET, or POST when [body] is given. Returns the response text, or throws for a non-2xx status. */
    fun fetch(url: String, body: String? = null, bearer: String? = null): String {
        val headers = if (bearer == null) emptyMap() else mapOf("Authorization" to "Bearer $bearer")
        val reply = send(if (body == null) "GET" else "POST", url, headers, body)
        if (reply.code !in 200..299) throw HttpStatusException(reply.code)
        return reply.text
    }
}

fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

/** The only network code besides the model downloader: https only, with time and size limits. */
class HttpsTransport : Transport {
    override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpReply {
        var target = url
        var verb = method
        var payload = body
        repeat(4) {
            if (!target.startsWith("https://", ignoreCase = true)) throw IOException("https only")
            val conn = URL(target).openConnection() as HttpURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15_000
                // A model on a home computer may need minutes for one answer.
                conn.readTimeout = if (target.endsWith("/chat/completions")) 300_000 else 30_000
                conn.requestMethod = verb
                conn.setRequestProperty("User-Agent", "Anvo/1.0 (Android personal assistant)")
                headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                if (payload != null) {
                    conn.doOutput = true
                    if (headers.keys.none { it.equals("Content-Type", true) }) {
                        conn.setRequestProperty("Content-Type", "application/json")
                    }
                    conn.outputStream.use { it.write(payload!!.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val location = conn.getHeaderField("Location")
                // A redirect is followed only when no secret header would travel with it.
                if (code in listOf(301, 302, 303, 307, 308) && location != null && headers.keys.none { it.lowercase() in SECRET_HEADERS }) {
                    target = URL(URL(target), location).toString()
                    if (code <= 303) {
                        verb = "GET"
                        payload = null
                    }
                    return@repeat
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        if (out.size() > MAX_BYTES) throw IOException("response too large")
                    }
                    out.toString("UTF-8")
                }.orEmpty()
                val replyHeaders = conn.headerFields.entries
                    .filter { it.key != null }
                    .associate { it.key.lowercase() to it.value.joinToString(",") }
                return HttpReply(code, text, replyHeaders)
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("too many redirects")
    }

    private companion object {
        const val MAX_BYTES = 2 * 1024 * 1024
        val SECRET_HEADERS = setOf("authorization", "x-api-key", "x-subscription-token")
    }
}
