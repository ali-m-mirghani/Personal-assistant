package com.personal.assistant.desktop

import com.personal.assistant.net.Connectors
import java.util.Base64

class Service(val id: String, val name: String, val url: String)

class Tool(val name: String, val description: String, val schema: Map<*, *>)

class Field(val name: String, val type: String, val required: Boolean, val about: String, val options: List<String>)

/**
 * A client for one MCP server over Streamable HTTP: the 2026-07-28 form without sessions, or the older form
 * that starts with initialize. Names, descriptions and results from the server are shown and nothing else:
 * they never start a command. [call] must only be reached through an approved card.
 */
class Mcp(val service: Service) {
    private val vault = Vault(service.id)
    private var keys: Map<*, *>? = null
    private var modern = false
    private var version: String? = null
    private var session: String? = null
    private var count = 0

    val connected: Boolean get() = vault.exists()

    private class Unsigned(val challenge: String) : Exception()

    /** Signs in, opening the browser only when the service asks for it. */
    @Synchronized
    fun connect() {
        version = null
        keys = null
        vault.clear()
        try {
            start()
            vault.save(emptyMap())
        } catch (refused: Unsigned) {
            val got = McpAuth.signIn(service.url, refused.challenge)
            vault.save(got)
            keys = got
            version = null
            start()
        }
    }

    /** Forgets the keys here. Access granted on the service's side is removed in its own settings. */
    @Synchronized
    fun disconnect() {
        vault.clear()
        keys = null
        version = null
        session = null
    }

