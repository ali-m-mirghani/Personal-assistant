package com.personal.assistant.files

import java.io.File
import java.io.IOException

/**
 * Idea 17: finding and creating files on the phone. This part has no Android in it.
 * Only names are searched, nothing is indexed, nothing is overwritten and nothing is ever removed.
 */
object DeviceFiles {
    const val MAX_HITS = 30
    const val MAX_VISITED = 20_000
    const val MAX_DEPTH = 12
    private const val MAX_NAME = 100

    sealed interface Command {
        data class Search(val query: String) : Command
        data class Create(val name: String, val content: String) : Command
        /** A format that is not made (idea 18 lists the ones that are). */
        data class Unsupported(val name: String) : Command
        data class Open(val number: Int) : Command
        /** The on-phone model writes the content, which is then reviewed. */
        data class Write(val name: String, val topic: String) : Command
    }

    data class Hit(val name: String, val where: String, val uri: String)
    /** [cut]: the search stopped at a limit, so the list may be incomplete. */
    data class Found(val hits: List<Hit>, val cut: Boolean)
    /** A place a new file can go to. [allFiles]: the whole shared storage, where a sub-folder is typed. */
    data class Place(val id: String, val label: String, val allFiles: Boolean = false)

    private val SEARCH = Regex(
        "^(?:ابحث|دور|دوّر)\\s+(?:لي\\s+)?(?:عن\\s+(?:ملف|الملف المسمى)|في\\s+(?:ملفاتي|ملفات الهاتف|ملفات الجهاز)\\s+عن)\\s+(.+)$" +
            "|^(?:find file|find a file named|search (?:my|phone|device) files for|search for (?:the )?file)\\s+(.+)$",
        RegexOption.IGNORE_CASE
    )
    private val CREATE = Regex(
        "^(?:(?:أنشئ|انشئ|اعمل)\\s+ملف(?:اً|ا)?|(?:create|make)\\s+(?:a\\s+)?file)\\s+([^:\\n]+?)\\s*(?::|\\n)\\s*(.*)$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val WRITE = Regex(
        "^(?:(?:اكتب|ولّد|ولد)\\s+(?:لي\\s+)?ملف(?:اً|ا)?\\s+([^:\\n]+?)\\s+(?:عن|حول)|(?:write|generate)\\s+(?:a\\s+)?file\\s+([^:\\n]+?)\\s+about)\\s*:?\\s+(.+)$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val OPEN = Regex("^(?:افتح النتيجة|اقرأ النتيجة|open result|read result)\\s+(\\d{1,2})$", RegexOption.IGNORE_CASE)

    fun command(text: String): Command? {
        val t = text.trim()
        val end = t.trimEnd('.', '!', '؟', '?')
        OPEN.matchEntire(digits(end))?.let { return Command.Open(it.groupValues[1].toInt()) }
        SEARCH.matchEntire(end)?.let { m ->
            val query = m.groupValues.drop(1).first { it.isNotEmpty() }.trim().trim('"', '«', '»', '“', '”')
            return if (query.isEmpty()) null else Command.Search(query)
        }
        WRITE.matchEntire(t)?.let { m ->
            val asked = m.groupValues[1].ifEmpty { m.groupValues[2] }.trim()
            val name = fileName(asked) ?: return Command.Unsupported(asked)
            return Command.Write(name, m.groupValues[3].trim())
        }
        val made = CREATE.matchEntire(t) ?: return null
        val asked = made.groupValues[1].trim()
        val name = fileName(asked) ?: return Command.Unsupported(asked)
        return Command.Create(name, made.groupValues[2])
    }

    private fun digits(text: String) = text.map { c ->
        when (c) {
            in '٠'..'٩' -> '0' + (c - '٠')
            in '۰'..'۹' -> '0' + (c - '۰')
            else -> c
        }
    }.joinToString("")

    /** A safe name in a format that is made, or null for another format or an empty name. No path survives. */
    fun fileName(asked: String): String? {
        val clean = asked.trim().trim('"', '«', '»', '“', '”')
            .filter { it >= ' ' && it !in "/\\:*?\"<>|" && it !in '\u202A'..'\u202E' && it !in '\u2066'..'\u2069' }
            .trim().trimStart('.').trim()
        if (clean.isEmpty()) return null
        val dot = clean.lastIndexOf('.')
        val extension = if (dot > 0) clean.substring(dot + 1).lowercase() else ""
        // "report v1.2" has no extension; ".pdf" or ".docx" is one.
        val real = extension.length in 1..5 && extension.all { it in 'a'..'z' || it in '0'..'9' } && extension.any { it in 'a'..'z' }
        if (real && extension !in FileMaker.EXTENSIONS) return null
        val base = if (real) clean.substring(0, dot) else clean
        return base.take(MAX_NAME).trim() + "." + if (real) extension else "txt"
    }

    fun mime(name: String) = Preview.type(name)

    private fun fold(text: String) = text.lowercase()
        .replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ى', 'ي').replace('ة', 'ه')

    /** Every word of [query] is somewhere in [name]. */
    fun matches(name: String, query: String): Boolean {
        val words = fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        val folded = fold(name)
        return words.isNotEmpty() && words.all { it in folded }
    }

    /** "a.txt", then "a (2).txt" and so on; null when every one of them is taken. */
    fun freeName(name: String, taken: (String) -> Boolean): String? {
        val base = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.')
        return (1..999).asSequence().map { if (it == 1) name else "$base ($it).$extension" }.firstOrNull { !taken(it) }
    }

    /** Names under [root], nearest first. Hidden folders, links out of the tree and Android/ are left alone. */
    fun search(root: File, query: String, cancelled: () -> Boolean = { false }): Found {
        val hits = ArrayList<Hit>()
        val top = runCatching { root.canonicalPath }.getOrNull() ?: return Found(hits, false)
        val queue = ArrayDeque(listOf(root to 0))
        var visited = 0
        var cut = false
        while (queue.isNotEmpty()) {
            val (folder, depth) = queue.removeFirst()
            for (child in folder.listFiles().orEmpty().sortedBy { it.name }) {
                if (cancelled() || visited++ >= MAX_VISITED) return Found(hits, true)
                if (child.name.startsWith(".")) continue
                if (runCatching { child.canonicalPath.startsWith(top + File.separator) }.getOrDefault(false).not()) continue
                if (child.isDirectory) {
                    if (depth == 0 && child.name == "Android") continue
                    if (depth + 1 >= MAX_DEPTH) cut = true else queue.add(child to depth + 1)
                } else if (matches(child.name, query)) {
                    if (hits.size >= MAX_HITS) return Found(hits, true)
                    val where = folder.path.removePrefix(root.path).trim('/')
                    hits.add(Hit(child.name, where, child.toURI().toString()))
                }
            }
        }
        return Found(hits, cut)
    }

    fun createIn(folder: File, name: String, content: String): String? = createIn(folder, name, content.toByteArray())

    /** The folder [path] names inside [root], or null when it would leave it. */
    fun inside(root: File, path: String): File? {
        val parts = path.split('/', '\\').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.any { it == "." || it == ".." || it.startsWith(".") }) return null
        if (parts.firstOrNull().equals("Android", ignoreCase = true)) return null
        val folder = parts.fold(root) { at, part -> File(at, part) }
        val top = root.canonicalPath
        val real = folder.canonicalPath
        return folder.takeIf { real == top || real.startsWith(top + File.separator) }
    }

    /**
     * A new file in [folder]; returns the name it got, or null when it could not be written. Not through SafeFile:
     * its temporary "<name>.tmp" could be a file of the user's. createNewFile never touches an existing one.
     */
    fun createIn(folder: File, name: String, content: ByteArray): String? = try {
        if (!folder.isDirectory && !folder.mkdirs()) null
        else freeName(name) { File(folder, it).exists() }?.let { free ->
            val target = File(folder, free)
            if (!target.createNewFile()) return@let null
            target.writeBytes(content)
            free
        }
    } catch (e: IOException) {
        null
    }
}

/** What the chat needs from the phone's storage. Every call checks the switches and permissions again. */
interface DeviceStorage {
    /** Where a new file can go; empty when both choices are off. */
    fun places(): List<DeviceFiles.Place>
    fun search(query: String, cancelled: () -> Boolean): DeviceFiles.Found
    /** The name the file got, or null. [path] is used by the all-files place only. */
    fun create(place: String, path: String, name: String, content: ByteArray): String?
    /** True while [hit] is still inside what the user allows. */
    fun allowed(hit: DeviceFiles.Hit): Boolean
}
