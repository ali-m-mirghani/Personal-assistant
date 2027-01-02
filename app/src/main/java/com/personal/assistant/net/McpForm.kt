package com.personal.assistant.net

import com.personal.assistant.data.MiniJson

class McpTool(val name: String, val description: String, val schema: Map<*, *>)

class McpField(val name: String, val type: String, val required: Boolean, val description: String, val options: List<Any>)

/** Turns a tool's input schema into fields, and what was typed back into the "mcp …" command. */
object McpForm {
    fun fields(schema: Map<*, *>): List<McpField> {
        val required = schema["required"] as? List<*> ?: emptyList<Any?>()
        val properties = schema["properties"] as? Map<*, *> ?: return emptyList()
        return properties.entries.map { (key, value) ->
            val spec = value as? Map<*, *> ?: emptyMap<Any?, Any?>()
            // "type" may be a list such as ["string", "null"].
            val type = (spec["type"] as? String)
                ?: (spec["type"] as? List<*>)?.filterIsInstance<String>()?.firstOrNull { it != "null" }
                ?: "json"
            val options = (spec["enum"] as? List<*>)?.filterNotNull()
                ?: if (type == "boolean") listOf(true, false) else emptyList()
            McpField(key.toString(), type, key in required, (spec["description"] as? String).orEmpty(), options)
        }.sortedByDescending { it.required }
    }

    /** The command, or null and the field that is missing or wrong. An empty optional field is left out. */
    fun command(tool: String, fields: List<McpField>, typed: Map<String, String>): Pair<String?, String?> {
        val arguments = LinkedHashMap<String, Any?>()
        for (field in fields) {
            val text = typed[field.name].orEmpty()
            if (text.isBlank()) {
                if (field.required) return null to field.name
                continue
            }
            arguments[field.name] = value(field, text) ?: return null to field.name
        }
        return "mcp $tool ${MiniJson.stringify(arguments)}" to null
    }

    private fun value(field: McpField, text: String): Any? {
        if (field.options.isNotEmpty()) return field.options.firstOrNull { it.toString() == text }
        return when (field.type) {
            "string" -> text
            "integer" -> text.trim().toLongOrNull()
            "number" -> text.trim().toLongOrNull() ?: text.trim().toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
            "array" -> MiniJson.parseOrNull(text) as? List<*>
            "object" -> MiniJson.parseOrNull(text) as? Map<*, *>
            else -> MiniJson.parseOrNull(text)
        }
    }
}