    @Synchronized
    fun tools(): List<Tool> = signed {
        val all = ArrayList<Tool>()
        var cursor: String? = null
        var pages = 0
        do {
            val result = result("tools/list", if (cursor == null) emptyMap() else mapOf("cursor" to cursor))
            (result["tools"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().forEach {
                val name = it["name"] as? String ?: return@forEach
                all.add(Tool(name, it["description"] as? String ?: "", it["inputSchema"] as? Map<*, *> ?: emptyMap<String, Any?>()))
            }
            cursor = result["nextCursor"] as? String
        } while (cursor != null && ++pages < 20)
        all
    }

    @Synchronized
    fun call(tool: Tool, arguments: Map<String, Any?>): String = signed {
        // The headers a tool asks to have repeated from its arguments (x-mcp-header).
        val extra = LinkedHashMap<String, String>()
        (tool.schema["properties"] as? Map<*, *>).orEmpty().forEach { (key, value) ->
            val header = (value as? Map<*, *>)?.get("x-mcp-header") as? String ?: return@forEach
            val sent = arguments[key] ?: return@forEach
            if (modern && header.matches(Regex("[A-Za-z0-9-]+"))) extra["Mcp-Param-$header"] = headerValue(sent.toString())
        }
        val result = result("tools/call", mapOf("name" to tool.name, "arguments" to arguments), tool.name, extra)
        show(result)
    }

    private fun <T> signed(work: () -> T): T = try {
        start()
        work()
    } catch (refused: Unsigned) {
        error(tr("انتهت صلاحية الدخول. افصل الخدمة ثم صلها من جديد.", "Sign-in has expired. Disconnect, then connect again."))
    }

    /** Finds out which form of the protocol the server speaks. */
    private fun start() {
        if (version != null) return
        if (keys == null) keys = vault.load()
        session = null
        modern = true
        version = LATEST
        var done = false
        try {
            val probe = send("server/discover", emptyMap(), ++count)
            val offered = (probe.message?.get("result") as? Map<*, *>)?.get("supportedVersions") as? List<*>
            if (probe.code >= 500 || probe.code == 429) error(tr("الخدمة لا ترد (${probe.code}).", "The service is not answering (${probe.code})."))
            if (offered?.contains(LATEST) != true) {
                modern = false
                version = OLDER
                val id = ++count
                val reply = send("initialize", mapOf("protocolVersion" to OLDER, "capabilities" to emptyMap<String, Any?>(), "clientInfo" to CLIENT), id)
                val result = reply.message?.get("result") as? Map<*, *>
                    ?: error(tr("تعذر بدء الاتصال (${reply.code}).", "Could not start the connection (${reply.code})."))
                version = result["protocolVersion"] as? String ?: OLDER
                session = reply.headers["mcp-session-id"]
                send("notifications/initialized", emptyMap(), null)
            }
            done = true
        } finally {
            if (!done) version = null
        }
    }

    private fun send(method: String, params: Map<String, Any?>, id: Int?, name: String? = null, extra: Map<String, String> = emptyMap()): HttpReply {
        val body = LinkedHashMap<String, Any?>()
        body["jsonrpc"] = "2.0"
        if (id != null) body["id"] = id
        body["method"] = method
        val sent = LinkedHashMap(params)
        if (modern) sent["_meta"] = mapOf(
            "io.modelcontextprotocol/protocolVersion" to LATEST,
            "io.modelcontextprotocol/clientInfo" to CLIENT,
            "io.modelcontextprotocol/clientCapabilities" to emptyMap<String, Any?>(),
        )
        if (sent.isNotEmpty() || method == "tools/list") body["params"] = sent
        var renewed = false
        while (true) {
            val headers = LinkedHashMap<String, String>()
            headers["Content-Type"] = "application/json"
            headers["Accept"] = "application/json, text/event-stream"
            if (method != "initialize") headers["MCP-Protocol-Version"] = version ?: LATEST
            if (modern) {
                headers["Mcp-Method"] = method
                if (name != null) headers["Mcp-Name"] = headerValue(name)
            }
            session?.let { headers["Mcp-Session-Id"] = it }
            headers.putAll(extra)
            renewIfOld()
            (keys?.get("access_token") as? String)?.let { headers["Authorization"] = "Bearer $it" }
            val reply = Web.send(service.url, "POST", headers, Json.write(body), id)
            if (reply.code != 401) return reply
            // A 401 means nothing was done, so sending once more is safe.
            if (renewed || !renew()) throw Unsigned(reply.headers["www-authenticate"].orEmpty())
            renewed = true
        }
    }

    private fun renewIfOld() {
        val until = (keys?.get("expires_at") as? Number)?.toLong() ?: return
        if (System.currentTimeMillis() > until - 60_000) renew()
    }

    private fun renew(): Boolean {
        val fresh = keys?.let { McpAuth.refresh(it) } ?: return false
        keys = fresh
        vault.save(fresh)
        return true
    }

    private fun result(method: String, params: Map<String, Any?>, name: String? = null, extra: Map<String, String> = emptyMap()): Map<*, *> {
        val reply = send(method, params, ++count, name, extra)
        if (reply.code == 404 && session != null) {
            version = null
            error(tr("انتهت الجلسة ولم يُنفَّذ الطلب. أعد المحاولة.", "The session ended and nothing was run. Try again."))
        }
        val message = reply.message
        (message?.get("error") as? Map<*, *>)?.let { error("${service.name}: ${it["message"].toString().take(500)}") }
        return message?.get("result") as? Map<*, *> ?: error(
            tr("لم يصل رد من ${service.name} (${reply.code}).", "No answer from ${service.name} (${reply.code}).") +
                if (method == "tools/call") tr(" ربما نُفّذ الطلب، فتحقق قبل إعادته.", " It may have run: check before trying again.") else ""
        )
    }

    private fun show(result: Map<*, *>): String {
        if (result["resultType"] == "input_required") {
            return tr("الأداة تطلب معلومات إضافية، وهذا غير مدعوم بعد.", "The tool asks for more input, which is not supported yet.")
        }
        val parts = (result["content"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().map {
            when (it["type"]) {
                "text" -> it["text"].toString()
                "resource_link" -> it["uri"].toString()
                else -> "[${it["type"]}]"
            }
        }
        var text = parts.joinToString("\n")
        if (text.isEmpty()) result["structuredContent"]?.let { text = runCatching { Json.write(it) }.getOrDefault("") }
        if (text.length > 8000) text = text.take(8000) + "\n…"
        val head = if (result["isError"] == true) tr("أبلغت الأداة عن خطأ من ${service.name}:", "${service.name} reported a tool error:")
        else tr("رد ${service.name}:", "Answer from ${service.name}:")
        return "$head\n$text"
    }

    private fun headerValue(text: String): String =
        if (text.all { it.code in 0x20..0x7e } && text == text.trim() && !text.startsWith("=?base64?")) text
        else "=?base64?" + Base64.getEncoder().encodeToString(text.toByteArray()) + "?="

    companion object {
        private const val LATEST = "2026-07-28"
        private const val OLDER = "2025-11-25"
        private val CLIENT = mapOf("name" to "Anvo", "version" to "1")

        val all: List<Mcp> by lazy { Connectors.all.map { Mcp(Service(it.id, it.name, it.url)) } }

        fun fields(tool: Tool): List<Field> {
            val required = (tool.schema["required"] as? List<*>).orEmpty()
            return (tool.schema["properties"] as? Map<*, *>).orEmpty().map { (key, value) ->
                val property = value as? Map<*, *> ?: emptyMap<String, Any?>()
                Field(
                    key.toString(), property["type"] as? String ?: "", key in required,
                    property["description"] as? String ?: "",
                    (property["enum"] as? List<*>).orEmpty().filterIsInstance<String>(),
                )
            }.sortedByDescending { it.required }
        }

        /**
         * The arguments from what was typed, checked against the top level of the schema. The second value
         * says what is wrong, or is null. Deeper rules are left to the service.
         */
        fun arguments(tool: Tool, typed: Map<String, String>): Pair<Map<String, Any?>, String?> {
            val result = LinkedHashMap<String, Any?>()
            for (field in fields(tool)) {
                val text = typed[field.name].orEmpty()
                if (text.isBlank()) {
                    if (field.required) return result to tr("الحقل مطلوب: ${field.name}", "Required: ${field.name}")
                    continue
                }
                val wrong = result to tr("قيمة غير صالحة: ${field.name}", "Not a valid value: ${field.name}")
                if (field.options.isNotEmpty() && text !in field.options) return wrong
                result[field.name] = when (field.type) {
                    "string" -> text
                    "integer" -> text.trim().toLongOrNull() ?: return wrong
                    "number" -> text.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: return wrong
                    "boolean" -> text.trim().toBooleanStrictOrNull() ?: return wrong
                    "array" -> json(text) as? List<*> ?: return wrong
                    "object" -> json(text) as? Map<*, *> ?: return wrong
                    // No single type named: JSON when it reads as JSON, else the words themselves.
                    else -> json(text) ?: text
                }
            }
            return result to null
        }

        private fun json(text: String): Any? = runCatching { whole(Json.read(text)) }.getOrNull()

        private fun whole(value: Any?): Any? = when (value) {
            is Double -> if (value % 1.0 == 0.0 && value > -9e15 && value < 9e15) value.toLong() else value
            is List<*> -> value.map { whole(it) }
            is Map<*, *> -> value.mapValues { whole(it.value) }
            else -> value
        }
    }
}
