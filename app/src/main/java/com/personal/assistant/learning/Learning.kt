package com.personal.assistant.learning

import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.data.MiniJson
import com.personal.assistant.features.Lines
import com.personal.assistant.features.Outcome
import com.personal.assistant.lang.TextNormalizer
import com.personal.assistant.memory.Guard
import java.io.File

/** The user's switches for learning; SettingsStore keeps them. */
interface LearningSwitches {
    var logMisunderstood: Boolean
    var askRating: Boolean
}

enum class Reason { NONE, WRONG, LONG, MISSED }

/**
 * What Anvo learns, all on the phone (ideas 9, 32 and 63).
 * phrases.txt: what the user says, what they mean. ratings.txt: millis, up or down, reason, question, answer.
 * missed.txt: commands that were not understood, kept only when the user switched that on.
 */
class Learning(directory: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val phrases = Lines(File(directory, "phrases.txt"), max = 200)
    private val ratings = Lines(File(directory, "ratings.txt"), max = 300)
    private val missed = Lines(File(directory, "missed.txt"), max = 300)

    private fun key(text: String) = TextNormalizer.normalize(text)
    private fun flat(text: String, max: Int) = text.replace(Regex("<\\||\\|>|/(?:no_)?think"), " ")
        .replace(Regex("[\\s\\p{Cc}]+"), " ").trim().take(max)

    fun pairs(): List<Pair<String, String>> = phrases.all().mapNotNull { line ->
        line.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] }
    }

    /** The command the user taught for exactly this message, or null. Applied once, never chained. */
    fun meaning(text: String): String? {
        val wanted = key(text)
        if (wanted.isEmpty()) return null
        return pairs().firstOrNull { key(it.first) == wanted }?.second
    }

    fun teach(said: String, meant: String): Boolean {
        val rest = phrases.all().filterNot { key(it.substringBefore('\t')) == key(said) }
        return phrases.save((rest + "${flat(said, 80)}\t${flat(meant, 200)}").takeLast(200))
    }

    fun rate(up: Boolean, reason: Reason, question: String, answer: String): Boolean {
        if (Guard.secret("$question $answer")) return false
        val q = flat(question, 120)
        // A second rating of the same answer replaces the first.
        val rest = ratings.all().filterNot { it.split('\t').let { p -> p.size == 5 && p[3] == q && p[4] == flat(answer, 120) } }
        return ratings.save((rest + "${clock()}\t${if (up) "up" else "down"}\t${reason.name}\t$q\t${flat(answer, 120)}").takeLast(300))
    }

    /** A short note for the on-device model, from ratings of questions like [query]. */
    fun context(query: String, sensitive: Boolean): String {
        val rows = ratings.all().map { it.split('\t') }.filter { it.size == 5 }
            .filter { sensitive || !Guard.sensitive(it[3] + " " + it[4]) }
        val out = ArrayList<String>()
        if (rows.takeLast(20).count { it[2] == Reason.LONG.name } >= 2) out.add("- The user prefers short replies.")
        val words = TextNormalizer.tokens(query).filter { it.length > 3 }.toSet()
        val near = rows.asReversed().map { r -> r to TextNormalizer.tokens(r[3]).count { it in words } }
            .filter { it.second >= 1 }.maxByOrNull { it.second }?.first
        if (near != null) {
            val what = when {
                near[1] == "up" -> "The user liked this reply"
                near[2] == Reason.MISSED.name -> "This reply missed what the user meant"
                near[2] == Reason.LONG.name -> "This reply was too long"
                else -> "The user marked this reply as bad"
            }
            out.add("- $what, to \"${near[3].take(60)}\": ${near[4].take(80)}")
        }
        return if (out.isEmpty()) "" else "\n" + out.joinToString("\n")
    }

    fun missedCommand(text: String) {
        val line = flat(text, 200)
        if (line.isEmpty() || Guard.secret(line) || Guard.sensitive(line) || line in missed.all()) return
        missed.save((missed.all() + line).takeLast(300))
    }

    fun missedAll(): List<String> = missed.all()

    /** Lines in the shape of eval/commands.jsonl; "tool" is left for whoever adds the rule. */
    fun missedJsonl(): String = missed.all().mapIndexed { i, text ->
        val lang = if (text.any { it in '\u0600'..'\u06FF' }) "ar" else "en"
        MiniJson.stringify(linkedMapOf("id" to i + 1, "lang" to lang, "dialect" to "", "text" to text, "tool" to "", "args" to emptyMap<String, Any>()))
    }.joinToString("") { it + "\n" }

    fun summary(ar: Boolean): String {
        val learned = pairs().map { "• «${it.first}» ← ${it.second}" }
        val rows = ratings.all().map { it.split('\t') }.filter { it.size == 5 }
        val up = rows.count { it[1] == "up" }
        if (learned.isEmpty() && rows.isEmpty()) return if (ar) "لم أتعلم شيئاً بعد." else "I have not learned anything yet."
        val head = if (ar) "التقييمات: $up جيد و${rows.size - up} غير جيد" else "Ratings: $up good, ${rows.size - up} bad"
        return (listOf(head) + learned).joinToString("\n")
    }

    fun clear(): Boolean = listOf(phrases, ratings, missed).map { it.save(emptyList()) }.all { it }
}

