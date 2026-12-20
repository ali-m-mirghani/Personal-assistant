package com.personal.assistant.contacts

import com.personal.assistant.lang.TextNormalizer
import com.personal.assistant.lang.Transliterator

data class ContactEntry(
    val contactId: Long,
    val displayName: String,
    val number: String,
    val label: String = ""
)

/** Where contacts come from. The Android implementation is [ContactResolver]. */
interface ContactSource {
    fun hasPermission(): Boolean
    fun loadAll(): List<ContactEntry>
}

/** How a contact was matched. [TRANSLITERATED] is the only kind that must never be auto-selected. */
enum class MatchKind { EXACT, TOKENS, TRANSLITERATED }

data class ContactMatch(val entry: ContactEntry, val kind: MatchKind)

/** What to do with a match list (section 5, phase 3). */
sealed interface ContactDecision {
    object NotFound : ContactDecision
    data class Single(val match: ContactMatch) : ContactDecision
    /** Several results, or a single result found only through name conversion: ask the user. */
    data class Choose(val matches: List<ContactMatch>, val onlyTransliterated: Boolean) : ContactDecision
}

/** Local, in-memory name matching. Pure Kotlin, so it is unit-tested on the JVM. */
object ContactMatcher {

    private val selfWords: Set<String> = listOf(
        "نفسي", "لنفسي", "أنا", "المحفوظات", "myself", "me", "note to self", "self", "to myself"
    ).map { TextNormalizer.normalize(it) }.toSet()

    /** «نفسي» وأخواتها: the query refers to the user's own saved number. */
    fun isSelfReference(query: String): Boolean = TextNormalizer.normalize(query) in selfWords

    fun match(entries: List<ContactEntry>, query: String): List<ContactMatch> {
        val q = TextNormalizer.normalize(query)
        if (q.isEmpty()) return emptyList()
        val qTokens = q.split(' ')

        val out = ArrayList<ContactMatch>()
        for (e in entries) {
            val n = TextNormalizer.normalize(e.displayName)
            if (n.isEmpty()) continue
            val nTokens = n.split(' ')
            val kind = when {
                n == q -> MatchKind.EXACT
                nTokens.containsAll(qTokens) -> MatchKind.TOKENS
                crossScriptMatch(qTokens, nTokens) -> MatchKind.TRANSLITERATED
                else -> null
            }
            if (kind != null) out.add(ContactMatch(e, kind))
        }
        return dedupe(out).sortedBy { it.kind.ordinal }
    }

    /**
     * Every query token must have a name token written in the other script with the same skeleton.
     * Same-script near-misses ("Ali" and "Alia") are not matches.
     */
    private fun crossScriptMatch(query: List<String>, name: List<String>): Boolean =
        query.isNotEmpty() && query.all { qt ->
            val qArabic = qt.any { TextNormalizer.isArabicLetter(it) }
            val qSkeleton = Transliterator.skeletonToken(qt)
            qSkeleton.isNotEmpty() && name.any { nt ->
                nt.any { TextNormalizer.isArabicLetter(it) } != qArabic &&
                    Transliterator.skeletonToken(nt) == qSkeleton
            }
        }

    /** The same person's number saved twice (different spacing) is shown once. */
    private fun dedupe(matches: List<ContactMatch>): List<ContactMatch> {
        val seen = HashSet<String>()
        return matches.filter { seen.add(it.entry.contactId.toString() + ":" + it.entry.number.filter { c -> c.isDigit() }) }
    }

    fun decide(matches: List<ContactMatch>): ContactDecision = when {
        matches.isEmpty() -> ContactDecision.NotFound
        matches.size == 1 && matches[0].kind != MatchKind.TRANSLITERATED -> ContactDecision.Single(matches[0])
        else -> ContactDecision.Choose(matches, matches.all { it.kind == MatchKind.TRANSLITERATED })
    }
}
