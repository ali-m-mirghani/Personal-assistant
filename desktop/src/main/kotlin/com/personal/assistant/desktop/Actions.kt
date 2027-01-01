package com.personal.assistant.desktop

import java.awt.Desktop
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Things done on this computer. Only words typed here make one ([parse]) — never a model's answer or the
 * phone — and [run] is called only after the user agreed to exactly what [question] shows.
 */
sealed class Action {
    /** What is about to happen, in words. */
    abstract fun question(): String
    /** The address, path or command it happens to, shown as it is, left to right. */
    abstract val exact: String
    abstract fun run(): String

    data class Site(val address: String) : Action() {
        override fun question() = "أفتح هذا الموقع في المتصفح؟"
        override val exact get() = address
        override fun run(): String {
            Desktop.getDesktop().browse(java.net.URI(address))
            return "فتحته."
        }
    }

    data class Open(val file: File) : Action() {
        override fun question(): String {
            val runs = file.extension.lowercase() in PROGRAMS
            return (if (runs) "تنبيه: هذا برنامج وسيعمل على حاسوبك.\n" else "") + "أفتح هذا؟"
        }

        override val exact get() = file.absolutePath

        override fun run(): String {
            Desktop.getDesktop().open(file)
            return "فتحته."
        }
    }

    data class Find(val name: String, val root: File) : Action() {
        override fun question() = "أبحث عن «$name» في أسماء الملفات داخل هذا المجلد؟"
        override val exact get() = root.absolutePath
        override fun run(): String {
            val found = root.walkTopDown().maxDepth(6)
                .onEnter { it == root || !(it.isHidden || it.name.startsWith(".") || it.name == "AppData" || it.name == "node_modules") }
                .filter { it != root && it.name.contains(name, ignoreCase = true) }
                .take(20).map { it.absolutePath }.toList()
            return if (found.isEmpty()) "لم أجد شيئاً." else found.joinToString("\n")
        }
    }

    data class Read(val file: File) : Action() {
        override fun question() = "أقرأ هذا الملف وأعرض أوله هنا؟"
        override val exact get() = file.absolutePath
        override fun run(): String {
            if (file.length() > 1_000_000) return "الملف أكبر من أن يُعرض هنا."
            val text = file.readText()
            if ('\u0000' in text) return "ليس ملفاً نصياً."
            return text.take(3000) + if (text.length > 3000) "\n…" else ""
        }
    }

    data class NewFolder(val folder: File) : Action() {
        override fun question() = "أنشئ هذا المجلد؟"
        override val exact get() = folder.absolutePath
        override fun run() = if (folder.mkdirs()) "أنشأته." else "تعذر إنشاؤه، أو هو موجود."
    }

    /** Move, rename or copy. An existing [to] is never written over. */
    data class Transfer(val from: File, val to: File, val copy: Boolean) : Action() {
        override fun question() = if (copy) "أنسخ هذا؟" else "أنقل هذا (أو أغيّر اسمه)؟"
        override val exact get() = "${from.absolutePath}\n→ ${to.absolutePath}"
        override fun run(): String {
            if (!from.exists()) return "لم يعد موجوداً."
            if (to.exists()) return "يوجد شيء بهذا الاسم هناك، ولن أكتب فوقه."
            if (to.toPath().startsWith(from.toPath())) return "لا يمكن وضع المجلد داخل نفسه."
            to.parentFile?.mkdirs()
            if (copy) from.copyRecursively(to) else Files.move(from.toPath(), to.toPath())
            return if (copy) "نسخته." else "نقلته."
        }
    }

    /** To the recycle bin only: there is no way here to delete for good. */
    data class Delete(val file: File) : Action() {
        override fun question() = "أنقل هذا إلى سلة المحذوفات؟" + if (file.isDirectory) " (مجلد بكل ما فيه)" else ""
        override val exact get() = file.absolutePath
        override fun run(): String {
            val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
            if (desktop == null || !desktop.isSupported(Desktop.Action.MOVE_TO_TRASH)) return "لا سلة محذوفات هنا، فلم أحذف."
            return if (desktop.moveToTrash(file)) "نقلته إلى سلة المحذوفات." else "تعذر حذفه."
        }
    }

    object Running : Action() {
        override fun question() = "أعرض أسماء البرامج التي تعمل الآن؟"
        override val exact get() = ""
        override fun run(): String = processes().map { it.second }.distinct().sortedBy { it.lowercase() }
            .joinToString("\n").ifEmpty { "لم أجد شيئاً." }
    }

    /** Asks a program to close, as its close button does, so that it can still offer to save. */
    data class Close(val name: String) : Action() {
        override fun question() = "أطلب من هذا البرنامج أن يغلق؟"
        override val exact get() = name
        override fun run(): String {
            val found = processes().filter { it.second.equals(name, ignoreCase = true) }
            if (found.isEmpty()) return "ليس يعمل."
            var asked = 0
            for ((process, _) in found) {
                val done = if (windows) exec(listOf("taskkill", "/PID", "${process.pid()}"), 15).first == 0 else process.destroy()
                if (done) asked++
            }
            return if (asked > 0) "طلبت منه الإغلاق. قد يسألك أن تحفظ عملك." else "لم يقبل الإغلاق."
        }
    }

