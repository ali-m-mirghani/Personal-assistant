package com.personal.assistant.desktop

import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import com.sun.net.httpserver.HttpServer

/** One answer over HTTPS. [message] is the JSON-RPC answer when one was asked for. */
class HttpReply(val code: Int, val headers: Map<String, String>, val body: String, val message: Map<*, *>?)

object Web {
    private const val LARGEST = 2_000_000

    fun secure(url: String): String {
        val uri = URI(url)
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null) { tr("عنوان غير آمن: $url", "Not a safe address: $url") }
        return url
    }

    /** No redirect is followed, so a key is never carried to another address. */
    fun send(url: String, method: String, headers: Map<String, String>, body: String? = null, id: Int? = null): HttpReply {
        val c = URI(secure(url)).toURL().openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 20_000
            c.readTimeout = 120_000
            c.requestMethod = method
            headers.forEach { (name, value) -> c.setRequestProperty(name, value) }
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val back = c.headerFields.entries.filter { it.key != null }.associate { it.key.lowercase() to it.value.joinToString(", ") }
            val stream = (if (code < 400) c.inputStream else c.errorStream) ?: return HttpReply(code, back, "", null)
            return stream.bufferedReader().use { reader ->
                if (back["content-type"].orEmpty().startsWith("text/event-stream")) {
                    // Events until the one that answers our request; the rest are notices.
                    val data = StringBuilder()
                    var total = 0
                    while (true) {
                        val line = reader.readLine()
                        if (line != null && line.startsWith("data:")) {
                            data.append(line.removePrefix("data:").removePrefix(" ")).append('\n')
                            total += line.length
                            require(total <= LARGEST) { tr("الرد أكبر من المسموح.", "The answer is too large.") }
                        } else if (line.isNullOrEmpty()) {
                            val found = answer(data.toString(), id)
                            if (found != null) return HttpReply(code, back, "", found)
                            data.setLength(0)
                            if (line == null) return HttpReply(code, back, "", null)
                        }
                    }
                }
                val text = StringBuilder()
                val buffer = CharArray(8192)
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    text.appendRange(buffer, 0, read)
                    require(text.length <= LARGEST) { tr("الرد أكبر من المسموح.", "The answer is too large.") }
                }
                HttpReply(code, back, text.toString(), answer(text.toString(), id))
            }
        } finally {
            c.disconnect()
        }
    }

    private fun answer(text: String, id: Int?): Map<*, *>? {
        val map = runCatching { Json.read(text.trim()) as? Map<*, *> }.getOrNull() ?: return null
        if (id == null) return map
        val same = (map["id"] as? Number)?.toInt() == id && ("result" in map || "error" in map)
        // An error about the request as a whole may carry no id.
        return map.takeIf { same || (map["id"] == null && "error" in map) }
    }

    fun form(values: Map<String, String>): String =
        values.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }

    fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")
}

/**
 * The keys of one connected service, in ~/.anvo/connectors. On Windows they are encrypted for this Windows
 * account (DPAPI). They are never written to a log, shown, or given to the model.
 */
class Vault(id: String) {
    private val file = File(System.getProperty("user.home"), ".anvo/connectors/$id.key")
    private val windows = System.getProperty("os.name").orEmpty().startsWith("Windows")

    fun exists() = file.isFile

    fun load(): Map<*, *>? = runCatching {
        val stored = file.readText().trim()
        val plain = if (windows) protect(stored, "Unprotect") else stored
        Json.read(String(Base64.getDecoder().decode(plain))) as Map<*, *>
    }.getOrNull()

    fun save(values: Map<String, Any?>) {
        val plain = Base64.getEncoder().encodeToString(Json.write(values).toByteArray())
        val stored = if (windows) protect(plain, "Protect") else plain
        file.parentFile.mkdirs()
        file.writeText(stored)
    }

    fun clear() {
        file.delete()
    }

    private fun protect(input: String, what: String): String {
        val script = "Add-Type -AssemblyName System.Security; \$b=[Convert]::FromBase64String([Console]::In.ReadToEnd().Trim()); " +
            "[Convert]::ToBase64String([System.Security.Cryptography.ProtectedData]::$what(\$b,\$null,'CurrentUser'))"
        val process = ProcessBuilder(
            "powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand",
            Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE)),
        ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        process.outputStream.use { it.write(input.toByteArray()) }
        val out = process.inputStream.bufferedReader().readText().trim()
        check(process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0 && out.isNotEmpty()) {
            tr("تعذر حفظ المفاتيح أو قراءتها مشفّرة.", "Could not encrypt or read the keys.")
        }
        return out
    }
}

