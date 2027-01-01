package com.personal.assistant.net

import com.personal.assistant.memory.Guard

/**
 * Idea 99: what may leave the phone. Rules and word lists on the phone only: they catch the usual ways of
 * writing these things, not every way.
 */
object PrivacyFilter {
    enum class Kind(val ar: String, val en: String) {
        SECRET("سر", "secret"), EMAIL("بريد", "email"), PHONE("هاتف", "phone"), PLACE("موقع", "location"),
        ADDRESS("عنوان", "address"), NAME("شخص", "person"), PRIVATE("معلومة خاصة", "private detail")
    }

    /** [masked] is what may be sent. [values] puts the hidden words back into a reply, on the phone. */
    class Scan(val masked: String, val kinds: List<Kind>, private val values: Map<String, String>) {
        val secret get() = Kind.SECRET in kinds
        val clean get() = kinds.isEmpty()
        fun restore(reply: String) = values.entries.fold(reply) { r, e -> r.replace(e.key, e.value) }
        fun names(arabic: Boolean) = kinds.distinct().joinToString(if (arabic) "، " else ", ") { if (arabic) it.ar else it.en }
    }

    /** Patterns are folded like the text they search; see [fold]. */
    private fun rx(p: String) = Regex(p.replace(Regex("[أإآ]"), "ا").replace('ى', 'ي').replace('ة', 'ه'), RegexOption.IGNORE_CASE)

    private const val KEYWORD = "(?<![a-z])(?:كلمة السر|كلمة المرور|الرقم السري|رمز التحقق|رمز الدخول|رمز القفل|باسورد|" +
        "password|passcode|otp|pin|cvv|api[ _-]?key|secret|token)"
    private const val ID_WORD = "(?:الرقم الوطني|الرقم القومي|رقم الهويه|رقم الجواز|رقم الحساب|رقم البطاقه|" +
        "national id|id number|passport(?: number| no)?|account number)"

    private val secrets = listOf(
        rx("$KEYWORD(?:\\s*(?:[:=]|\\bis\\b|هي|هو)\\s*\\S{3,}|\\s+\\S*\\d\\S*)"),
        rx("$ID_WORD\\D{0,12}[a-z]{0,2}\\d[\\d \\-]{4,}"),
        rx("(?:sk-|ghp_|github_pat_|hf_|xox[bp]-)[a-z0-9_\\-]{8,}|AIza[0-9a-z_\\-]{20,}|bearer\\s+[a-z0-9._\\-]{16,}"),
        rx("[?&](?:token|key|api_key|apikey|secret|password|sig|signature|access_token)=[^&\\s]+"),
        rx("\\b[a-z]{2}\\d{2}(?: ?[a-z0-9]{4}){2,7}(?: ?[a-z0-9]{1,3})?\\b"),
        rx("(?<!\\d)[23]\\d{13}(?!\\d)"),
    )
    private val card = rx("(?<!\\d)\\d(?:[ \\-]?\\d){12,18}(?!\\d)")
    private val email = rx("[a-z0-9._%+\\-]+@[a-z0-9.\\-]+\\.[a-z]{2,}")
    private val place = rx("(?<![\\d.])-?\\d{1,2}\\.\\d{3,}\\s*,\\s*-?\\d{1,3}\\.\\d{3,}")
    private val phone = rx("(?<![\\w.])\\+?\\(?\\d(?:[ \\-()]{0,2}\\d){7,14}(?![\\w.])")
    private val date = rx("\\d{4}-\\d{1,2}-\\d{1,2}.*")
    private val address = listOf(
        rx("(?<![\\p{L}])(?:شارع|عماره|برج|حي)\\s+[^\\s،,.؟?]+(?:\\s+(?:رقم\\s+)?\\d+)?"),
        rx("\\b\\d+[a-z]?,? (?:[a-z']+ ){1,3}(?:street|st|avenue|ave|road|rd)\\b"),
    )
    private val sentence = rx("[^.!?؟\\n]+")
    private val personal = rx(
        "(?<![\\p{L}])(?:انا|عندي|لدي|اني|مصاب|زوجتي|زوجي|ابني|بنتي|ابنتي|امي|ابي|اخي|اختي|i|i'm|my|me)(?![\\p{L}'])"
    )
    private val family = rx("طلاق|طلقت|حامل|divorce|pregnan|ديون|راتبي|مرضي")

