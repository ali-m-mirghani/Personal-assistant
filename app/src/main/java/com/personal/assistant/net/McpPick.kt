package com.personal.assistant.net

import com.personal.assistant.data.MiniJson

/**
 * Lets the small on-phone model choose a connector's tool in two short steps: first the tool among a few,
 * then its arguments. Everything it writes is checked, and the result still waits behind the approval card.
 */
object McpPick {
    private val asked = Regex(
        "^(?:(?:استعمل|استخدم)\\s+الموصل|use\\s+(?:the\\s+)?connector)\\s*[:：]\\s*(.+)$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    fun request(text: String) = asked.matchEntire(text.trim())?.groupValues?.get(1)?.trim()?.take(600)

    private fun words(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet()

    /** The tools sharing most words with the request first; the server's order otherwise. */
    fun shortlist(tools: List<McpTool>, request: String, limit: Int = 12): List<McpTool> {
        val wanted = words(request)
        return tools.sortedByDescending { words(it.name + " " + it.description).intersect(wanted).size }.take(limit)
    }

    fun choosePrompt(tools: List<McpTool>) =
        "Pick the one tool that does what the user asks. Answer with its name only, or NONE.\n" +
            tools.joinToString("\n") { "${it.name}: ${it.description.replace('\n', ' ').take(60)}" }

    /** Only an answer that names exactly one of the offered tools counts. */
    fun chosen(answer: String, tools: List<McpTool>): McpTool? {
        val said = answer.split(Regex("[^\\w.\\-/]+")).map { it.trimEnd('.') }.toSet()
        return tools.filter { it.name in said }.singleOrNull()
    }

    fun fillPrompt(tool: McpTool) =
        "Write the arguments of the tool ${tool.name} for the user's request, as one JSON object and nothing else. " +
            "Use only these fields, * is required. Leave out what the request does not give; invent nothing.\n" +
            McpForm.fields(tool.schema).take(12).joinToString("\n") { field ->
                field.name + (if (field.required) "*" else "") + " (" + field.type + ")" +
                    (if (field.options.isEmpty()) "" else " one of " + field.options.joinToString("|")) +
                    ": " + field.description.replace('\n', ' ').take(60)
            }

    /** The "mcp …" command, or null when the answer is not JSON that fits the tool's schema. */
    fun command(tool: McpTool, answer: String): String? {
        val from = answer.indexOf('{')
        val to = answer.lastIndexOf('}')
        if (from < 0 || to < from) return null
        val given = MiniJson.parseOrNull(answer.substring(from, to + 1)) as? Map<*, *> ?: return null
        val fields = McpForm.fields(tool.schema).associateBy { it.name }
        if (given.keys.any { it !in fields }) return null
        val fits = fields.values.all { field ->
            val value = given[field.name]
            when {
                value == null -> !field.required
                field.options.isNotEmpty() -> field.options.any { it == value }
                field.type == "string" -> value is String && value.isNotBlank()
                field.type == "integer" -> value is Long
                field.type == "number" -> value is Long || value is Double
                field.type == "array" -> value is List<*>
                field.type == "object" -> value is Map<*, *>
                else -> true
            }
        }
        return if (fits) "mcp ${tool.name} ${MiniJson.stringify(given.filterValues { it != null })}" else null
    }
}
