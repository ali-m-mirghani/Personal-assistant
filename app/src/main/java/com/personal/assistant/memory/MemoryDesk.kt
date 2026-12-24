package com.personal.assistant.memory

import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.data.Conversations
import com.personal.assistant.features.Lines
import com.personal.assistant.features.Outcome
import com.personal.assistant.lang.TextNormalizer
import java.io.File
import java.time.Instant
import java.time.ZoneId

/** The user's switches for memory; SettingsStore keeps them. */
interface MemorySwitches {
    var memoryPaused: Boolean
    var memorySensitive: Boolean
    var chatSearch: Boolean
}

/** Memory of the open chat only (idea 67). */
interface ChatMemory {
    var off: Boolean
}

/** General facts about the user, one per line in about.txt. */
class About(directory: File, name: String = "about.txt") {
    private val store = Lines(File(directory, name), max = MAX)
    fun all(): List<String> = store.all()

    fun add(fact: String): Boolean = fact in all() || store.add(fact)
    fun remove(fact: String): Boolean = store.removeLast(fact)
    fun replace(index: Int, fact: String): Boolean =
        store.save(all().mapIndexed { i, old -> if (i == index) fact else old })

    fun removeIf(wanted: (String) -> Boolean): Boolean = store.save(all().filterNot(wanted))

    companion object {
        const val MAX = 200
        const val MAX_CHARS = 200
    }
}

