package com.personal.assistant.ai

import com.personal.assistant.data.MiniJson

/** What the model wrote, before ToolRouter validates it. */
sealed interface ParsedModelOutput {
    data class Call(val name: String, val args: Map<String, Any?>) : ParsedModelOutput
    data class Reply(val text: String) : ParsedModelOutput
    data class Invalid(val reason: String) : ParsedModelOutput
}

/**
 * Turns raw model output into a [ParsedModelOutput], by the `format` field of models.json (SPEC.md 14.2).
 * json_gbnf and functiongemma are the same readers as parse_record() in eval/evallib.py. Nothing here checks
 * the arguments: ToolRouter does, as for every other source of tool calls.
 */
object ToolCallParsers {
    const val FORMAT_JSON_GBNF = "json_gbnf"
    const val FORMAT_FUNCTIONGEMMA = "functiongemma"

    fun supports(format: String) = format == FORMAT_JSON_GBNF || format == FORMAT_FUNCTIONGEMMA

    fun parse(format: String, raw: String, tools: List<ToolSchema> = ToolSchemas.all): ParsedModelOutput = when (format) {
        FORMAT_JSON_GBNF -> parseJsonGbnf(raw)
        FORMAT_FUNCTIONGEMMA -> parseFunctionGemma(raw, tools)
        else -> ParsedModelOutput.Invalid("unknown format '$format'")
    }

    private val THINK_BLOCK = Regex("^<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)

    fun parseJsonGbnf(raw: String): ParsedModelOutput {
        val text = THINK_BLOCK.replace(raw.trim(), "").trim()
        val obj = try {
            MiniJson.parse(text)
        } catch (e: com.personal.assistant.data.MiniJsonException) {
            return ParsedModelOutput.Invalid("not json")
        }
        if (obj !is Map<*, *>) return ParsedModelOutput.Invalid("not an object")
        if (obj.containsKey("tool")) {
            val name = obj["tool"] as? String ?: return ParsedModelOutput.Invalid("tool is not a name")
            val args = (obj["args"] as? Map<*, *>)?.entries
                ?.associate { (k, v) -> k.toString() to v } ?: emptyMap()
            return ParsedModelOutput.Call(name, args)
        }
        if (obj.containsKey("reply")) {
            val reply = (obj["reply"] as? String)?.trim()
            return if (reply.isNullOrEmpty()) ParsedModelOutput.Invalid("empty reply") else ParsedModelOutput.Reply(reply)
        }
        return ParsedModelOutput.Invalid("no tool or reply key")
    }

    private val FG_CALL = Regex("call:(\\w+)\\{(.*?)\\}\\s*(?:<end_function_call>|$)", RegexOption.DOT_MATCHES_ALL)
    private val FG_ARG = Regex("(\\w+):(?:<escape>(.*?)<escape>|(\\[[^\\]]*\\])|([^,}]*))", RegexOption.DOT_MATCHES_ALL)
    private val INT_IN_TEXT = Regex("-?\\d+")

    /** FunctionGemma's own call syntax: call:name{key:<escape>text<escape>,key:5}. */
    fun parseFunctionGemma(raw: String, tools: List<ToolSchema> = ToolSchemas.all): ParsedModelOutput {
        val m = FG_CALL.find(raw)
        if (m != null) {
            val name = m.groupValues[1]
            val args = LinkedHashMap<String, Any?>()
            for (a in FG_ARG.findAll(m.groupValues[2])) {
                val key = a.groupValues[1]
                val g1 = a.groupValues[2]
                val gl = a.groupValues[3]
                val g2 = a.groupValues[4]
                val v = if (g1.isNotEmpty()) g1 else if (gl.isNotEmpty()) gl else g2.trim()
                args[key] = coerce(tools, name, key, v)
            }
            return ParsedModelOutput.Call(name, args)
        }
        if (raw.contains("<start_function_call>") || raw.contains("call:")) return ParsedModelOutput.Invalid("unparsed call")
        val text = raw.trim()
        return if (text.isEmpty()) ParsedModelOutput.Invalid("empty reply") else ParsedModelOutput.Reply(text)
    }

    private fun coerce(tools: List<ToolSchema>, tool: String, key: String, v: String): Any {
        val spec = tools.firstOrNull { it.name == tool }?.params?.firstOrNull { it.name == key } ?: return v
        return when (spec.type) {
            ParamType.INT -> v.trim().toLongOrNull() ?: v
            ParamType.BOOLEAN -> v.trim().equals("true", ignoreCase = true)
            ParamType.INT_LIST -> INT_IN_TEXT.findAll(v).map { it.value.toLong() }.toList()
            ParamType.STRING -> v
        }
    }
}
