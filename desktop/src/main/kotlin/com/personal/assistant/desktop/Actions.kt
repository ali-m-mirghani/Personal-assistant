package com.personal.assistant.desktop

import com.personal.assistant.features.westernDigits
import java.awt.Desktop
import java.awt.Rectangle
import java.awt.Robot
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/**
 * Things done on this computer. Only words typed here ([parse]), a tap on a picture of the screen or a connector's form make one —
 * never a model's answer or the phone — and [run] is called only after the user agreed to exactly what [question] shows.
 */
sealed class Action {
    /** What is about to happen, in words. */
    abstract fun question(): String
    /** The address, path or command it happens to, shown as it is, left to right. */
    abstract val exact: String
    abstract fun run(): String
    /** True for what looks at or types into other windows: Anvo steps out of the way first. */
    open val needsScreen: Boolean get() = false

    /** One tool of a connected service. [arguments] is exactly what [call] sends. Made only on the computer. */
    class Connector(val service: String, val tool: String, val arguments: String, private val call: () -> String) : Action() {
        override fun question() = tr("أرسل هذه البيانات إلى $service وأشغّل أداته «$tool»؟ البيانات تخرج من جهازك وقد تستهلك رصيدك.", "Send this data to $service and run its tool “$tool”? The data leaves this computer and may use your credit.")
        override val exact get() = arguments
        override fun run() = call()
    }

    data class Site(val address: String) : Action() {
        override fun question() = tr("أفتح هذا الموقع في المتصفح؟", "Open this site in the browser?")
        override val exact get() = address
        override fun run(): String {
            Desktop.getDesktop().browse(java.net.URI(address))
            return tr("فتحته.", "Opened.")
        }
    }

    data class Open(val file: File) : Action() {
        override fun question(): String {
            val runs = file.extension.lowercase() in PROGRAMS
            return (if (runs) tr("تنبيه: هذا برنامج وسيعمل على حاسوبك.\n", "Warning: this is a program and will run on your computer.\n") else "") + tr("أفتح هذا؟", "Open this?")
        }

        override val exact get() = file.absolutePath

        override fun run(): String {
            Desktop.getDesktop().open(file)
            return tr("فتحته.", "Opened.")
        }
    }

    data class Find(val name: String, val root: File) : Action() {
        override fun question() = tr("أبحث عن «$name» في أسماء الملفات داخل هذا المجلد؟", "Search file names in this folder for “$name”?")
        override val exact get() = root.absolutePath
        override fun run(): String {
            val found = root.walkTopDown().maxDepth(6)
                .onEnter { it == root || !(it.isHidden || it.name.startsWith(".") || it.name == "AppData" || it.name == "node_modules") }
                .filter { it != root && it.name.contains(name, ignoreCase = true) }
                .take(20).map { it.absolutePath }.toList()
            return if (found.isEmpty()) tr("لم أجد شيئاً.", "Nothing found.") else found.joinToString("\n")
        }
    }

    data class Read(val file: File) : Action() {
        override fun question() = tr("أقرأ هذا الملف وأعرض أوله هنا؟", "Read this file and show its beginning here?")
        override val exact get() = file.absolutePath
        override fun run(): String {
            if (file.length() > 1_000_000) return tr("الملف أكبر من أن يُعرض هنا.", "The file is too large to show here.")
            val text = file.readText()
            if ('\u0000' in text) return tr("ليس ملفاً نصياً.", "Not a text file.")
            return text.take(3000) + if (text.length > 3000) "\n…" else ""
        }
    }

    /** For the phone to do: [kind] is open, timer, copy or show. It never runs on the computer. */
    data class Phone(val kind: String, val value: String) : Action() {
        override fun question() = when (kind) {
            "open" -> tr("أفتح هذا على الهاتف؟", "Open this on the phone?")
            "timer" -> tr("أضبط على الهاتف مؤقتاً بهذه الدقائق؟", "Set a timer on the phone for these minutes?")
            "copy" -> tr("أنسخ هذا إلى حافظة الهاتف؟", "Copy this to the phone’s clipboard?")
            else -> tr("أعرض هذا النص على الهاتف؟", "Show this text on the phone?")
        }
        override val exact get() = value
        override fun run(): String = error("runs on the phone")
    }

    data class NewFolder(val folder: File) : Action() {
        override fun question() = tr("أنشئ هذا المجلد؟", "Create this folder?")
        override val exact get() = folder.absolutePath
        override fun run() = if (folder.mkdirs()) tr("أنشأته.", "Created.") else tr("تعذر إنشاؤه، أو هو موجود.", "Could not create it, or it already exists.")
    }

