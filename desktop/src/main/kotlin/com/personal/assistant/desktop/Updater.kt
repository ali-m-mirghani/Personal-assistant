package com.personal.assistant.desktop

import java.io.File
import java.util.Base64
import java.util.Properties
import java.util.zip.ZipFile

/**
 * Replaces the program folder with the one in a downloaded Anvo-windows.zip. Nothing is downloaded here:
 * the user picks the file and confirms. Settings and chats are in ~/.anvo and are not touched.
 */
object Updater {
    /** All that the program folder holds. With anything else in it, it is not ours to move. */
    private val OURS = setOf("Anvo.exe", "Anvo.ico", "app", "runtime")
    private const val LARGEST = 2_000_000_000L

    /** Where this program was started from. Null when it is not the built Windows program. */
    val folder: File? = System.getProperty("jpackage.app-path")
        ?.takeIf { System.getProperty("os.name").orEmpty().startsWith("Windows") }
        ?.let { File(it).parentFile }

    val log = File(System.getProperty("user.home"), ".anvo/update.log")

    sealed interface Result {
        class Ready(val version: String) : Result
        class Refused(val why: String) : Result
    }

    fun onlyAnvo(folder: File): Boolean = folder.list()?.all { it in OURS } == true

    /** Unpacks [zip] beside [install], ready for [start]. */
    fun prepare(zip: File, install: File): Result {
        if (!onlyAnvo(install)) return Result.Refused(tr("في مجلد البرنامج ملفات أخرى. ضع Anvo في مجلد خاص به ثم أعد المحاولة.", "The program folder holds other files. Put Anvo in its own folder and try again."))
        val staged = File(install.parentFile, install.name + ".new")
        for (other in listOf(staged, File(install.parentFile, install.name + ".old"))) {
            if (other.exists() && !onlyAnvo(other)) return Result.Refused(tr("المجلد ${other.name} فيه ملفات أخرى، ولن أمسه.", "The folder ${other.name} holds other files. I will not touch it."))
        }
        staged.deleteRecursively()
        val version = runCatching {
            unpack(zip, staged)
            versionIn(staged)
        }.getOrNull()
        if (version == null) {
            staged.deleteRecursively()
            return Result.Refused(tr("ليس ملف Anvo-windows.zip صالحاً، أو لا يمكن الكتابة بجانب مجلد البرنامج.", "Not a valid Anvo-windows.zip, or the folder beside the program cannot be written to."))
        }
        return Result.Ready(version)
    }

    fun discard(install: File) {
        File(install.parentFile, install.name + ".new").deleteRecursively()
    }

    private fun unpack(zip: File, to: File) {
        ZipFile(zip).use { archive ->
            val entries = archive.entries().toList()
            // The folder is either at the top of the archive or one level down.
            val program = entries.first { it.name == "Anvo.exe" || it.name.substringAfter('/') == "Anvo.exe" }
            val prefix = program.name.removeSuffix("Anvo.exe")
            check(to.mkdirs())
            val root = to.canonicalPath + File.separator
            var size = 0L
            for (entry in entries) {
                if (entry.isDirectory || !entry.name.startsWith(prefix)) continue
                val inside = entry.name.removePrefix(prefix)
                check(inside.substringBefore('/') in OURS) { "Unexpected: $inside" }
                val file = File(to, inside)
                // A name like ../ must not write outside.
                check(file.canonicalPath.startsWith(root)) { "Outside: $inside" }
                file.parentFile.mkdirs()
                archive.getInputStream(entry).use { from ->
                    file.outputStream().use { size += from.copyTo(it) }
                }
                check(size <= LARGEST)
            }
        }
    }

    private fun versionIn(program: File): String? = File(program, "app").listFiles { f -> f.name.endsWith(".jar") }.orEmpty()
        .firstNotNullOfOrNull { jar ->
            ZipFile(jar).use { archive ->
                val entry = archive.getEntry("version.properties") ?: return@use null
                archive.getInputStream(entry).use { Properties().apply { load(it) } }.getProperty("VERSION_NAME")
            }
        }

    /** Starts the script that waits for this program to close. The caller closes it right after. */
    fun start(install: File) {
        val script = checkNotNull(Updater::class.java.getResourceAsStream("/update.ps1")).use { it.readBytes().decodeToString() }
        val builder = ProcessBuilder(
            "powershell", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand",
            Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE)),
        ).directory(File(System.getProperty("java.io.tmpdir")))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD)
        // The launcher runs the program in a second process of the same name; both hold the folder.
        val me = ProcessHandle.current()
        val launcher = me.parent().filter { it.info().command().orElse("").endsWith("Anvo.exe") }
        builder.environment()["ANVO_PIDS"] = listOfNotNull(me.pid(), launcher.map { it.pid() }.orElse(null)).joinToString(",")
        builder.environment()["ANVO_DIR"] = install.absolutePath
        builder.environment()["ANVO_NEW"] = File(install.parentFile, install.name + ".new").absolutePath
        log.parentFile.mkdirs()
        builder.environment()["ANVO_LOG"] = log.absolutePath
        builder.start()
    }
}
