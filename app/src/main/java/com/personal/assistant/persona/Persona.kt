package com.personal.assistant.persona

import com.personal.assistant.data.MiniJson

/** One message of a chat with a person; [mine] means the user wrote it. */
data class Msg(val at: Long, val mine: Boolean, val text: String)

data class Person(
    val id: String,
    val name: String,
    val relation: String = "",
    val notes: String = "",
    val messages: List<Msg> = emptyList(),
) {
    fun toJson(): ByteArray = MiniJson.stringify(
        mapOf(
            "version" to 1,
            "name" to name,
            "relation" to relation,
            "notes" to notes,
            "messages" to messages.map { listOf(it.at, if (it.mine) 1 else 0, it.text) },
        )
    ).toByteArray(Charsets.UTF_8)

    companion object {
        /** Throws when the bytes are not a person record. */
        fun fromJson(id: String, bytes: ByteArray): Person {
            val o = MiniJson.parse(String(bytes, Charsets.UTF_8)) as Map<*, *>
            require(o["version"] == 1L) { "unknown version" }
            return Person(
                id, o["name"] as String, o["relation"] as String, o["notes"] as String,
                (o["messages"] as List<*>).map {
                    val m = it as List<*>
                    Msg(m[0] as Long, m[1] == 1L, m[2] as String)
                },
            )
        }
    }
}

/**
 * Adds only what is new. The same line twice in one minute ("ok", "ok") is kept twice, and importing the same
 * file again adds nothing.
 */
fun mergeMessages(old: List<Msg>, new: List<Msg>): List<Msg> {
    val have = old.groupingBy { it }.eachCount().toMutableMap()
    val added = new.filter {
        val left = have[it] ?: 0
        if (left > 0) have[it] = left - 1
        left == 0
    }
    return (old + added).sortedBy { it.at } // stable: lines of the same minute keep their order
}