    /** Move, rename or copy. An existing [to] is never written over. */
    data class Transfer(val from: File, val to: File, val copy: Boolean) : Action() {
        override fun question() = if (copy) tr("أنسخ هذا؟", "Copy this?") else tr("أنقل هذا (أو أغيّر اسمه)؟", "Move (or rename) this?")
        override val exact get() = "${from.absolutePath}\n→ ${to.absolutePath}"
        override fun run(): String {
            if (!from.exists()) return tr("لم يعد موجوداً.", "It no longer exists.")
            if (to.exists()) return tr("يوجد شيء بهذا الاسم هناك، ولن أكتب فوقه.", "Something with that name is already there. I will not overwrite it.")
            if (to.toPath().startsWith(from.toPath())) return tr("لا يمكن وضع المجلد داخل نفسه.", "A folder cannot go inside itself.")
            to.parentFile?.mkdirs()
            if (copy) from.copyRecursively(to) else Files.move(from.toPath(), to.toPath())
            return if (copy) tr("نسخته.", "Copied.") else tr("نقلته.", "Moved.")
        }
    }

    /** To the recycle bin only: there is no way here to delete for good. */
    data class Delete(val file: File) : Action() {
        override fun question() = tr("أنقل هذا إلى سلة المحذوفات؟", "Move this to the recycle bin?") + if (file.isDirectory) tr(" (مجلد بكل ما فيه)", " (a folder with everything in it)") else ""
        override val exact get() = file.absolutePath
        override fun run(): String {
            val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
            if (desktop == null || !desktop.isSupported(Desktop.Action.MOVE_TO_TRASH)) return tr("لا سلة محذوفات هنا، فلم أحذف.", "There is no recycle bin here, so nothing was deleted.")
            return if (desktop.moveToTrash(file)) tr("نقلته إلى سلة المحذوفات.", "Moved to the recycle bin.") else tr("تعذر حذفه.", "Could not delete it.")
        }
    }

    object Running : Action() {
        override fun question() = tr("أعرض أسماء البرامج التي تعمل الآن؟", "List the programs running now?")
        override val exact get() = ""
        override fun run(): String = processes().map { it.second }.distinct().sortedBy { it.lowercase() }
            .joinToString("\n").ifEmpty { tr("لم أجد شيئاً.", "Nothing found.") }
    }

    /** Asks a program to close, as its close button does, so that it can still offer to save. */
    data class Close(val name: String) : Action() {
        override fun question() = tr("أطلب من هذا البرنامج أن يغلق؟", "Ask this program to close?")
        override val exact get() = name
        override fun run(): String {
            val found = processes().filter { it.second.equals(name, ignoreCase = true) }
            if (found.isEmpty()) return tr("ليس يعمل.", "It is not running.")
            var asked = 0
            for ((process, _) in found) {
                val done = if (windows) exec(listOf("taskkill", "/PID", "${process.pid()}"), 15).first == 0 else process.destroy()
                if (done) asked++
            }
            return if (asked > 0) tr("طلبت منه الإغلاق. قد يسألك أن تحفظ عملك.", "Asked it to close. It may ask you to save your work.") else tr("لم يقبل الإغلاق.", "It did not accept the request to close.")
        }
    }

