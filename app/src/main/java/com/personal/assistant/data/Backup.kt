package com.personal.assistant.data

import com.personal.assistant.files.FileAccess
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * One encrypted file holding the user's own data: chats, memory, lists, tasks and people. API keys, settings and
 * models are left out. Layout: magic, salt, iv, then AES-GCM over a zip. A wrong password or a changed file fails.
 */
object Backup {
    private val MAGIC = "ANVOBK1".toByteArray()
    private const val SALT = 16
    private const val IV = 12
    const val MAX_BYTES = 64 * 1024 * 1024
    const val MIN_PASSWORD = 6

    internal val FILES = listOf(
        "memory.txt", "about.txt", "phrases.txt", "ratings.txt", "missed.txt", "crash.txt", "people.txt", "frequent.txt", "notes.txt", "jots.txt", "shopping.txt", "expenses.txt", "budget.txt", "debts.txt", "routines.txt", "macros.txt", "places.txt",
        "city.txt", "feeds.txt", "tasks.txt", "reminder_log.txt", "actions.txt", "file_access.txt", "skills/enabled.txt", "quota.txt", "usage_month.txt", "chats/current", "chats/limit",
    )
    private val CHAT = Regex("chats/\\d{1,19}\\.(chat|title|meta|tree|files)")

    private val SKILL = Regex("skills/\\d{1,19}\\.zip")

    private val PROJECT = Regex("projects/\\d{1,19}\\.(project|files|memory)")

    /** Originals of attached files: the newest go in while there is room, so a backup never fails over them. */
    private val BLOB = Regex("chats/\\d{1,19}\\.\\d{1,19}\\.blob")

    /** People are encrypted on disk with a key of this phone, so their owner passes them in and takes them back. */
    private val PERSONA = Regex("persona/(index|\\d{1,19}\\.json)")

    private fun allowed(name: String) = name in FILES || PROJECT.matches(name) || SKILL.matches(name) || CHAT.matches(name) || BLOB.matches(name) || PERSONA.matches(name)

    private fun names(root: File): List<String> =
        FILES.filter { File(root, it).isFile } +
            File(root, "chats").list().orEmpty().map { "chats/$it" }.filter { CHAT.matches(it) } +
            File(root, "skills").list().orEmpty().map { "skills/$it" }.filter { SKILL.matches(it) } +
            File(root, "projects").list().orEmpty().map { "projects/$it" }.filter { PROJECT.matches(it) }

    private fun blobs(root: File): List<String> =
        File(root, "chats").list().orEmpty().map { "chats/$it" }.filter { BLOB.matches(it) }

    /** Newest first by file id, as long as they fit in [room] bytes. */
    internal fun fitting(root: File, room: Long): List<String> {
        var left = room
        return blobs(root).sortedByDescending { it.split('.')[1].toLong() }.filter {
            val size = File(root, it).length()
            (size <= left).also { fits -> if (fits) left -= size }
        }
    }

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, iv: ByteArray): Cipher {
        val spec = PBEKeySpec(password, salt, 210_000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        }
    }

    fun create(root: File, password: CharArray, extra: Map<String, ByteArray> = emptyMap()): ByteArray {
        require(extra.keys.all { PERSONA.matches(it) })
        // A backup that [open] would refuse is worse than none.
        val size = names(root).sumOf { File(root, it).length() } + extra.values.sumOf { it.size.toLong() }
        require(size <= MAX_BYTES) { "too large" }
        val plain = ByteArrayOutputStream()
        // A little room is left for the zip's own bytes.
        val originals = fitting(root, MAX_BYTES - size - 1024 * 1024)
        ZipOutputStream(plain).use { zip ->
            (names(root) + originals).forEach {
                zip.putNextEntry(ZipEntry(it))
                zip.write(File(root, it).readBytes())
                zip.closeEntry()
            }
            extra.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        val random = SecureRandom()
        val salt = ByteArray(SALT).also(random::nextBytes)
        val iv = ByteArray(IV).also(random::nextBytes)
        return MAGIC + salt + iv + cipher(Cipher.ENCRYPT_MODE, password, salt, iv).doFinal(plain.toByteArray())
    }

    /** Decrypts and checks everything before anything on disk is touched. Throws when the file is not usable. */
    fun open(data: ByteArray, password: CharArray): Map<String, ByteArray> {
        val head = MAGIC.size + SALT + IV
        require(data.size > head && data.size <= MAX_BYTES && data.copyOf(MAGIC.size).contentEquals(MAGIC)) { "not a backup" }
        val salt = data.copyOfRange(MAGIC.size, MAGIC.size + SALT)
        val iv = data.copyOfRange(MAGIC.size + SALT, head)
        val plain = cipher(Cipher.DECRYPT_MODE, password, salt, iv).doFinal(data, head, data.size - head)
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(plain)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(allowed(entry.name)) { "unexpected entry" }
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= MAX_BYTES) { "too large" }
                    bytes.write(buffer, 0, n)
                }
                out[entry.name] = bytes.toByteArray()
            }
        }
        return out
    }

    /** Replaces the current files with the backup's. People are not written here: see PersonaStore.restore. */
    fun restore(root: File, files: Map<String, ByteArray>) {
        // A backup made before the limit existed keeps the limit of this phone.
        val before = names(root) + blobs(root)
        // The new files go in first: cut off midway, nothing has been deleted yet.
        val coming = files.filterKeys { allowed(it) && !PERSONA.matches(it) }
        coming.forEach { (name, bytes) ->
            val target = File(root, name)
            target.parentFile?.mkdirs()
            SafeFile.write(target, if (name == FileAccess.NAME) FileAccess.restored(bytes) else bytes)
        }
        // An original that did not fit in the backup stays with its restored conversation.
        fun kept(name: String) = BLOB.matches(name) && "${name.substringBefore('.')}.files" in coming
        before.filter { it !in coming && it != "chats/limit" && it != FileAccess.NAME && !kept(it) }.forEach { SafeFile.delete(File(root, it)) }
    }
}
