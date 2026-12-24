package com.personal.assistant.data

/** The limit on saved conversations (idea 112): a count and a warning, never a deletion. */
object ChatLimit {
    val OPTIONS = listOf(100, 150, 200)

    enum class State { OK, NEAR, FULL }

    /** NEAR from nine tenths of the limit. */
    fun state(count: Int, limit: Int): State = when {
        count >= limit -> State.FULL
        count * 10 >= limit * 9 -> State.NEAR
        else -> State.OK
    }

    /** The next bigger limit, or null at the largest. */
    fun raised(limit: Int): Int? = OPTIONS.firstOrNull { it > limit }
}
