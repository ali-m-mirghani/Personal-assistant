package com.personal.assistant.ai

/**
 * Builds the GBNF grammar from ToolSchemas.kt at run time (SPEC.md 14.2), so a new tool needs no change here.
 * The output is the same text as build_gbnf() in eval/evallib.py (a unit test compares them byte for byte),
 * which is the grammar the phase-7 numbers were measured with.
 *
 * The model must answer with exactly one JSON object: {"tool": <name>, "args": {...}} or {"reply": <text>}.
 * Because the grammar forbids anything else, Qwen3 cannot start a thinking block either.
 */
object GrammarBuilder {
    private const val HEADER = "root ::= call | reply\n" +
        "ws ::= [ \\t\\n]{0,8}\n" +
        "string ::= \"\\\"\" ([^\"\\\\\\x7F\\x00-\\x1F] | \"\\\\\" ([\"\\\\/bfnrt] | \"u\" [0-9a-fA-F]{4}))* \"\\\"\" \n" +
        "int ::= \"-\"? [0-9]{1,6}\n" +
        "bool ::= \"true\" | \"false\"\n" +
        "intlist ::= \"[\" ws int (ws \",\" ws int){0,6} ws \"]\"\n" +
        "reply ::= \"{\" ws \"\\\"reply\\\"\" ws \":\" ws string ws \"}\"\n"

    fun build(tools: List<ToolSchema> = ToolSchemas.all): String {
        // Without tools only a reply is possible.
        if (tools.isEmpty()) return HEADER.replace("root ::= call | reply", "root ::= reply")
        val sb = StringBuilder(HEADER)
        val names = ArrayList<String>()
        for (t in tools) {
            val rule = "c-" + t.name.replace('_', '-')
            names.add(rule)
            val items = t.params.map { p -> p.required to member(p) }
            val required = items.filter { it.first }.map { it.second }
            val args = if (required.isNotEmpty()) {
                required.joinToString(" ws \",\" ws ") +
                    items.filter { !it.first }.joinToString("") { " (ws \",\" ws ${it.second})?" }
            } else {
                // Only optional parameters (make_call): the first one present carries no leading comma.
                items.indices.joinToString(" | ", "(", ")") { k ->
                    items[k].second + items.drop(k + 1).joinToString("") { " (ws \",\" ws ${it.second})?" }
                }
            }
            sb.append(rule).append(" ::= \"{\" ws \"\\\"tool\\\"\" ws \":\" ws \"\\\"")
                .append(t.name)
                .append("\\\"\" ws \",\" ws \"\\\"args\\\"\" ws \":\" ws \"{\" ws ")
                .append(args)
                .append(" ws \"}\" ws \"}\"\n")
        }
        sb.append("call ::= ").append(names.joinToString(" | ")).append('\n')
        return sb.toString()
    }

    private fun member(p: ParamSpec): String {
        val type = p.allowed?.takeIf { it.isNotEmpty() }
            ?.joinToString(" | ", "(", ")") { "\"\\\"$it\\\"\"" }
            ?: when (p.type) {
                ParamType.STRING -> "string"
                ParamType.INT -> "int"
                ParamType.BOOLEAN -> "bool"
                ParamType.INT_LIST -> "intlist"
            }
        return "\"\\\"${p.name}\\\"\" ws \":\" ws $type"
    }
}
