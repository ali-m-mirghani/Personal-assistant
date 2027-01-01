package com.personal.assistant.files

import java.nio.charset.Charset

/** The words of a Rich Text file; fonts, colours and pictures are skipped. */
object Rtf {
    private val token = Regex("\\\\'([0-9a-fA-F]{2})|\\\\([a-zA-Z]+)(-?\\d{1,10})? ?|\\\\([^a-zA-Z])|([{}])|[\r\n]+|([^\\\\{}\r\n]+)")
    private val skipped = setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "header", "footer", "object", "themedata", "datastore", "listtable")

    private class State(var skip: Boolean, var after: Int)

    fun text(bytes: ByteArray): String {
        val source = String(bytes, Charsets.ISO_8859_1)
        val page = Regex("\\\\ansicpg(\\d+)").find(source)?.groupValues?.get(1)
        val charset = runCatching { Charset.forName("windows-$page") }.getOrDefault(Charset.forName("windows-1252"))
        val out = StringBuilder()
        val pending = java.io.ByteArrayOutputStream()
        val stack = ArrayList<State>()
        var state = State(false, 1)
        // Characters that only stand in for the last \\u one.
        var drop = 0
        fun flush() {
            if (pending.size() > 0) out.append(String(pending.toByteArray(), charset))
            pending.reset()
        }
        fun put(text: String) {
            if (state.skip) return
            flush()
            out.append(text)
        }
        for (m in token.findAll(source)) {
            val (hex, word, number, symbol, brace, plain) = m.destructured
            when {
                hex.isNotEmpty() -> if (drop > 0) drop-- else if (!state.skip) pending.write(hex.toInt(16))
                word.isNotEmpty() -> when {
                    word in skipped -> state.skip = true
                    word == "par" || word == "line" || word == "row" -> put("\n")
                    word == "tab" || word == "cell" -> put("\t")
                    word == "uc" -> state.after = number.toIntOrNull() ?: 1
                    word == "u" -> {
                        number.toIntOrNull()?.let { put(((if (it < 0) it + 65536 else it).toChar()).toString()) }
                        drop = state.after
                    }
                }
                symbol.isNotEmpty() -> when (symbol) {
                    "*" -> state.skip = true
                    "\\", "{", "}" -> put(symbol)
                    "~" -> put(" ")
                }
                brace == "{" -> {
                    stack.add(state)
                    state = State(state.skip, state.after)
                }
                brace == "}" -> {
                    flush()
                    drop = 0
                    if (stack.isNotEmpty()) state = stack.removeAt(stack.lastIndex)
                }
                plain.isNotEmpty() -> {
                    val rest = plain.drop(drop)
                    drop = maxOf(drop - plain.length, 0)
                    if (rest.isNotEmpty()) put(rest)
                }
            }
        }
        flush()
        return out.toString()
    }
}