/** The fixed phrases about memory itself (ideas 46, 67, 68, 106, 118, 119). Nothing here goes online. */
class MemoryDesk(
    private val directory: File,
    private val switches: MemorySwitches,
    private val chat: ChatMemory,
    private val chats: Conversations? = null,
    private val private: Boolean = false,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    /** Where facts are read and written: a project's own memory in its chats (idea 22). */
    private val about: About = About(directory),
    /** Whether chat search may look in the chats of this project ("" for none). */
    private val searchable: (String) -> Boolean = { true },
    private val onUndo: (() -> Unit) -> Unit = {}
) {
    private val on: Boolean get() = !switches.memoryPaused && !chat.off

    private fun rx(p: String) = Regex(p, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private fun set(vararg p: String) = p.map { TextNormalizer.normalize(it) }.toSet()

    private val remember = listOf(
        rx("^(?:تذكر|احفظ)\\s+(?:أني|اني|أنني|انني|إني)\\s+(.+)$"),
        rx("^(?:احفظ عني|تذكر عني)\\s*[:：]?\\s+(.+)$"),
        rx("^remember\\s+(?:that\\s+)?(?=i\\b|i['’]m\\b)(.+)$"),
        rx("^remember about me\\s*:?\\s+(.+)$")
    )
    private val import = rx("^(?:استورد الذاكرة|import memory)\\s*[:：]\\s*(.+)$")
    private val forget = rx("^(?:انس عني|انسى عني|forget about me)\\s+(.+)$")
    private val forgetNumber = rx("^(?:انس المعلومة|احذف المعلومة|forget fact|delete fact)\\s+(\\d{1,3})$")
    private val edit = rx("^(?:عدل المعلومة|edit fact)\\s+(\\d{1,3})\\s*(?::|إلى|الى|to)\\s*(.+)$")
    private val search = listOf(
        rx("^(?:ابحث في (?:محادثاتي|المحادثات) عن|ماذا قلت(?: لك)? عن|متى تحدثنا عن)\\s+(.+)$"),
        rx("^(?:search my chats for|what did i (?:say|tell you) about)\\s+(.+)$")
    )
    private val showAbout = set("ماذا تعرف عني", "المعلومات عني", "what do you know about me")
    private val pause = set("أوقف الذاكرة", "أوقف الذاكرة مؤقتا", "pause memory")
    private val resume = set("شغل الذاكرة", "استأنف الذاكرة", "resume memory")
    private val chatOff = set("أوقف الذاكرة لهذه المحادثة", "turn off memory for this chat")
    private val chatOn = set("شغل الذاكرة لهذه المحادثة", "turn on memory for this chat")
    private val clearAll = set("امسح الذاكرة", "امسح كل الذاكرة", "clear memory", "clear all memory")
    private val clearSensitive = set("امسح المعلومات الحساسة", "clear sensitive memory")
    private val searchOff = set("أوقف البحث في المحادثات", "turn off chat search")
    private val searchOn = set("شغل البحث في المحادثات", "turn on chat search")

    /** Why [text] may not be saved now, or null. Used for every kind of memory. */
    fun refusal(text: String, ar: Boolean): String? = when {
        private -> if (ar) "المحادثة خاصة، لم أحفظ شيئاً." else "This chat is private, nothing was saved."
        !on -> if (ar) "الذاكرة متوقفة، لم أحفظ شيئاً." else "Memory is off, nothing was saved."
        Guard.secret(text) -> if (ar) "لا أحفظ كلمات السر ولا أرقام البطاقات والهويات." else "I do not save passwords, card or identity numbers."
        !switches.memorySensitive && Guard.sensitive(text) ->
            if (ar) "هذا موضوع حساس ولم أحفظه. يمكنك تشغيل «المواضيع الحساسة» من شاشة الذاكرة."
            else "That is a sensitive topic, so I did not save it. You can switch on sensitive topics on the memory screen."
        else -> null
    }

    fun plan(text: String): Outcome? {
        val t = text.trim().trimEnd('.', '!', '؟', '?')
        if (t.isEmpty() || t.length > 6000) return null
        // Marks are dropped from the command words only; what is remembered stays as typed.
        val verbs = Regex("^\\S+(?:\\s+\\S+)?").find(t)?.value.orEmpty()
        val plain = verbs.replace(Regex("[\u064B-\u0652]"), "") + t.substring(verbs.length)
        val key = TextNormalizer.normalize(plain)
        val ar = t.any { it in '\u0600'..'\u06FF' }
        fun say(a: String, e: String, personal: Boolean = false) = Outcome.Say(if (ar) a else e, personal)
        fun done(ok: Boolean, a: String, e: String) = if (ok) say(a, e) else say("تعذّر الحفظ.", "Could not save it.")

        import.matchEntire(plain)?.let { return importCard(it.groupValues[1], ar) }
        if (plain.length > 500) return null

        remember.firstNotNullOfOrNull { it.matchEntire(plain) }?.let {
            val fact = clean(it.groupValues[1])
            refusal(fact, ar)?.let { why -> return Outcome.Say(why) }
            if (fact.length > About.MAX_CHARS) return say("المعلومة طويلة، اختصرها.", "That is too long, make it shorter.")
            val isNew = fact !in about.all()
            if (!about.add(fact)) return say("الذاكرة ممتلئة أو تعذّر الحفظ.", "Memory is full or could not be saved.")
            if (isNew) onUndo { about.remove(fact) }
            return say("سأتذكر ذلك.", "I will remember that.")
        }
        if (key in showAbout) {
            val facts = about.all()
            if (facts.isEmpty()) return say("لا أعرف عنك شيئاً بعد.", "I know nothing about you yet.")
            val head = if (on) "" else if (ar) "الذاكرة متوقفة، ولا أستعمل هذه الآن.\n" else "Memory is off; these are not used now.\n"
            return Outcome.Say(head + facts.mapIndexed { i, f -> "${i + 1}. $f" }.joinToString("\n"), personal = true)
        }
        edit.matchEntire(plain)?.let {
            val index = it.groupValues[1].toInt() - 1
            val old = about.all().getOrNull(index) ?: return say("لا معلومة بهذا الرقم.", "No fact with that number.")
            val fact = clean(it.groupValues[2]).take(About.MAX_CHARS)
            refusal(fact, ar)?.let { why -> return Outcome.Say(why) }
            val ok = about.replace(index, fact)
            if (ok) onUndo { about.replace(index, old) }
            return done(ok, "عدّلتها.", "Changed.")
        }
        forgetNumber.matchEntire(plain)?.let {
            val fact = about.all().getOrNull(it.groupValues[1].toInt() - 1)
                ?: return say("لا معلومة بهذا الرقم.", "No fact with that number.")
            return forgetCard(listOf(fact))
        }
        forget.matchEntire(plain)?.let {
            val wanted = TextNormalizer.normalize(it.groupValues[1])
            val found = about.all().filter { f -> wanted in TextNormalizer.normalize(f) }
            return if (found.isEmpty()) say("لا يوجد ما يُحذف.", "Nothing to delete.") else forgetCard(found)
        }
        if (key in pause) { switches.memoryPaused = true; return say("أوقفت الذاكرة. المحفوظ باقٍ ولن أستعمله.", "Memory paused. What is saved stays and is not used.") }
        if (key in resume) { switches.memoryPaused = false; return say("شغّلت الذاكرة.", "Memory is on.") }
        if (key in chatOff) { chat.off = true; return say("أوقفت الذاكرة لهذه المحادثة.", "Memory is off for this chat.") }
        if (key in chatOn) { chat.off = false; return say("شغّلت الذاكرة لهذه المحادثة.", "Memory is on for this chat.") }
        if (key in searchOff) { switches.chatSearch = false; return say("أوقفت البحث في المحادثات.", "Chat search is off.") }
        if (key in searchOn) { switches.chatSearch = true; return say("شغّلت البحث في المحادثات.", "Chat search is on.") }
        if (key in clearAll) {
            return Outcome.Ask(
                ToolCall(LocalToolSchemas.CLEAR_MEMORY, emptyMap()),
                if (ar) "كل ما طلبت تذكره: المعلومات عنك، والأسماء، والملاحظات المحفوظة، واختيارات الأشخاص. لا يمكن التراجع."
                else "Everything remembered: facts about you, names, saved notes and contact choices. This cannot be undone."
            )
        }
        if (key in clearSensitive) {
            val found = sensitiveItems()
            return if (found.isEmpty()) say("لا شيء حساساً محفوظاً.", "Nothing sensitive is saved.")
            else Outcome.Ask(ToolCall(LocalToolSchemas.CLEAR_SENSITIVE, emptyMap()), found.joinToString("\n"))
        }
        search.firstNotNullOfOrNull { it.matchEntire(plain) }?.let { return Outcome.Say(searchChats(it.groupValues[1], ar), personal = true) }
        return null
    }

    private fun clean(text: String) = text.replace(Regex("\\s+"), " ").trim()

    private fun forgetCard(facts: List<String>) = Outcome.Ask(
        ToolCall(LocalToolSchemas.FORGET_ABOUT, mapOf("facts" to facts.joinToString("\n"))), facts.joinToString("\n")
    )

    /** Another assistant's export: shown line by line for review; nothing is saved before the card. */
    private fun importCard(body: String, ar: Boolean): Outcome {
        refusal("", ar)?.let { return Outcome.Say(it) }
        val lines = body.lines().map { clean(it.replace(Regex("^\\s*(?:[-•*#]+|\\d{1,3}[.)])\\s*"), "")) }
            .filter { it.length in 3..About.MAX_CHARS && !it.endsWith(":") }.distinct()
        val allowed = lines.filter { refusal(it, ar) == null }.take(MAX_IMPORT)
        val left = lines.size - allowed.size
        if (allowed.isEmpty()) return Outcome.Say(if (ar) "لا سطور يمكن حفظها." else "No lines that can be saved.")
        val note = if (left == 0) "" else if (ar) "\n\n(تُرك $left: أسرار أو مواضيع حساسة أو زيادة عن $MAX_IMPORT)"
        else "\n\n($left left out: secrets, sensitive topics or above $MAX_IMPORT)"
        return Outcome.Ask(
            ToolCall(LocalToolSchemas.IMPORT_MEMORY, mapOf("facts" to allowed.joinToString("\n"))),
            allowed.joinToString("\n") { "• $it" } + note
        )
    }

    private fun sensitiveItems(): List<String> =
        (about.all() + projectMemories().flatMap { About(it.parentFile!!, it.name).all() }).distinct().filter { Guard.sensitive(it) } +
            notes().all().filter { Guard.sensitive(it.alias + " " + it.name) }.map { "${it.alias}: ${it.name}" }

    private fun projectMemories() =
        File(directory, "projects").listFiles { f -> f.name.endsWith(".memory") }?.toList().orEmpty()

    private fun notes() = PersonalMemory(File(directory, "notes.txt"), maxEntries = 200)

    /** Only for a call whose card the user confirmed. */
    fun run(call: ToolCall): Boolean? {
        val facts = (call.args["facts"] as? String).orEmpty().lines().filter { it.isNotBlank() }
        return when (call.name) {
            LocalToolSchemas.FORGET_ABOUT -> about.removeIf { it in facts }
            LocalToolSchemas.IMPORT_MEMORY -> !private && on && facts.map { about.add(it) }.all { it }
            LocalToolSchemas.CLEAR_SENSITIVE -> {
                val book = notes()
                val a = about.removeIf { Guard.sensitive(it) }
                val b = book.all().filter { Guard.sensitive(it.alias + " " + it.name) }.map { book.forget(it.alias) }.all { it }
                val c = projectMemories().map { f ->
                    About(f.parentFile!!, f.name).removeIf { Guard.sensitive(it) }
                }.all { it }
                a && b && c
            }
            LocalToolSchemas.CLEAR_MEMORY -> (CLEARED.map { File(directory, it) } + projectMemories()).map { f -> !f.exists() || f.delete() }.all { it }
            else -> null
        }
    }

    /** Looks in saved chats for messages with every word of [query]; the open chat and chats without memory are skipped. */
    private fun searchChats(query: String, ar: Boolean): String {
        if (!switches.chatSearch) return if (ar) "البحث في المحادثات متوقف." else "Chat search is off."
        if (!on) return if (ar) "الذاكرة متوقفة." else "Memory is off."
        val book = chats ?: return if (ar) "لا محادثات محفوظة." else "No saved chats."
        val words = TextNormalizer.tokens(query).map { it.removePrefix("ال") }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return if (ar) "عمّ أبحث؟" else "What should I look for?"
        val hits = ArrayList<String>()
        for (summary in book.list(archived = null).sortedByDescending { it.time }) {
            if (summary.id == book.currentId || book.meta(summary.id).noMemory ||
                !searchable(book.meta(summary.id).project)
            ) continue
            val found = book.entries(summary.id).lastOrNull { e ->
                val text = TextNormalizer.normalize(e.text)
                words.all { it in text } && search.none { it.matches(e.text.trim().trimEnd('.', '!', '؟', '?')) }
            } ?: continue
            val date = Instant.ofEpochMilli(summary.time).atZone(zone()).toLocalDate()
            val who = if (found.fromUser) (if (ar) "أنت" else "You") else "Anvo"
            hits.add("• «${summary.title}» ($date)\n  $who: ${clean(found.text).take(120)}")
            if (hits.size == 5) break
        }
        return if (hits.isEmpty()) (if (ar) "لم أجد ذلك في المحادثات المحفوظة." else "I did not find that in saved chats.")
        else hits.joinToString("\n")
    }

    companion object {
        const val MAX_IMPORT = 50
        private val CLEARED = listOf("about.txt", "memory.txt", "notes.txt", "people.txt", "phrases.txt", "ratings.txt", "missed.txt")
    }
}