    /** Same length as [text], so positions found here are positions in [text]. */
    private fun fold(text: String) = String(CharArray(text.length) { i ->
        when (val c = text[i]) {
            'أ', 'إ', 'آ' -> 'ا'
            'ى' -> 'ي'
            'ة' -> 'ه'
            in '٠'..'٩' -> '0' + (c - '٠')
            in '۰'..'۹' -> '0' + (c - '۰')
            else -> c.lowercaseChar()
        }
    })

    private fun luhn(digits: String): Boolean {
        var sum = 0
        digits.reversed().forEachIndexed { i, c ->
            var d = c - '0'
            if (i % 2 == 1) { d *= 2; if (d > 9) d -= 9 }
            sum += d
        }
        return sum % 10 == 0
    }

    private class Span(val range: IntRange, val kind: Kind)

    /** [known] are people's names (contacts, memory). */
    fun scan(text: String, known: List<String> = emptyList(), arabic: Boolean = false): Scan {
        val folded = fold(text)
        val spans = ArrayList<Span>()
        fun add(range: IntRange, kind: Kind) {
            if (spans.none { it.range.first <= range.last && range.first <= it.range.last }) spans.add(Span(range, kind))
        }
        fun all(r: Regex, kind: Kind) = r.findAll(folded).forEach { add(it.range, kind) }

        secrets.forEach { all(it, Kind.SECRET) }
        card.findAll(folded).filter { m -> luhn(m.value.filter { it.isDigit() }) }.forEach { add(it.range, Kind.SECRET) }
        all(email, Kind.EMAIL)
        all(place, Kind.PLACE)
        phone.findAll(folded).filterNot { date.matches(it.value) }.forEach { add(it.range, Kind.PHONE) }
        address.forEach { all(it, Kind.ADDRESS) }
        // Full names first, then first names.
        val names = known.map { fold(it.trim()) }.filter { it.length >= 3 }
        (names + names.map { it.substringBefore(' ') }.filter { it.length >= 3 && it !in NOT_NAMES })
            .distinct().sortedByDescending { it.length }.forEach { name ->
                Regex("(?<![\\p{L}])[ولب]?(${Regex.escape(name)})(?![\\p{L}])").findAll(folded)
                    .forEach { add(it.groups[1]!!.range, Kind.NAME) }
            }
        // A sentence about the writer or their family with a sensitive matter in it is hidden whole.
        sentence.findAll(folded).forEach { m ->
            val s = m.value
            if (personal.containsMatchIn(s) && (family.containsMatchIn(s) || Guard.sensitive(text.substring(m.range)))) {
                if (spans.none { it.kind == Kind.SECRET && it.range.first in m.range }) {
                    spans.removeAll { it.range.first in m.range }
                    add(m.range, Kind.PRIVATE)
                }
            }
        }

        spans.sortBy { it.range.first }
        val values = LinkedHashMap<String, String>()
        val counts = HashMap<Kind, Int>()
        val out = StringBuilder()
        var at = 0
        for (s in spans) {
            val original = text.substring(s.range)
            val label = if (arabic) s.kind.ar else s.kind.en
            val tag = if (s.kind == Kind.SECRET) "[$label]" else values.entries.firstOrNull { it.value == original }?.key
                ?: "[$label ${counts.merge(s.kind, 1, Int::plus)}]".also { values[it] = original }
            out.append(text, at, s.range.first).append(tag)
            at = s.range.last + 1
        }
        out.append(text.substring(at))
        return Scan(out.toString(), spans.map { it.kind }, values)
    }

    /** First words of contact names that are ordinary words. */
    private val NOT_NAMES = setOf("عبد", "ابو", "ام", "دكتور", "مهندس", "استاذ", "the", "dr.", "mr.", "new")
}