    /** Anything the system can do. The whole command is on the card; it runs without administrator rights. */
    data class Command(val line: String, val folder: File) : Action() {
        override fun question() = "تنبيه: الأمر قد يغيّر أو يحذف أي شيء تملك صلاحيته. اقرأه كاملاً. أنفّذه؟"
        override val exact get() = line
        override fun run(): String {
            val shell = if (windows) {
                // Encoded, so that quotes reach PowerShell exactly as the card showed them; UTF-8 out for Arabic names.
                val script = "\$ProgressPreference='SilentlyContinue'; [Console]::OutputEncoding=[Text.Encoding]::UTF8; $line"
                listOf("powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand",
                    Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE)))
            } else listOf("sh", "-c", line)
            val (code, output) = exec(shell, 60, folder)
            val head = when (code) {
                null -> "أوقفته بعد دقيقة."
                0 -> "تم."
                else -> "انتهى بخطأ ($code)."
            }
            return (head + "\n" + output).trim()
        }
    }

    companion object {
        private val windows = System.getProperty("os.name").startsWith("Windows")
        // Closing these takes the desktop or the session with it.
        private val SYSTEM = setOf(
            "explorer.exe", "csrss.exe", "wininit.exe", "winlogon.exe", "services.exe", "lsass.exe", "smss.exe",
            "svchost.exe", "dwm.exe", "anvo.exe", "llama-server.exe", "java.exe",
        )

        private fun processes(): List<Pair<ProcessHandle, String>> = ProcessHandle.allProcesses().toList()
            .filter { it.pid() != ProcessHandle.current().pid() }
            .mapNotNull { p -> p.info().command().map { p to File(it).name }.orElse(null) }

        /** Exit code (null when stopped for taking too long) and the start of what it printed. */
        private fun exec(command: List<String>, seconds: Long, folder: File? = null): Pair<Int?, String> {
            val out = File.createTempFile("anvo", ".out")
            try {
                val process = ProcessBuilder(command).directory(folder).redirectErrorStream(true).redirectOutput(out).start()
                process.outputStream.close()
                val done = process.waitFor(seconds, TimeUnit.SECONDS)
                if (!done) {
                    process.descendants().forEach { it.destroyForcibly() }
                    process.destroyForcibly()
                }
                val text = out.inputStream().use { String(it.readNBytes(12_000)) }.take(3000)
                return (if (done) process.exitValue() else null) to text
            } finally {
                out.delete()
            }
        }

        private val run = listOf("نفذ أمر ", "نفّذ أمر ", "شغل الأمر ", "run command ")
        private val close = listOf("أغلق ", "اغلق ", "close ")
        private val delete = listOf("احذف ", "delete ")
        private val folder = listOf("أنشئ مجلد ", "انشئ مجلد ", "new folder ")
        private val running = setOf("البرامج المفتوحة", "البرامج التي تعمل", "running programs")
        // "what, to where": the last such word in the line splits it.
        private val move = listOf("انقل ", "move ", "أعد تسمية ", "اعد تسمية ", "rename ")
        private val copy = listOf("انسخ ", "copy ")
        private val between = listOf(" إلى ", " الى ", " to ")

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
            // Invisible characters could make the card show something other than what would run.
            if (text.length > 600 || text.any { it.isISOControl() || it.category == CharCategory.FORMAT }) return null
            after(text, run)?.let { return Command(it, home) }
            if (text.lowercase() in running) return Running
            after(text, close)?.let { return closing(it) }
            after(text, folder)?.let { name -> return resolve(name, home).takeIf { !it.exists() }?.let { NewFolder(it) } }
            after(text, delete)?.let { name -> return changeable(name, home)?.let { Delete(it) } }
            after(text, move)?.let { return transfer(it, home, copy = false) }
            after(text, copy)?.let { return transfer(it, home, copy = true) }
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

        private fun closing(name: String): Action? {
            val exe = if (windows && !name.endsWith(".exe", ignoreCase = true)) "$name.exe" else name
            if (exe.lowercase() in SYSTEM) return null
            return processes().firstOrNull { it.second.equals(exe, ignoreCase = true) }?.let { Close(it.second) }
        }

        private fun transfer(text: String, home: File, copy: Boolean): Action? {
            val (at, word) = between.map { text.lastIndexOf(it) to it }.maxBy { it.first }
            if (at < 0) return null
            val name = text.take(at).trim().trim('"')
            val from = (if (copy) existing(name, home)?.canonicalFile else changeable(name, home)) ?: return null
            val target = text.drop(at + word.length).trim().trim('"')
            if (target.isEmpty()) return null
            // A bare name is a new name beside the old one; a folder that exists receives it.
            var to = if (target.none { it == '/' || it == '\\' }) File(from.parentFile, target) else resolve(target, home)
            if (existing(target, home)?.isDirectory == true) to = File(resolve(target, home), from.name)
            return Transfer(from, to, copy)
        }

        private fun resolve(name: String, home: File): File =
            File(name).let { if (it.isAbsolute) it else File(home, name) }.canonicalFile

        /** An existing file that may be moved or deleted: never a drive, the user's folder, Windows or Anvo's own. */
        private fun changeable(name: String, home: File): File? {
            val file = existing(name, home)?.canonicalFile ?: return null
            val path = file.toPath()
            val own = home.canonicalFile.toPath()
            val system = listOfNotNull(System.getenv("SystemRoot"), System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)"))
                .map { File(it).canonicalFile.toPath() }
            if (file.parentFile == null || own.startsWith(path) || path.startsWith(own.resolve(".anvo"))) return null
            return file.takeIf { system.none { path.startsWith(it) || it.startsWith(path) } }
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
                log.appendText("${LocalDateTime.now()}  ${if (agreed) "وافق" else "رفض"}  ${action.question().replace('\n', ' ')} ${action.exact.replace('\n', ' ')}\n")
            }
        }
    }
}
