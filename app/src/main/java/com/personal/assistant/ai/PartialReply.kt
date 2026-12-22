package com.personal.assistant.ai

/** Reads the text of {"reply": "..."} while the model is still writing it. Tool calls give null. */
object PartialReply {
    private val START = Regex("^\\s*(?:<think>[\\s\\S]*?</think>\\s*)?\\{\\s*\"reply\"\\s*:\\s*\"")

    fun of(raw: String): String? {
        var i = (START.find(raw) ?: return null).range.last + 1
        val out = StringBuilder()
        while (i < raw.length) {
            val c = raw[i]
            if (c == '"') break
            if (c != '\\') {
                out.append(c)
                i++
                continue
            }
            val e = raw.getOrNull(i + 1) ?: break
            if (e == 'u') {
                if (i + 6 > raw.length) break
                out.append((raw.substring(i + 2, i + 6).toIntOrNull(16) ?: break).toChar())
                i += 6
                continue
            }
            out.append(when (e) { 'n' -> '\n'; 't' -> '\t'; 'r', 'b', 'f' -> ' '; else -> e })
            i += 2
        }
        return out.toString()
    }
}
