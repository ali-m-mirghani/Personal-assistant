package com.personal.assistant.features

/** Idea 168: every message is kept; the screen starts with the newest and shows older ones on request. */
object ChatPage {
    const val SIZE = 100

    /** How many of [total] messages are on screen after asking for more [pages] - 1 times. */
    fun shown(total: Int, pages: Int): Int = minOf(total, SIZE * pages)

    /** Pages needed for the message at [index] of [total] to be on screen. */
    fun pagesFor(total: Int, index: Int): Int = (total - index + SIZE - 1) / SIZE

    /** Index in the list of the message at [position] among those shown; the "older" button takes the first row. */
    fun row(total: Int, pages: Int, position: Int): Int = position + if (total > shown(total, pages)) 1 else 0
}
