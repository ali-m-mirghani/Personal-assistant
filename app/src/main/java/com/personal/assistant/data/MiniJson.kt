package com.personal.assistant.data

class MiniJsonException(message: String) : Exception(message)

/**
 * A small, dependency-free JSON reader and writer. It exists so that parsing model output and models.json
 * is plain Kotlin: it runs in JVM unit tests (android.jar's org.json is only a stub there) and needs no library.
 *
 * Values: Map<String, Any?> (insertion order kept), List<Any?>, String, Long, Double, Boolean, null.
 * An integer literal that fits in a Long is a Long; anything with a fraction or exponent is a Double.
 */
object MiniJson {
    private const val MAX_DEPTH = 64

    /** Throws [MiniJsonException] on anything that is not exactly one JSON value (whitespace around it is fine). */
    fun parse(text: String): Any? {
        val p = Parser(text)
        p.skipWs()
        val v = p.value(0)
        p.skipWs()
        if (!p.atEnd()) throw MiniJsonException("unexpected text after the value at ${p.pos}")
        return v
    }

    fun parseOrNull(text: String): Any? = try {
        parse(text)
    } catch (e: MiniJsonException) {
        null
    }

    /**
     * Compact JSON with the separators ", " and ": " and non-ASCII characters kept as they are.
     * It matches Python's json.dumps(obj, ensure_ascii=False), which phase 7 used to print the prompt examples.
     */
    fun stringify(v: Any?): String = StringBuilder().also { write(it, v) }.toString()

    private fun write(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> quote(sb, v)
            is Boolean -> sb.append(if (v) "true" else "false")
            is Int, is Long, is Short, is Byte -> sb.append(v.toString())
            is Number -> sb.append(v.toString())
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, value) in v) {
                    if (!first) sb.append(", ")
                    first = false
                    quote(sb, k.toString())
                    sb.append(": ")
                    write(sb, value)
                }
                sb.append('}')
            }
            is List<*> -> {
                sb.append('[')
                v.forEachIndexed { i, item ->
                    if (i > 0) sb.append(", ")
                    write(sb, item)
                }
                sb.append(']')
            }
            else -> throw MiniJsonException("cannot write ${v::class.java.simpleName}")
        }
    }

    private fun quote(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        sb.append('"')
    }

    private class Parser(private val s: String) {
        var pos = 0

        fun atEnd() = pos >= s.length

        fun skipWs() {
            while (pos < s.length && (s[pos] == ' ' || s[pos] == '\t' || s[pos] == '\n' || s[pos] == '\r')) pos++
        }

        fun value(depth: Int): Any? {
            if (depth > MAX_DEPTH) throw MiniJsonException("nesting too deep")
            if (atEnd()) throw MiniJsonException("unexpected end")
            return when (val c = s[pos]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c in '0'..'9') num() else throw MiniJsonException("unexpected '$c' at $pos")
            }
        }

        private fun literal(word: String, v: Any?): Any? {
            if (!s.startsWith(word, pos)) throw MiniJsonException("bad literal at $pos")
            pos += word.length
            return v
        }

        private fun obj(depth: Int): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            pos++ // {
            skipWs()
            if (peek() == '}') { pos++; return out }
            while (true) {
                skipWs()
                if (peek() != '"') throw MiniJsonException("object key expected at $pos")
                val k = str()
                skipWs()
                if (peek() != ':') throw MiniJsonException("':' expected at $pos")
                pos++
                skipWs()
                out[k] = value(depth + 1)
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    '}' -> { pos++; return out }
                    else -> throw MiniJsonException("',' or '}' expected at $pos")
                }
            }
        }

        private fun arr(depth: Int): List<Any?> {
            val out = ArrayList<Any?>()
            pos++ // [
            skipWs()
            if (peek() == ']') { pos++; return out }
            while (true) {
                skipWs()
                out.add(value(depth + 1))
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    ']' -> { pos++; return out }
                    else -> throw MiniJsonException("',' or ']' expected at $pos")
                }
            }
        }

        private fun peek(): Char = if (pos < s.length) s[pos] else throw MiniJsonException("unexpected end")

        private fun str(): String {
            pos++ // opening quote
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) throw MiniJsonException("unterminated string")
                val c = s[pos++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        if (atEnd()) throw MiniJsonException("unterminated escape")
                        when (val e = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > s.length) throw MiniJsonException("bad \\u escape")
                                val hex = s.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw MiniJsonException("bad \\u escape at $pos")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw MiniJsonException("bad escape '\\$e'")
                        }
                    }
                    c < ' ' -> throw MiniJsonException("control character in string")
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): Any {
            val start = pos
            if (s[pos] == '-') pos++
            val digitsStart = pos
            while (pos < s.length && s[pos] in '0'..'9') pos++
            if (pos == digitsStart) throw MiniJsonException("digit expected at $pos")
            if (s[digitsStart] == '0' && pos - digitsStart > 1) throw MiniJsonException("leading zero at $digitsStart")
            var isInt = true
            if (pos < s.length && s[pos] == '.') {
                isInt = false
                pos++
                val f = pos
                while (pos < s.length && s[pos] in '0'..'9') pos++
                if (pos == f) throw MiniJsonException("digit expected after '.' at $pos")
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                isInt = false
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                val e = pos
                while (pos < s.length && s[pos] in '0'..'9') pos++
                if (pos == e) throw MiniJsonException("digit expected in exponent at $pos")
            }
            val text = s.substring(start, pos)
            if (isInt) text.toLongOrNull()?.let { return it }
            return text.toDoubleOrNull() ?: throw MiniJsonException("bad number '$text'")
        }
    }
}
