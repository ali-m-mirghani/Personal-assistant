package com.personal.assistant.net

import com.personal.assistant.data.MiniJson
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Signing in to an MCP server on the phone: discovery, client registration, the browser and PKCE. The keys
 * go into the encrypted settings. All requests go through [Transport] (https only); the one socket here
 * listens on this phone alone, for the browser's answer.
 */
object McpSignIn {
    private const val WAIT = 300_000L

    fun signedIn(keys: Keys, server: String): Boolean = server in records(keys)

    /** Makes a signed-in server the one that "mcp …" talks to. */
    fun use(keys: Keys, server: String) {
        val kept = records(keys)[server] ?: return
        keys.set(Keys.MCP_URL, server)
        keys.set(Keys.MCP_TOKEN, kept["access_token"] as String)
    }

    fun signOut(keys: Keys, server: String) {
        val all = records(keys)
        val gone = all[server] ?: return
        if (keys.get(Keys.MCP_TOKEN) == gone["access_token"]) keys.set(Keys.MCP_TOKEN, "")
        store(keys, all - server)
    }

    /**
     * The token to send to [url]. A token from signing in is renewed when old and is only ever sent to the
     * server that issued it; a token typed by hand is returned as it is.
     */
    fun token(keys: Keys, transport: Transport, url: String): String {
        val typed = keys.get(Keys.MCP_TOKEN).trim()
        val all = records(keys)
        val issued = all.values.any { it["access_token"] == typed }
        val kept = all[url]
        if (kept == null || (typed.isNotEmpty() && !issued)) return if (issued) "" else typed
        val access = kept["access_token"] as String
        val until = (kept["expires_at"] as? Number)?.toLong() ?: return access
        val old = kept["refresh_token"] as? String ?: return access
        if (System.currentTimeMillis() < until - 60_000) return access
        return runCatching {
            save(keys, grant(transport, kept, mapOf("grant_type" to "refresh_token", "refresh_token" to old)))
        }.getOrDefault(access)
    }

    /** Blocks until the browser answers, or five minutes. Throws with the reason when it does not work. */
    fun signIn(keys: Keys, transport: Transport, server: String, open: (String) -> Unit) {
        val hello = transport.send(
            "POST", server, mapOf("Accept" to "application/json, text/event-stream"),
            MiniJson.stringify(
                mapOf(
                    "jsonrpc" to "2.0", "id" to 1L, "method" to "initialize",
                    "params" to mapOf(
                        "protocolVersion" to "2025-11-25", "capabilities" to emptyMap<String, Any?>(),
                        "clientInfo" to mapOf("name" to "Anvo", "version" to "1.0")
                    )
                )
            )
        )
        val challenge = hello.headers["www-authenticate"].orEmpty()
        val path = URI(server).path.orEmpty().trimEnd('/')
        val about = listOfNotNull(
            parameter(challenge, "resource_metadata"),
            origin(server) + "/.well-known/oauth-protected-resource" + path,
            origin(server) + "/.well-known/oauth-protected-resource"
        ).firstNotNullOfOrNull { json(transport, it) } ?: fail("no sign-in information")
        val resource = about["resource"] as? String ?: server
        if (origin(resource) != origin(server) || !server.startsWith(resource.trimEnd('/'))) fail("sign-in data is for another address")
        val issuer = (about["authorization_servers"] as? List<*>)?.firstOrNull() as? String ?: fail("no authorization server")
        val base = origin(issuer)
        val tail = URI(issuer).path.orEmpty().trimEnd('/')
        val meta = listOf(
            "$base/.well-known/oauth-authorization-server$tail",
            "$base/.well-known/openid-configuration$tail",
            "$base$tail/.well-known/openid-configuration"
        ).firstNotNullOfOrNull { url -> json(transport, url)?.takeIf { it["issuer"] == issuer } } ?: fail("authorization server not verified")
        if ((meta["code_challenge_methods_supported"] as? List<*>)?.contains("S256") != true) fail("no PKCE")
        val authorize = meta["authorization_endpoint"] as? String ?: fail("no authorization address")
        val tokenAddress = meta["token_endpoint"] as? String ?: fail("no token address")
        val register = meta["registration_endpoint"] as? String ?: fail("new applications are not accepted")
        if (!authorize.startsWith("https://")) fail("not https")

        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { door ->
            val redirect = "http://127.0.0.1:${door.localPort}/callback"
            val registered = transport.send(
                "POST", register, mapOf("Accept" to "application/json"),
                MiniJson.stringify(
                    mapOf(
                        "client_name" to "Anvo", "application_type" to "native", "redirect_uris" to listOf(redirect),
                        "grant_types" to listOf("authorization_code", "refresh_token"),
                        "response_types" to listOf("code"), "token_endpoint_auth_method" to "none"
                    )
                )
            )
            val client = (MiniJson.parseOrNull(registered.text) as? Map<*, *>)?.takeIf { registered.code in 200..201 }
                ?: fail("registration refused (${registered.code})")
            val clientId = client["client_id"] as? String ?: fail("no client id")
            val secret = client["client_secret"] as? String

            val state = random()
            val verifier = random()
            var scope = parameter(challenge, "scope") ?: (about["scopes_supported"] as? List<*>)?.joinToString(" ")
            if ((meta["scopes_supported"] as? List<*>)?.contains("offline_access") == true && scope?.contains("offline_access") != true) {
                scope = listOfNotNull(scope, "offline_access").joinToString(" ")
            }
            val asked = linkedMapOf(
                "response_type" to "code", "client_id" to clientId, "redirect_uri" to redirect, "state" to state,
                "code_challenge" to base64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())),
                "code_challenge_method" to "S256", "resource" to resource
            )
            if (!scope.isNullOrEmpty()) asked["scope"] = scope
            open(authorize + (if ('?' in authorize) "&" else "?") + form(asked))

