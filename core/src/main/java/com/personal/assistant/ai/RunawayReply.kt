package com.personal.assistant.ai

/** A small model can repeat itself or run past the reply limit. Both used to end as "I did not understand". */
object RunawayReply {
    private const val TIMES = 4
    private const val MIN_LOOP = 40
    private const val MAX_UNIT = 80

    /** How many characters at the end of [text] only repeat what is just before them; 0 when it is not looping. */
    fun repeated(text: String): Int {
        for (unit in 2..MAX_UNIT) {
            val times = maxOf(TIMES, (MIN_LOOP + unit - 1) / unit)
            if (text.length < unit * times) continue
            val from = text.length - unit * times
            if ((from + unit until text.length).all { text[it] == text[it - unit] } &&
                text.substring(text.length - unit).any { it.isLetter() }
            ) {
                // Everything that repeats goes, not only what was needed to notice it.
                var start = from
                while (start > 0 && text[start - 1] == text[start - 1 + unit]) start--
                return text.length - start - unit
            }
        }
        return 0
    }

    /** The words of a reply whose JSON was never closed, without the loop; null when there are none. */
    fun salvage(raw: String): String? {
        val said = PartialReply.of(raw) ?: return null
        return said.dropLast(repeated(said)).trim().takeIf { it.isNotEmpty() }?.let { "$it…" }
    }
}
