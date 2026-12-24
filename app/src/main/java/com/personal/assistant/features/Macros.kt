package com.personal.assistant.features

import com.personal.assistant.ai.DefaultRuleRouter
import com.personal.assistant.lang.TextNormalizer
import com.personal.assistant.tasks.SmartCommand
import com.personal.assistant.tasks.SmartReminders
import com.personal.assistant.tasks.TaskCommand
import com.personal.assistant.tasks.TaskRules
import java.io.File
import java.time.ZonedDateTime

/**
 * Idea 6: the user's own command for several steps, confirmed once. Each step is an ordinary command sentence,
 * read again when it runs, so "in an hour" counts from then. A WhatsApp step still ends at its own preview.
 */
class Macros(directory: File, private val clock: () -> ZonedDateTime = { ZonedDateTime.now() }) {
    data class Macro(val name: String, val steps: List<String>)

    /** The order the steps run in: what stays inside Anvo first, a message preview last. */
    enum class Kind { LOCAL, DEVICE, MESSAGE }

    sealed interface Command {
        data class Run(val macro: Macro) : Command
        data class Say(val text: String) : Command
    }

    private val file = Lines(File(directory, "macros.txt"), max = MAX)

    fun all(): List<Macro> = file.all().mapNotNull { line ->
        val p = line.split('\t')
        if (p.size == 2) Macro(p[0], split(p[1])) else null
    }

    private fun split(steps: String) = steps.split('؛', ';').map { it.trim() }.filter { it.isNotEmpty() }

    private fun key(name: String) = TextNormalizer.normalize(name.trim().trimEnd('.', '!', '؟', '?'))

    /** Null when [step] is not something a macro may do. */
    fun kind(step: String): Kind? {
        val now = clock()
        val smart = SmartReminders.parse(step, now)
        if (smart != null) return if (smart is SmartCommand.Add) Kind.LOCAL else null
        val task = TaskRules.parse(step, now)
        if (task != null) return if (task is TaskCommand.Add) Kind.LOCAL else null
        if (routine.matches(step)) return Kind.LOCAL
        return when (DefaultRuleRouter.match(step)?.name) {
            "set_alarm", "set_timer", "open_app", "navigate_to" -> Kind.DEVICE
            "send_whatsapp_message" -> Kind.MESSAGE
            else -> null
        }
    }

    /** Null when [text] is not about macros. */
    fun plan(text: String, private: Boolean = false): Command? {
        val t = text.trim()
        val ar = t.any { it in '\u0600'..'\u06FF' }
        fun say(a: String, e: String) = Command.Say(if (ar) a else e)
        if (private && (create.matches(t) || drop.matches(t))) {
            return say("المحادثة الخاصة لا تحفظ شيئاً.", "A private chat saves nothing.")
        }
        create.matchEntire(t)?.let { m ->
            val name = m.groupValues[1].trim()
            val steps = split(m.groupValues[2])
            if (DefaultRuleRouter.match(name) != null) return say("هذا الاسم أمر موجود.", "That name is already a command.")
            if (steps.isEmpty() || steps.size > MAX_STEPS) return say("اكتب من خطوة إلى $MAX_STEPS.", "Give 1 to $MAX_STEPS steps.")
            val bad = steps.firstOrNull { kind(it) == null }
            if (bad != null) return say("لا أستطيع تنفيذ هذه الخطوة ضمن أمر: $bad", "A command cannot run this step: $bad")
            if (steps.count { kind(it) == Kind.MESSAGE } > 1) return say("رسالة واحدة في كل أمر.", "One message per command.")
            val rest = all().filterNot { key(it.name) == key(name) }
            if (rest.size >= MAX) return say("بلغت الحد ($MAX).", "Limit reached ($MAX).")
            val saved = file.save((rest + Macro(name, steps)).map { "${it.name.replace('\t', ' ')}\t${it.steps.joinToString("؛").replace('\t', ' ')}" })
            return if (saved) say("حفظت الأمر «$name». اكتب اسمه لتشغيله.", "Saved \"$name\". Type its name to run it.")
            else say("تعذّر الحفظ.", "Could not save.")
        }
        if (key(t) in list) {
            val all = all()
            return if (all.isEmpty()) say("لا أوامر محفوظة.", "No saved commands.")
            else Command.Say(all.joinToString("\n") { "• ${it.name}: ${it.steps.joinToString("؛ ")}" })
        }
        drop.matchEntire(t)?.let { m ->
            val rest = all().filterNot { key(it.name) == key(m.groupValues[1]) }
            if (rest.size == all().size) return say("لا يوجد أمر بهذا الاسم.", "No command by that name.")
            file.save(rest.map { "${it.name}\t${it.steps.joinToString("؛")}" })
            return say("حذفت الأمر.", "Command deleted.")
        }
        return all().firstOrNull { key(it.name) == key(t) }?.let { Command.Run(it) }
    }

    /** The steps in the order they run. */
    fun ordered(steps: List<String>): List<String> = steps.sortedBy { kind(it)?.ordinal ?: Int.MAX_VALUE }

    private companion object {
        const val MAX = 20
        const val MAX_STEPS = 6
        fun rx(p: String) = Regex(p, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val create = rx("^(?:أنشئ أمر|انشئ امر|create command)\\s+([^:\\n]+?)\\s*:\\s*(.+)$")
        val drop = rx("^(?:احذف أمر|احذف امر|delete command)\\s+(.+)$")
        val routine = rx("^(?:شغل روتين|شغّل روتين|روتين|run routine|routine)\\s+.+$")
        val list by lazy { setOf("أوامري", "my commands").map { TextNormalizer.normalize(it) }.toSet() }
    }
}