/** Signing in as the MCP specification asks: discovery, client registration, the system browser and PKCE. */
object McpAuth {
    @Volatile private var waiting: CompletableFuture<Map<String, String>>? = null

    fun cancel() {
        waiting?.cancel(true)
    }

    private fun random(): String = ByteArray(32).also { SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    private fun getJson(url: String): Map<*, *>? =
        runCatching { Web.send(url, "GET", mapOf("Accept" to "application/json")).takeIf { it.code == 200 }?.message }.getOrNull()

    private fun parameter(header: String, name: String): String? = Regex("""(?:^|[\s,])$name="([^"]*)"""").find(header)?.groupValues?.get(1)

    private fun origin(url: String): String = URI(url).let { "${it.scheme}://${it.authority}" }

    /** [challenge] is the WWW-Authenticate header of the refusal. Returns what the [Vault] keeps. */
    fun signIn(server: String, challenge: String): Map<String, Any?> {
        val path = URI(server).path.orEmpty().trimEnd('/')
        val resourceDocument = listOfNotNull(
            parameter(challenge, "resource_metadata"),
            origin(server) + "/.well-known/oauth-protected-resource" + path,
            origin(server) + "/.well-known/oauth-protected-resource",
        ).firstNotNullOfOrNull { getJson(it) }
            ?: error(tr("الخدمة لا تعلن طريقة الدخول.", "The service does not say how to sign in."))
        val resource = resourceDocument["resource"] as? String ?: server
        check(origin(resource) == origin(server) && server.startsWith(resource.trimEnd('/'))) {
            tr("بيانات الدخول تخص عنواناً آخر.", "The sign-in data belongs to another address.")
        }
        val issuer = (resourceDocument["authorization_servers"] as? List<*>)?.firstOrNull() as? String
            ?: error(tr("لا يوجد خادم تفويض.", "No authorization server is named."))
        val base = origin(issuer)
        val tail = URI(issuer).path.orEmpty().trimEnd('/')
        val meta = listOf(
            "$base/.well-known/oauth-authorization-server$tail",
            "$base/.well-known/openid-configuration$tail",
            "$base$tail/.well-known/openid-configuration",
        ).firstNotNullOfOrNull { url -> getJson(url)?.takeIf { it["issuer"] == issuer } }
            ?: error(tr("تعذر التحقق من خادم التفويض.", "The authorization server could not be verified."))
        check((meta["code_challenge_methods_supported"] as? List<*>)?.contains("S256") == true) {
            tr("الخدمة لا تدعم PKCE، فلن أتصل.", "The service does not support PKCE. Not connecting.")
        }
        val authorize = Web.secure(meta["authorization_endpoint"] as String)
        val token = Web.secure(meta["token_endpoint"] as String)
        val register = meta["registration_endpoint"] as? String
            ?: error(tr("الخدمة لا تقبل تسجيل تطبيق جديد.", "The service does not accept new applications."))

        val door = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        try {
            val redirect = "http://127.0.0.1:${door.address.port}/callback"
            val state = random()
            val answer = CompletableFuture<Map<String, String>>()
            door.createContext("/callback") { exchange ->
                val query = exchange.requestURI.rawQuery.orEmpty().split('&').filter { '=' in it }
                    .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
                // A visit without our state is not the answer.
                val ours = query["state"] == state
                val page = (if (ours) "Anvo: you can close this page and return to the app." else "Anvo: ignored.").toByteArray()
                exchange.sendResponseHeaders(if (ours) 200 else 400, page.size.toLong())
                exchange.responseBody.use { it.write(page) }
                if (ours) answer.complete(query)
            }
            door.start()

            val registered = Web.send(
                register, "POST", mapOf("Content-Type" to "application/json", "Accept" to "application/json"),
                Json.write(
                    mapOf(
                        "client_name" to "Anvo",
                        "application_type" to "native",
                        "redirect_uris" to listOf(redirect),
                        "grant_types" to listOf("authorization_code", "refresh_token"),
                        "response_types" to listOf("code"),
                        "token_endpoint_auth_method" to "none",
                    )
                ),
            )
            val client = registered.message?.takeIf { registered.code in 200..201 }
                ?: error(tr("رفضت الخدمة تسجيل Anvo (${registered.code}).", "The service refused to register Anvo (${registered.code})."))
            val clientId = client["client_id"] as String
            val secret = client["client_secret"] as? String
            val method = client["token_endpoint_auth_method"] as? String ?: if (secret == null) "none" else "client_secret_basic"

            val offered = (resourceDocument["scopes_supported"] as? List<*>)?.joinToString(" ")
            var scope = parameter(challenge, "scope") ?: offered
            if ((meta["scopes_supported"] as? List<*>)?.contains("offline_access") == true && scope?.contains("offline_access") != true) {
                scope = listOfNotNull(scope, "offline_access").joinToString(" ")
            }
            val verifier = random()
            val codeChallenge = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
            val asked = linkedMapOf(
                "response_type" to "code", "client_id" to clientId, "redirect_uri" to redirect, "state" to state,
                "code_challenge" to codeChallenge, "code_challenge_method" to "S256", "resource" to resource,
            )
            if (!scope.isNullOrEmpty()) asked["scope"] = scope
            java.awt.Desktop.getDesktop().browse(URI(authorize + (if ('?' in authorize) "&" else "?") + Web.form(asked)))

            waiting = answer
            val got = runCatching { answer.get(3, TimeUnit.MINUTES) }
                .getOrElse { error(tr("لم يكتمل الدخول.", "Sign-in was not completed.")) }
            val from = got["iss"]
            check(from == issuer || (from == null && meta["authorization_response_iss_parameter_supported"] != true)) {
                tr("الرد جاء من جهة أخرى.", "The answer came from a different issuer.")
            }
            val code = got["code"] ?: error(tr("رُفض الدخول: ", "Sign-in refused: ") + got["error"].orEmpty().take(100))
            val kept = mapOf<String, Any?>(
                "client_id" to clientId, "client_secret" to secret, "method" to method,
                "token_endpoint" to token, "resource" to resource,
            )
            return grant(kept, mapOf("grant_type" to "authorization_code", "code" to code, "redirect_uri" to redirect, "code_verifier" to verifier))
        } finally {
            waiting = null
            door.stop(1)
        }
    }

    /** A new access token in place of an old one. Null when the user has to sign in again. */
    fun refresh(kept: Map<*, *>): Map<String, Any?>? {
        val old = kept["refresh_token"] as? String ?: return null
        val values = kept.entries.associate { it.key.toString() to it.value }
        return runCatching { grant(values, mapOf("grant_type" to "refresh_token", "refresh_token" to old)) }.getOrNull()
    }

    private fun grant(kept: Map<String, Any?>, asked: Map<String, String>): Map<String, Any?> {
        val clientId = kept["client_id"] as String
        val secret = kept["client_secret"] as? String
        val values = LinkedHashMap(asked)
        values["client_id"] = clientId
        values["resource"] = kept["resource"] as String
        val headers = mutableMapOf("Content-Type" to "application/x-www-form-urlencoded", "Accept" to "application/json")
        if (secret != null && kept["method"] == "client_secret_post") values["client_secret"] = secret
        else if (secret != null) headers["Authorization"] =
            "Basic " + Base64.getEncoder().encodeToString("${Web.encode(clientId)}:${Web.encode(secret)}".toByteArray())
        val reply = Web.send(kept["token_endpoint"] as String, "POST", headers, Web.form(values))
        val body = reply.message?.takeIf { reply.code == 200 }
            ?: error(tr("رفضت الخدمة إصدار المفتاح (${reply.code}).", "The service refused to issue a key (${reply.code})."))
        val result = LinkedHashMap(kept)
        result["access_token"] = body["access_token"] as String
        (body["refresh_token"] as? String)?.let { result["refresh_token"] = it }
        val lasts = (body["expires_in"] as? Number)?.toLong()
        result["expires_at"] = lasts?.let { System.currentTimeMillis() + it * 1000 }
        return result
    }
}