            val got = answer(door, state)
            val from = got["iss"]
            if (from != issuer && (from != null || meta["authorization_response_iss_parameter_supported"] == true)) fail("answer from another issuer")
            val code = got["code"] ?: fail("refused: " + got["error"].orEmpty().take(100))
            val start = mapOf(
                "server" to server, "resource" to resource, "token_endpoint" to tokenAddress,
                "client_id" to clientId, "client_secret" to secret
            )
            val tokens = grant(
                transport, start,
                mapOf("grant_type" to "authorization_code", "code" to code, "redirect_uri" to redirect, "code_verifier" to verifier)
            )
            save(keys, tokens)
            use(keys, server)
        }
    }

    private fun answer(door: ServerSocket, state: String): Map<String, String> {
        val end = System.currentTimeMillis() + WAIT
        while (System.currentTimeMillis() < end) {
            door.soTimeout = (end - System.currentTimeMillis()).coerceAtLeast(1).toInt()
            val visit = try {
                door.accept()
            } catch (late: SocketTimeoutException) {
                break
            }
            val query = runCatching { read(visit, state) }.getOrNull()
            if (query != null) return query
        }
        fail("sign-in was not completed")
    }

    /** Null for a visit that does not carry our state. */
    private fun read(visit: Socket, state: String): Map<String, String>? = visit.use {
        it.soTimeout = 5_000
        val target = it.getInputStream().bufferedReader().readLine().orEmpty().split(' ').getOrNull(1).orEmpty()
        val query = target.substringAfter('?', "").split('&').filter { part -> '=' in part }.associate { part ->
            URLDecoder.decode(part.substringBefore('='), "UTF-8") to URLDecoder.decode(part.substringAfter('='), "UTF-8")
        }
        val ours = target.startsWith("/callback") && query["state"] == state
        val page = if (ours) "Anvo: return to the app." else "Anvo: ignored."
        it.getOutputStream().write(
            "HTTP/1.1 ${if (ours) "200 OK" else "400 Bad Request"}\r\nContent-Type: text/plain\r\nContent-Length: ${page.length}\r\nConnection: close\r\n\r\n$page".toByteArray()
        )
        query.takeIf { ours }
    }

    private fun grant(transport: Transport, kept: Map<*, *>, asked: Map<String, String>): Map<String, Any?> {
        val values = LinkedHashMap(asked)
        values["client_id"] = kept["client_id"] as String
        values["resource"] = kept["resource"] as String
        (kept["client_secret"] as? String)?.let { values["client_secret"] = it }
        val reply = transport.send(
            "POST", kept["token_endpoint"] as String,
            mapOf("Content-Type" to "application/x-www-form-urlencoded", "Accept" to "application/json"), form(values)
        )
        val body = (MiniJson.parseOrNull(reply.text) as? Map<*, *>)?.takeIf { reply.code == 200 } ?: fail("no key issued (${reply.code})")
        val result = LinkedHashMap<String, Any?>()
        kept.forEach { (key, value) -> result[key.toString()] = value }
        result["access_token"] = body["access_token"] as? String ?: fail("no key issued")
        (body["refresh_token"] as? String)?.let { result["refresh_token"] = it }
        result["expires_at"] = (body["expires_in"] as? Number)?.let { System.currentTimeMillis() + it.toLong() * 1000 }
        return result
    }

    private fun save(keys: Keys, tokens: Map<String, Any?>): String {
        val server = tokens["server"] as String
        val access = tokens["access_token"] as String
        store(keys, records(keys) + (server to tokens.filterValues { it != null }))
        if (keys.get(Keys.MCP_URL).trim() == server) keys.set(Keys.MCP_TOKEN, access)
        return access
    }

    private fun store(keys: Keys, all: Map<String, Map<*, *>>) = keys.set(Keys.MCP_OAUTH, if (all.isEmpty()) "" else MiniJson.stringify(all))

    /** By server address. 1.0.2 kept a single record without that level. */
    private fun records(keys: Keys): Map<String, Map<*, *>> {
        val text = keys.get(Keys.MCP_OAUTH)
        val stored = (if (text.isEmpty()) null else MiniJson.parseOrNull(text) as? Map<*, *>) ?: return emptyMap()
        val single = stored["server"] as? String
        if (single != null) return mapOf(single to stored)
        return stored.entries.mapNotNull { (key, value) -> (value as? Map<*, *>)?.let { key.toString() to it } }.toMap()
    }

    private fun json(transport: Transport, url: String): Map<*, *>? = runCatching {
        val reply = transport.send("GET", url, mapOf("Accept" to "application/json"))
        (MiniJson.parseOrNull(reply.text) as? Map<*, *>)?.takeIf { reply.code == 200 }
    }.getOrNull()

    private fun parameter(header: String, name: String): String? = Regex("""(?:^|[\s,])$name="([^"]*)"""").find(header)?.groupValues?.get(1)
    private fun origin(url: String): String = URI(url).let { "${it.scheme}://${it.authority}" }
    private fun form(values: Map<String, String>): String = values.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }
    private fun random(): String = base64(ByteArray(32).also { SecureRandom().nextBytes(it) })
    private fun fail(why: String): Nothing = throw IOException("MCP: $why")

    /** URL-safe, without padding. */
    private fun base64(bytes: ByteArray): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
