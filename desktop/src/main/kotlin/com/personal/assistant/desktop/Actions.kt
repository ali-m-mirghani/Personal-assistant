package com.personal.assistant.desktop

import java.awt.Desktop
import java.io.File
import java.time.LocalDateTime

/**
 * Things done on this computer. Only words typed here make one ([parse]) — never a model's answer or the
 * phone — and [run] is called only after the user agreed to exactly what [question] shows.
 */
sealed class Action {
    abstract fun question(): String
    abstract fun run(): String

    data class Site(val address: String) : Action() {
        override fun question() = "أفتح هذا الموقع في المتصفح؟\n$address"
        override fun run(): String {
            Desktop.getDesktop().browse(java.net.URI(address))
            return "فتحته."
        }
    }

    data class Open(val file: File) : Action() {
        override fun question(): String {
            val runs = file.extension.lowercase() in PROGRAMS
            return (if (runs) "تنبيه: هذا برنامج وسيعمل على حاسوبك.\n" else "") + "أفتح هذا؟\n${file.absolutePath}"
        }

        override fun run(): String {
            Desktop.getDesktop().open(file)
            return "فتحته."
        }
    }

    data class Find(val name: String, val root: File) : Action() {
        override fun question() = "أبحث عن «$name» في أسماء الملفات داخل:\n${root.absolutePath}"
        override fun run(): String {
            val found = root.walkTopDown().maxDepth(6)
                .onEnter { it == root || !(it.isHidden || it.name.startsWith(".") || it.name == "AppData" || it.name == "node_modules") }
                .filter { it != root && it.name.contains(name, ignoreCase = true) }
                .take(20).map { it.absolutePath }.toList()
            return if (found.isEmpty()) "لم أجد شيئاً." else found.joinToString("\n")
        }
    }

    data class Read(val file: File) : Action() {
        override fun question() = "أقرأ هذا الملف وأعرض أوله هنا؟\n${file.absolutePath}"
        override fun run(): String {
            if (file.length() > 1_000_000) return "الملف أكبر من أن يُعرض هنا."
            val text = file.readText()
            if ('\u0000' in text) return "ليس ملفاً نصياً."
            return text.take(3000) + if (text.length > 3000) "\n…" else ""
        }
    }

    companion object {
        private val PROGRAMS = setOf("exe", "bat", "cmd", "com", "msi", "ps1", "vbs", "js", "jar", "lnk", "scr", "reg", "hta", "wsf")
        private val open = listOf("افتح ", "شغل ", "شغّل ", "open ", "run ")
        private val find = listOf("ابحث عن ملف ", "ابحث عن مجلد ", "find file ", "find folder ")
        private val read = listOf("اقرأ ملف ", "اقرا ملف ", "read file ")
        private val address = Regex("""(https?://)?([a-z0-9-]+\.)+[a-z]{2,}([/?#]\S*)?""", RegexOption.IGNORE_CASE)

        private fun after(text: String, starts: List<String>): String? =
            starts.firstOrNull { text.startsWith(it, ignoreCase = true) }?.let { text.drop(it.length).trim().trim('"') }
                ?.takeIf { it.isNotEmpty() }

        /**
         * The action [input] asks for, or null: then it is an ordinary message. [apps] are the installed
         * programs' shortcuts by name.
         */
        fun parse(input: String, home: File, apps: Map<String, File>): Action? {
            val text = input.trim()
            after(text, find)?.let { return Find(it, home) }
            after(text, read)?.let { name -> return existing(name, home)?.takeIf { it.isFile }?.let { Read(it) } }
            val target = after(text, open) ?: return null
            existing(target, home)?.let { return Open(it) }
            // An installed program by its name, or by a part of it that only one program has.
            val wanted = target.lowercase()
            (apps.entries.firstOrNull { it.key.lowercase() == wanted }?.value
                ?: apps.filterKeys { wanted in it.lowercase() }.values.singleOrNull())?.let { return Open(it) }
            if (!address.matches(target)) return null
            return Site(if (target.startsWith("http", ignoreCase = true)) target else "https://$target")
        }

        /** A full path, or one inside the user's folder. */
        private fun existing(name: String, home: File): File? {
            val direct = File(name)
            val file = if (direct.isAbsolute) direct else File(home, name)
            return file.takeIf { it.exists() }
        }

        /** The Start menu's shortcuts: what Windows itself lists as programs. Empty elsewhere. */
        fun installedApps(): Map<String, File> = listOfNotNull(System.getenv("ProgramData"), System.getenv("APPDATA"))
            .map { File(it, "Microsoft/Windows/Start Menu/Programs") }
            .flatMap { folder -> folder.walkTopDown().filter { it.extension.equals("lnk", ignoreCase = true) }.toList() }
            .associateBy { it.nameWithoutExtension }

        /** What was asked and what the user decided, kept on this computer. */
        fun note(log: File, action: Action, agreed: Boolean) {
            runCatching {
                log.absoluteFile.parentFile.mkdirs()
                log.appendText("${LocalDateTime.now()}  ${if (agreed) "وافق" else "رفض"}  ${action.question().replace('\n', ' ')}\n")
            }
        }
    }
}
