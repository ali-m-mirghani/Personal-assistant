package com.personal.assistant.ai

sealed interface ToolValidation {
    data class Valid(val call: ToolCall) : ToolValidation
    data class Invalid(val reason: String) : ToolValidation
}

/** Single validation path for every source of tool calls (rules or model). */
class ToolRouter(val schemas: List<ToolSchema> = ToolSchemas.all) {

    fun validate(call: ToolCall): ToolValidation {
        val schema = schemas.firstOrNull { it.name == call.name }
            ?: return ToolValidation.Invalid("unknown tool '${call.name}'")

        val known = schema.params.map { it.name }.toSet()
        val extra = call.args.keys.firstOrNull { it !in known }
        if (extra != null) return ToolValidation.Invalid("unknown parameter '$extra'")

        val clean = LinkedHashMap<String, Any?>()
        for (p in schema.params) {
            val raw = call.args[p.name]
            if (raw == null) {
                if (p.required) return ToolValidation.Invalid("missing parameter '${p.name}'")
                continue
            }
            val value = coerce(p, raw)
                ?: return ToolValidation.Invalid("invalid value for '${p.name}'")
            clean[p.name] = value
        }
        if (schema.oneOfRequired.isNotEmpty() && schema.oneOfRequired.none { clean[it] != null }) {
            return ToolValidation.Invalid("one of ${schema.oneOfRequired.joinToString()} is required")
        }
        return ToolValidation.Valid(ToolCall(schema.name, clean))
    }

    private fun coerce(p: ParamSpec, v: Any): Any? {
        return when (p.type) {
            ParamType.STRING -> coerceString(p, v)
            ParamType.INT -> coerceInt(p, v)
            ParamType.BOOLEAN -> v as? Boolean
            ParamType.INT_LIST -> coerceIntList(p, v)
        }
    }

    private fun coerceString(p: ParamSpec, v: Any): String? {
        val s = (v as? String)?.trim() ?: return null
        if (s.isEmpty()) return null
        val allowed = p.allowed
        if (allowed != null && s !in allowed) return null
        if (p.name == "phone_number" && !isValidPhone(s)) return null
        return s
    }

    private fun coerceInt(p: ParamSpec, v: Any): Int? {
        val n = v as? Number ?: return null
        val d = n.toDouble()
        if (d.isNaN() || d.isInfinite() || d != Math.floor(d)) return null
        if (d < Int.MIN_VALUE.toDouble() || d > Int.MAX_VALUE.toDouble()) return null
        val i = n.toInt()
        val min = p.min
        val max = p.max
        if (min != null && i < min) return null
        if (max != null && i > max) return null
        return i
    }

    private fun coerceIntList(p: ParamSpec, v: Any): List<Int>? {
        val list = v as? List<*> ?: return null
        if (list.isEmpty()) return null
        val out = ArrayList<Int>()
        for (item in list) {
            if (item == null) return null
            val i = coerceInt(p, item) ?: return null
            out.add(i)
        }
        return out
    }

    /** International-style number: 8 to 15 digits after removing spaces, dashes and a leading plus. */
    private fun isValidPhone(s: String): Boolean {
        val digits = s.filter { it != ' ' && it != '-' && it != '+' }
        return digits.length in 8..15 && digits.all { it in '0'..'9' }
    }
}
