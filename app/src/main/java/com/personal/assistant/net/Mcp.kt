package com.personal.assistant.net

import com.personal.assistant.lang.Marks
import com.personal.assistant.data.MiniJson
import java.io.IOException

/**
 * A small MCP client over Streamable HTTP. It speaks the stateless 2026-07-28 revision first, and falls back to
 * the initialize handshake of older servers. Whatever a server returns is shown as text only.
 */
class Mcp(private val transport: Transport, private val url: String, private val token: String) {
    fun tools(): String {
        val result = call("tools/list", emptyMap(), null)
        val tools = list(result["tools"]).map { map(it) }
        return tools.joinToString("\n") {
            val schema = map(it["inputSchema"])
            val required = list(schema["required"])
            // The names to put in the JSON of "mcp <tool> {…}"; a star marks the needed ones.
            val names = map(schema["properties"]).keys.joinToString(", ") { name -> if (name in required) "$name*" else "$name" }
            "• ${it["name"]} — ${(it["description"] as? String).orEmpty().take(120)}" + if (names.isEmpty()) "" else "\n   {$names}"
        }
    }

    /** The tools with their schemas, for the form. A few pages at most. */
    fun catalog(): List<McpTool> {
        val all = mutableListOf<McpTool>()
        var cursor: String? = null
        var pages = 0
        do {
            val params: Map<String, Any?> = cursor?.let { mapOf("cursor" to it) } ?: emptyMap()
            val result = call("tools/list", params, null)
            list(result["tools"]).map { map(it) }.forEach {
                val name = it["name"] as? String ?: return@forEach
                all.add(McpTool(name, (it["description"] as? String).orEmpty(), map(it["inputSchema"])))
            }
            cursor = (result["nextCursor"] as? String)?.takeIf { it.isNotEmpty() }
        } while (cursor != null && ++pages < 5)
        return all
    }

    fun run(tool: String, arguments: Map<*, *>): String {
        val result = call("tools/call", mapOf("name" to tool, "arguments" to arguments), tool)
        val text = list(result["content"]).map { map(it) }.mapNotNull { it["text"] as? String }.joinToString("\n")
        val shown = text.ifEmpty { MiniJson.stringify(result) }.take(3000)
        return (if (result["isError"] == true) "${Marks.failed}: " else "") + shown
    }

    private fun call(method: String, params: Map<String, Any?>, name: String?): Map<*, *> {
        val meta = mapOf(
            "io.modelcontextprotocol/protocolVersion" to MODERN,
            "io.modelcontextprotocol/clientInfo" to CLIENT,
            "io.modelcontextprotocol/clientCapabilities" to emptyMap<String, Any?>()
        )
        val headers = base() + mapOf("MCP-Protocol-Version" to MODERN, "Mcp-Method" to method) +
            if (name == null) emptyMap() else mapOf("Mcp-Name" to name)
        val reply = post(headers, request(method, params + ("_meta" to meta)))
        if (reply.code == 401 || reply.code == 403) throw HttpStatusException(reply.code)
        if (reply.code in 200..299) {
            val answer = answer(reply)
            if (answer["error"] == null) return map(answer["result"])
        }
        // An older server rejects a request without a session: start one.
        return legacy(method, params)
    }

    private fun legacy(method: String, params: Map<String, Any?>): Map<*, *> {
        val hello = post(
            base(),
            request("initialize", mapOf("protocolVersion" to LEGACY, "capabilities" to emptyMap<String, Any?>(), "clientInfo" to CLIENT))
        )
        if (hello.code !in 200..299) throw HttpStatusException(hello.code)
        val version = map(answer(hello)["result"])["protocolVersion"] as? String ?: LEGACY
        val session = hello.headers["mcp-session-id"]
        val headers = base() + mapOf("MCP-Protocol-Version" to version) +
            if (session == null) emptyMap() else mapOf("Mcp-Session-Id" to session)
        post(headers, MiniJson.stringify(mapOf("jsonrpc" to "2.0", "method" to "notifications/initialized")))
        val reply = post(headers, request(method, params))
        if (reply.code !in 200..299) throw HttpStatusException(reply.code)
        val answer = answer(reply)
        answer["error"]?.let { throw IOException("MCP: " + map(it)["message"]) }
        return map(answer["result"])
    }

    private fun base() = mapOf("Accept" to "application/json, text/event-stream") +
        if (token.isEmpty()) emptyMap() else mapOf("Authorization" to "Bearer $token")

    private fun request(method: String, params: Map<String, Any?>) =
        MiniJson.stringify(mapOf("jsonrpc" to "2.0", "id" to 1L, "method" to method, "params" to params))

    private fun post(headers: Map<String, String>, body: String) = transport.send("POST", url, headers, body)

    /** The JSON-RPC response, from a plain JSON body or from the events of a stream. */
    private fun answer(reply: HttpReply): Map<*, *> {
        val text = reply.text.trim()
        if (text.startsWith("{")) return map(MiniJson.parseOrNull(text))
        return text.lineSequence().filter { it.startsWith("data:") }
            .map { map(MiniJson.parseOrNull(it.removePrefix("data:").trim())) }
            .firstOrNull { it["result"] != null || it["error"] != null } ?: throw IOException("MCP: no answer")
    }

    private fun map(value: Any?) = value as? Map<*, *> ?: emptyMap<Any?, Any?>()
    private fun list(value: Any?) = value as? List<*> ?: emptyList<Any?>()

    private companion object {
        const val MODERN = "2026-07-28"
        const val LEGACY = "2025-11-25"
        val CLIENT = mapOf("name" to "Anvo", "version" to "1.0")
    }
}
