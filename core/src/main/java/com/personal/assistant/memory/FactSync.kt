package com.personal.assistant.memory

import com.personal.assistant.lang.TextNormalizer

/**
 * "Remember that …" copied between the phone and the computer. Passwords, numbers and sensitive matters
 * never travel, whatever either side keeps. Deletions do not travel either.
 */
object FactSync {
    const val LONGEST = 100
    const val BATCH = 10
    /** What one side's memory holds. Beyond it the oldest would be pushed out, so nothing is added past it. */
    const val ROOM = 50

    /** [old] is what the receiving side now says under the same word, null when it says nothing. */
    class Incoming(val fact: PersonalMemory.Fact, val old: String?)

    fun travels(fact: PersonalMemory.Fact): Boolean {
        val said = fact.alias + " " + fact.name
        return fact.alias.isNotBlank() && fact.name.isNotBlank() && fact.alias.length <= LONGEST &&
            fact.name.length <= LONGEST && !Guard.secret(said) && !Guard.sensitive(said)
    }

    fun wire(fact: PersonalMemory.Fact): Map<String, Any> = mapOf("alias" to fact.alias, "name" to fact.name)

    fun read(item: Any?): PersonalMemory.Fact? {
        val map = item as? Map<*, *> ?: return null
        fun text(key: String) = (map[key] as? String)?.replace(Regex("[\t\r\n]+"), " ")?.trim()
        return PersonalMemory.Fact(text("alias") ?: return null, text("name") ?: return null).takeIf { travels(it) }
    }

    private fun key(alias: String) = TextNormalizer.normalize(alias).removePrefix("my ")

    /** What [theirs] says that [mine] does not: new words, and words [mine] holds differently. */
    fun news(theirs: List<PersonalMemory.Fact>, mine: List<PersonalMemory.Fact>): List<Incoming> {
        val here = mine.associate { key(it.alias) to it.name }
        return theirs.filter { travels(it) }.distinctBy { key(it.alias) }
            .filter { here[key(it.alias)]?.trim() != it.name.trim() }
            .map { Incoming(it, here[key(it.alias)]) }
    }

    /** Puts [facts] into [memory]; returns how many went in. */
    fun take(memory: PersonalMemory, facts: List<PersonalMemory.Fact>): Int = news(facts, memory.all()).count {
        (it.old != null || memory.all().size < ROOM) && memory.remember(it.fact.alias, it.fact.name)
    }
}
