package com.personal.assistant.desktop

/** Just enough JSON to talk to the model engine: maps, lists, strings, numbers, true, false, null. */
object Json {
    fun write(value: Any?): String = when (value) {
        null -> "null"
        is String -> quote(value)
        is Number, is Boolean -> value.toString()
        is Map<*, *> -> value.entries.joinToString(",", "{", "}") { quote(it.key.toString()) + ":" + write(it.value) }
        is List<*> -> value.joinToString(",", "[", "]") { write(it) }
        else -> error("Not JSON: $value")
    }

    private fun quote(text: String): String = buildString {
        append('"')
        for (c in text) when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c == '\n' -> append("\\n")
            c < ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> append(c)
        }
        append('"')
    }

    /** Throws on anything that is not JSON. */
    fun read(text: String): Any? = Reader(text).let { r -> r.value(0).also { r.space(); require(r.i == text.length) } }

    private class Reader(val s: String) {
        var i = 0
        fun space() { while (i < s.length && s[i] in " \t\r\n") i++ }

        private fun take(c: Char): Boolean {
            space()
            if (i >= s.length || s[i] != c) return false
            i++
            return true
        }

        fun value(depth: Int): Any? {
            require(depth < 64)
            space()
            if (take('{')) {
                val map = LinkedHashMap<String, Any?>()
                if (take('}')) return map
                do {
                    space()
                    val key = string()
                    require(take(':'))
                    map[key] = value(depth + 1)
                } while (take(','))
                require(take('}'))
                return map
            }
            if (take('[')) {
                val list = ArrayList<Any?>()
                if (take(']')) return list
                do list.add(value(depth + 1)) while (take(','))
                require(take(']'))
                return list
            }
            if (s.getOrNull(i) == '"') return string()
            for ((word, result) in listOf("true" to true, "false" to false, "null" to null)) {
                if (s.startsWith(word, i)) { i += word.length; return result }
            }
            val start = i
            while (i < s.length && s[i] in "+-.eE0123456789") i++
            return s.substring(start, i).toDouble()
        }

        private fun string(): String {
            require(s[i++] == '"')
            val out = StringBuilder()
            while (true) {
                val c = s[i++]
                if (c == '"') return out.toString()
                if (c != '\\') { out.append(c); continue }
                when (val e = s[i++]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    'r' -> out.append('\r')
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000c')
                    'u' -> { out.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                    else -> out.append(e)
                }
            }
        }
    }
}