    /** Anything the system can do. The whole command is on the card; it runs without administrator rights. */
    data class Command(val line: String, val folder: File) : Action() {
        override fun question() = tr("تنبيه: الأمر قد يغيّر أو يحذف أي شيء تملك صلاحيته. اقرأه كاملاً. أنفّذه؟", "Warning: this command can change or delete anything you have access to. Read all of it. Run it?")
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
                null -> tr("أوقفته بعد دقيقة.", "Stopped after one minute.")
                0 -> tr("تم.", "Done.")
                else -> tr("انتهى بخطأ ($code).", "Ended with an error ($code).")
            }
            return (head + "\n" + output).trim()
        }
    }

    /** A picture of the main screen, saved in the user's pictures and shown in the window. */
    data class Screenshot(val file: File) : Action() {
        override fun question() = tr("ألتقط صورة للشاشة الرئيسية وأحفظها هنا؟", "Take a picture of the main screen and save it here?")
        override val exact get() = file.absolutePath
        override val needsScreen get() = true
        override fun run(): String {
            val image = Robot().createScreenCapture(Rectangle(Toolkit.getDefaultToolkit().screenSize))
            file.parentFile.mkdirs()
            ImageIO.write(image, "png", file)
            return tr("التقطتها. انقر على الصورة لاختيار موضع للنقر.", "Taken. Click the picture to choose where to click.")
        }
    }

    /** One click at a point of the main screen. */
    data class Click(val x: Int, val y: Int, val right: Boolean = false, val times: Int = 1) : Action() {
        override fun question() = when {
            right -> tr("أنقر بالزر الأيمن في هذا الموضع؟", "Right-click at this point?")
            times == 2 -> tr("أنقر مرتين في هذا الموضع؟", "Double-click at this point?")
            else -> tr("أنقر في هذا الموضع؟", "Click at this point?")
        }
        override val exact get() = "x=$x  y=$y"
        override val needsScreen get() = true
        override fun run(): String {
            val size = Toolkit.getDefaultToolkit().screenSize
            if (x !in 0 until size.width || y !in 0 until size.height) return tr("الموضع خارج الشاشة.", "That point is off the screen.")
            val robot = Robot().apply { autoDelay = 60 }
            robot.mouseMove(x, y)
            val button = if (right) InputEvent.BUTTON3_DOWN_MASK else InputEvent.BUTTON1_DOWN_MASK
            repeat(times) {
                robot.mousePress(button)
                robot.mouseRelease(button)
            }
            return tr("نقرت.", "Clicked.")
        }
    }

    /** Writes into whatever window is in front once Anvo steps aside. */
    data class Type(val text: String) : Action() {
        override fun question() = tr("أكتب هذا في النافذة التي خلف Anvo؟", "Type this into the window behind Anvo?")
        override val exact get() = text
        override val needsScreen get() = true
        override fun run(): String {
            // Pasted, not typed key by key, which cannot write Arabic. The user's clipboard text is put back.
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            val before = runCatching { clipboard.getData(DataFlavor.stringFlavor) as String }.getOrNull()
            clipboard.setContents(StringSelection(text), null)
            press(listOf(KeyEvent.VK_CONTROL, KeyEvent.VK_V))
            Thread.sleep(500)
            if (before != null) clipboard.setContents(StringSelection(before), null)
            return tr("كتبته.", "Typed.")
        }
    }

    data class Keys(val combo: String, val codes: List<Int>) : Action() {
        override fun question() = tr("أضغط هذه المفاتيح في النافذة التي خلف Anvo؟", "Press these keys in the window behind Anvo?")
        override val exact get() = combo
        override val needsScreen get() = true
        override fun run(): String {
            press(codes)
            return tr("ضغطتها.", "Pressed.")
        }
    }

    companion object {
        private val named = mapOf(
            "ctrl" to KeyEvent.VK_CONTROL, "alt" to KeyEvent.VK_ALT, "shift" to KeyEvent.VK_SHIFT, "win" to KeyEvent.VK_WINDOWS,
            "enter" to KeyEvent.VK_ENTER, "tab" to KeyEvent.VK_TAB, "esc" to KeyEvent.VK_ESCAPE, "space" to KeyEvent.VK_SPACE,
            "backspace" to KeyEvent.VK_BACK_SPACE, "delete" to KeyEvent.VK_DELETE, "home" to KeyEvent.VK_HOME,
            "end" to KeyEvent.VK_END, "pageup" to KeyEvent.VK_PAGE_UP, "pagedown" to KeyEvent.VK_PAGE_DOWN,
            "up" to KeyEvent.VK_UP, "down" to KeyEvent.VK_DOWN, "left" to KeyEvent.VK_LEFT, "right" to KeyEvent.VK_RIGHT,
        ) + (1..12).associate { "f$it" to KeyEvent.VK_F1 + it - 1 } +
            (('a'..'z') + ('0'..'9')).associate { it.toString() to it.uppercaseChar().code }

        /** "ctrl+shift+t" as key codes, or null if any part is not a key. */
        private fun keys(combo: String): Keys? {
            val parts = combo.lowercase().split('+').map { it.trim() }
            if (parts.size > 4) return null
            return Keys(parts.joinToString("+"), parts.map { named[it] ?: return null })
        }

        private fun press(codes: List<Int>) {
            val robot = Robot().apply { autoDelay = 30 }
            val down = mutableListOf<Int>()
            try {
                codes.forEach { robot.keyPress(it); down.add(it) }
            } finally {
                // Nothing is left held down, whatever happened.
                down.asReversed().forEach { robot.keyRelease(it) }
            }
        }

        private val screenshot = setOf("صورة الشاشة", "لقطة شاشة", "screenshot")
        private val typing = listOf("اكتب في النافذة ", "type text ")
        private val pressing = listOf("اضغط ", "press ")
        private val click = Regex("""(انقر مرتين|انقر باليمين|انقر|double click|right click|click)\s+(\d{1,5})[\s,]+(\d{1,5})""", RegexOption.IGNORE_CASE)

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
            // Before the rest, so that "on the phone open x" is never taken for the computer.
            after(text, onPhone)?.let { return phone(it) }
            if (text.lowercase() in running) return Running
            if (text.lowercase() in screenshot) {
                val name = "screen-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".png"
                return Screenshot(File(home, "Pictures/Anvo/$name"))
            }
            click.matchEntire(westernDigits(text))?.let { m ->
                val (kind, x, y) = m.destructured
                val word = kind.lowercase()
                return Click(x.toInt(), y.toInt(), right = word == "انقر باليمين" || word == "right click",
                    times = if (word == "انقر مرتين" || word == "double click") 2 else 1)
            }
            after(text, typing)?.let { return Type(it) }
            after(text, pressing)?.let { return keys(it) }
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

        private val onPhone = listOf("على الهاتف: ", "على الهاتف ", "on my phone ", "on phone ")

        private fun phone(text: String): Action? {
            after(text, open)?.let { return Phone("open", it) }
            after(text, listOf("مؤقت ", "timer "))?.let { minutes ->
                return westernDigits(minutes).toIntOrNull()?.takeIf { it in 1..1440 }?.let { Phone("timer", it.toString()) }
            }
            after(text, listOf("انسخ ", "copy "))?.let { return Phone("copy", it) }
            after(text, listOf("رسالة ", "message "))?.let { return Phone("show", it) }
            return null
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