/** The fixed phrases of this batch. */
class LearningDesk(
    private val learning: Learning,
    /** The message before this one, for "I meant ...". */
    private val previous: String?,
    /** Why something may not be saved now, or null. */
    private val refusal: (String, Boolean) -> String?,
    private val crashes: CrashLog?,
    /** Hands a file (name, content) to the share sheet. */
    private val share: ((String, String) -> Boolean)?
) {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private val teach = listOf(
        rx("^(?:لما|عندما|إذا|اذا) (?:أقول|اقول|قلت) (.+?) (?:أقصد|اقصد|فأنا أقصد|يعني) (.+)$"),
        rx("^when i say (.+?),? i mean (.+)$")
    )
    private val meant = rx("^(?:قصدت|أنا أقصد|كنت أقصد|i meant)\\s*:?\\s+(.+)$")
    private fun set(vararg p: String) = p.map { TextNormalizer.normalize(it) }.toSet()
    private val show = set("ماذا تعلمت", "ماذا تعلمت مني", "what have you learned")
    private val clear = set("امسح ما تعلمته", "clear what you learned")
    private val export = set("صدر الأوامر غير المفهومة", "export misunderstood commands")
    private val report = set("تقرير الأعطال", "شارك تقرير الأعطال", "crash report", "share crash report")

    fun plan(text: String): Outcome? {
        val t = text.trim().trimEnd('.', '!', '؟', '?').replace(Regex("\\s+"), " ")
        if (t.isEmpty() || t.length > 400) return null
        val key = TextNormalizer.normalize(t)
        val ar = t.any { it in '\u0600'..'\u06FF' }
        fun say(a: String, e: String) = Outcome.Say(if (ar) a else e)
        fun card(said: String, meaning: String): Outcome {
            refusal("$said $meaning", ar)?.let { return Outcome.Say(it) }
            if (TextNormalizer.normalize(said) == TextNormalizer.normalize(meaning) || said.length > 80) {
                return say("لا أستطيع تعلّم هذا.", "I cannot learn that.")
            }
            return Outcome.Ask(
                ToolCall(LocalToolSchemas.LEARN_PHRASE, mapOf("said" to said, "meant" to meaning)),
                if (ar) "عندما تقول «$said» أنفّذ: $meaning" else "When you say “$said” I will run: $meaning"
            )
        }
        teach.firstNotNullOfOrNull { it.matchEntire(t) }?.let {
            return card(it.groupValues[1].trim('«', '»', '"'), it.groupValues[2].trim('«', '»', '"'))
        }
        meant.matchEntire(t)?.let {
            val before = previous?.trim()
            return if (before.isNullOrEmpty()) say("لا رسالة سابقة أصححها.", "There is no earlier message to correct.")
            else card(before, it.groupValues[1])
        }
        if (key in show) return Outcome.Say(learning.summary(ar), personal = true)
        if (key in clear) return Outcome.Ask(
            ToolCall(LocalToolSchemas.CLEAR_LEARNED, emptyMap()),
            if (ar) "العبارات والتقييمات والأوامر غير المفهومة." else "Phrases, ratings and misunderstood commands."
        )
        if (key in export) {
            val all = learning.missedAll()
            return if (all.isEmpty()) say("لا أوامر محفوظة. فعّل حفظها من شاشة الذاكرة.", "Nothing saved. Switch it on in the memory screen.")
            else Outcome.Ask(ToolCall(LocalToolSchemas.EXPORT_MISSED, emptyMap()), all.takeLast(30).joinToString("\n"))
        }
        if (key in report) {
            val body = crashes?.report().orEmpty()
            return if (body.isEmpty()) say("لا أعطال مسجلة.", "No crashes recorded.")
            else Outcome.Ask(ToolCall(LocalToolSchemas.SHARE_CRASH, emptyMap()), body.take(1500))
        }
        return null
    }

    /** Only for a call whose card the user confirmed. Null when it is not one of these. */
    fun run(call: ToolCall): Boolean? {
        fun arg(name: String) = call.args[name] as? String ?: ""
        return when (call.name) {
            LocalToolSchemas.LEARN_PHRASE -> learning.teach(arg("said"), arg("meant"))
            LocalToolSchemas.CLEAR_LEARNED -> learning.clear()
            LocalToolSchemas.EXPORT_MISSED -> share?.invoke("anvo-commands.jsonl", learning.missedJsonl()) == true
            LocalToolSchemas.SHARE_CRASH -> share?.invoke("anvo-crashes.txt", crashes?.report().orEmpty()) == true
            else -> null
        }
    }
}
