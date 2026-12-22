package com.personal.assistant.persona

import com.personal.assistant.lang.TextNormalizer
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** What the person said, then what the user answered. */
data class Pair2(val theirs: String, val mine: String, val at: Long)

data class Fingerprint(
    val myMessages: Int,
    val averageWords: Double,
    val words: List<String>,
    val slang: List<String>,
    val emojiPercent: Int,
    val emojis: List<String>,
    val greetings: List<String>,
    /** 0 very casual, 100 very formal; a rough count of markers, 50 when there are none. */
    val formality: Int,
)

/** The user's way of writing to one person. Recent messages weigh more; old ones are never dropped. */
object Style {
    private const val HALF_LIFE_MINUTES = 180.0 * 24 * 60
    private const val MIN_WEIGHT = 0.05
    private const val SAME_TURN_MINUTES = 30
    private const val REPLY_WITHIN_MINUTES = 12 * 60
    const val MIN_PAIRS = 20

    private fun words(list: String) = list.split(' ').map { TextNormalizer.normalize(it) }.toSet()

    private val STOP = words(
        "في من على الى إلى عن مع ان أن إن ما لا هو هي انا أنا انت أنت يا و او أو هذا هذه كان لو بس " +
            "the a an and or to of in on is are it i you he she we they that this for so be was me my"
    )
    private val SLANG = words(
        "هسي شنو داير دايرة كدا زول ياخ شديد قاعد عايز عايزة ازيك كده دلوقتي ايه مش عشان اوي " +
            "ابغى وش الحين مره هلق بدي شو كتير منيح gonna wanna yeah yep nope bro u ur pls thx"
    )
    private val FORMAL = words("حضرتك سيادتكم الرجاء ارجو أرجو تفضلوا الاحترام وتفضلوا please kindly dear regards sincerely")
    private val GREETINGS = listOf(
        "السلام عليكم", "سلام", "صباح الخير", "صباح النور", "مساء الخير", "مرحبا", "اهلا", "أهلا", "ازيك", "كيفك",
        "hi", "hello", "hey", "good morning", "good evening",
    ).associateBy { TextNormalizer.normalize(it) }
    private val LAUGH = Regex("ه{3,}|خخ+|\\b(lol|haha+|lmao)\\b", RegexOption.IGNORE_CASE)
    private val WORD = Regex("[\\p{L}\\p{M}]{2,}")

    private fun isEmoji(cp: Int) = cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp == 0x2B50 || cp == 0x2764

    /** Emoji as the user sees them: skin tones and joined sequences stay one item. */
    fun emojisIn(text: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        var join = false
        var previous = false
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val size = Character.charCount(cp)
            val s = text.substring(i, i + size)
            val extends = cp == 0xFE0F || cp in 0x1F3FB..0x1F3FF
            val flagHalf = cp in 0x1F1E6..0x1F1FF && previous && out.last().length == 2 &&
                out.last().codePointAt(0) in 0x1F1E6..0x1F1FF
            when {
                previous && (extends || cp == 0x200D || join || flagHalf) -> out[out.lastIndex] = out.last() + s
                isEmoji(cp) -> { out.add(s); previous = true }
                else -> previous = false
            }
            join = cp == 0x200D
            i += size
        }
        return out
    }

    fun fingerprint(messages: List<Msg>): Fingerprint {
        val mine = messages.filter { it.mine }
        val newest = mine.maxOfOrNull { it.at } ?: 0L
        val wordScore = HashMap<String, Double>()
        val slangScore = HashMap<String, Double>()
        val emojiScore = HashMap<String, Double>()
        val greetingScore = HashMap<String, Double>()
        var total = 0.0
        var length = 0.0
        var withEmoji = 0.0
        var formal = 0.0
        var casual = 0.0
        for (m in mine) {
            val w = max(MIN_WEIGHT, 0.5.pow((newest - m.at) / HALF_LIFE_MINUTES))
            total += w
            val tokens = WORD.findAll(m.text).map { it.value }.toList()
            length += w * tokens.size
            var isFormal = false
            var isCasual = LAUGH.containsMatchIn(m.text)
            for (token in tokens) {
                val n = TextNormalizer.normalize(token)
                if (n in FORMAL) isFormal = true
                if (n in SLANG) {
                    isCasual = true
                    slangScore.merge(token.lowercase(), w, Double::plus)
                } else if (n !in STOP && !LAUGH.containsMatchIn(token)) {
                    wordScore.merge(token.lowercase(), w, Double::plus)
                }
            }
            val emojis = emojisIn(m.text)
            if (emojis.isNotEmpty()) {
                withEmoji += w
                isCasual = true
                emojis.forEach { emojiScore.merge(it, w, Double::plus) }
            }
            val start = TextNormalizer.normalize(m.text.take(40))
            GREETINGS.keys.filter { start == it || start.startsWith("$it ") }.maxByOrNull { it.length }
                ?.let { greetingScore.merge(GREETINGS.getValue(it), w, Double::plus) }
            if (isFormal) formal += w
            if (isCasual) casual += w
        }
        fun top(scores: Map<String, Double>, n: Int) =
            scores.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
                .take(n).map { it.key }
        return Fingerprint(
            myMessages = mine.size,
            averageWords = if (total == 0.0) 0.0 else length / total,
            words = top(wordScore, 12),
            slang = top(slangScore, 8),
            emojiPercent = if (total == 0.0) 0 else (100 * withEmoji / total).roundToInt(),
            emojis = top(emojiScore, 6),
            greetings = top(greetingScore, 4),
            formality = if (formal + casual == 0.0) 50 else (50 + 50 * (formal - casual) / (formal + casual)).roundToInt(),
        )
    }

    private class Turn(val mine: Boolean, val start: Long, var end: Long, var text: String)

    fun pairs(messages: List<Msg>): List<Pair2> {
        val turns = ArrayList<Turn>()
        for (m in messages) {
            val last = turns.lastOrNull()
            if (last != null && last.mine == m.mine && m.at - last.end <= SAME_TURN_MINUTES) {
                last.text += "\n" + m.text
                last.end = m.at
            } else {
                turns.add(Turn(m.mine, m.at, m.at, m.text))
            }
        }
        return turns.zipWithNext()
            .filter { (a, b) -> !a.mine && b.mine && b.start - a.end <= REPLY_WITHIN_MINUTES }
            .map { (a, b) -> Pair2(a.text, b.text, b.start) }
    }
}
