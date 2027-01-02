package com.personal.assistant.desktop

/** Which way a piece of an answer reads: by its first letter, as in the phone's text views. */
object Direction {
    /** Null when there is no letter to tell by (a number, a sign): the window's direction stays. */
    fun rightToLeft(text: String): Boolean? {
        var i = 0
        while (i < text.length) {
            val point = text.codePointAt(i)
            when (Character.getDirectionality(point)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
                else -> i += Character.charCount(point)
            }
        }
        return null
    }
}
