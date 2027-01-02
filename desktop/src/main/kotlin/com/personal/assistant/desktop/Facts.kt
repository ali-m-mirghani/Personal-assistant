package com.personal.assistant.desktop

import com.personal.assistant.lang.LanguageDetector
import com.personal.assistant.memory.FactSync
import com.personal.assistant.memory.Guard
import com.personal.assistant.memory.MemoryCommand
import com.personal.assistant.memory.MemoryContext
import com.personal.assistant.memory.MemoryRules
import com.personal.assistant.memory.PersonalMemory
import java.io.File

/**
 * What the user asked the computer to remember, read by the phone's own rules. Only the model on this
 * computer is told it. Passwords and numbers are never kept, nor are sensitive matters: there is no
 * switch for those here.
 */
class Facts(file: File) {
    private val memory = PersonalMemory(file.also { it.absoluteFile.parentFile.mkdirs() })
    private var forgetting: String? = null
    private val yes = setOf("نعم", "yes")

    // The window and the phone's requests come on different threads, and both rewrite the one file.
    @Synchronized
    fun all(): List<PersonalMemory.Fact> = memory.all()

    /** What the phone may copy from here. */
    fun shared(): List<PersonalMemory.Fact> = all().filter { FactSync.travels(it) }

    /** Takes what the phone sent, by the same rules; returns how many went in. */
    @Synchronized
    fun receive(items: List<Any?>): Int = FactSync.take(memory, items.take(FactSync.BATCH).mapNotNull { FactSync.read(it) })

    @Synchronized
    fun forget(alias: String) {
        memory.forget(alias)
    }

    /** Anything else said in between withdraws the question. */
    fun cancel() {
        forgetting = null
    }

    /** The reply when [input] is about memory, null when it is something else. */
    @Synchronized
    fun handle(input: String): String? {
        val text = input.trim()
        val asked = forgetting
        cancel()
        if (asked != null && text.lowercase() in yes) return if (memory.forget(asked)) "نسيت «$asked»." else "تعذر الحذف."
        val ar = LanguageDetector.detect(text, if (Lang.english) "en" else "ar") == "ar"
        return when (val command = MemoryRules.parse(text)) {
            is MemoryCommand.Remember -> remember(command, ar)
            is MemoryCommand.Forget -> {
                val name = memory.nameOf(command.alias)
                    ?: return if (ar) "لا أحفظ شيئاً باسم «${command.alias}»." else "I have nothing saved as \"${command.alias}\"."
                forgetting = command.alias
                if (ar) "أنسى «${command.alias}: $name»؟ اكتب «نعم»." else "Forget \"${command.alias}: $name\"? Type \"yes\"."
            }
            MemoryCommand.ListAll -> memory.all().takeIf { it.isNotEmpty() }?.joinToString("\n") { "${it.alias}: ${it.name}" }
                ?: if (ar) "لا أتذكر شيئاً بعد." else "I remember nothing yet."
            null -> null
        }
    }

    /** What the model is given beside [query]; empty when there is nothing. */
    fun background(query: String): String =
        MemoryContext.build(memory.all().map { "${it.alias}: ${it.name}" }, emptyList(), query)

    private fun remember(command: MemoryCommand.Remember, ar: Boolean): String {
        val said = command.alias + " " + command.name
        if (Guard.secret(said)) return if (ar) "لا أحفظ كلمات السر ولا أرقام البطاقات والهويات." else "I do not save passwords, card or identity numbers."
        if (Guard.sensitive(said)) return if (ar) "لا أحفظ المواضيع الحساسة على الحاسوب." else "I do not save sensitive matters on the computer."
        if (!memory.remember(command.alias, command.name)) return if (ar) "تعذر الحفظ." else "Could not save."
        return if (ar) "سأتذكر: ${command.alias} = ${command.name}" else "I will remember: ${command.alias} = ${command.name}"
    }
}
