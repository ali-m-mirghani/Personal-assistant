package com.personal.assistant.persona

import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Protects the per-file key. On the phone this is a key that never leaves the Android Keystore. */
interface KeyWrapper {
    fun wrap(key: ByteArray): ByteArray
    fun unwrap(wrapped: ByteArray): ByteArray
}

/**
 * Envelope encryption: each write makes a new AES-256 key, encrypts the data with it in the app, and stores the
 * key wrapped by [wrapper]. Layout: length of the wrapped key, wrapped key, iv, AES-GCM data.
 */
class Sealer(private val wrapper: KeyWrapper) {
    private val random = SecureRandom()

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
    }

    fun seal(plain: ByteArray): ByteArray {
        val key = ByteArray(32).also(random::nextBytes)
        val iv = ByteArray(IV).also(random::nextBytes)
        val wrapped = wrapper.wrap(key)
        require(wrapped.size in 1..255)
        return byteArrayOf(wrapped.size.toByte()) + wrapped + iv + cipher(Cipher.ENCRYPT_MODE, key, iv).doFinal(plain)
    }

    fun open(data: ByteArray): ByteArray {
        val n = data[0].toInt() and 0xFF
        val key = wrapper.unwrap(data.copyOfRange(1, 1 + n))
        val iv = data.copyOfRange(1 + n, 1 + n + IV)
        val head = 1 + n + IV
        return cipher(Cipher.DECRYPT_MODE, key, iv).doFinal(data, head, data.size - head)
    }

    private companion object {
        const val IV = 12
    }
}

/** One encrypted file per person. A file that cannot be opened is listed as broken and never overwritten. */
class PersonaStore(private val dir: File, private val sealer: Sealer) {
    private fun file(id: String): File {
        require(ID.matches(id)) { "bad id" }
        return File(dir, "$id.bin")
    }

    private fun ids() = dir.list().orEmpty().filter { it.endsWith(".bin") }.map { it.removeSuffix(".bin") }
        .filter { ID.matches(it) }.sorted()

    @Synchronized
    fun load(id: String): Person? = try {
        file(id).takeIf { it.isFile }?.let { Person.fromJson(id, sealer.open(it.readBytes())) }
    } catch (e: Exception) {
        null
    }

    /** People that could be read, and the ids of files that could not. */
    @Synchronized
    fun all(): Pair<List<Person>, List<String>> {
        val read = ids().map { it to load(it) }
        return read.mapNotNull { it.second } to read.filter { it.second == null }.map { it.first }
    }

    @Synchronized
    fun save(person: Person) = write(file(person.id), sealer.seal(person.toJson()))

    @Synchronized
    fun delete(id: String) {
        file(id).delete()
    }

    fun newId(): String {
        var id = System.currentTimeMillis()
        while (file(id.toString()).exists()) id++
        return id.toString()
    }

    /** Plain records for the password-encrypted backup. The marker says the backup knows about people. */
    @Synchronized
    fun export(): Map<String, ByteArray> =
        mapOf(MARKER to ByteArray(0)) + all().first.associate { "$PREFIX${it.id}.json" to it.toJson() }

    /** Replaces the people with the backup's. A backup made before people existed leaves them alone. */
    @Synchronized
    fun restore(files: Map<String, ByteArray>) {
        if (MARKER !in files) return
        // Read everything first, so a bad record changes nothing.
        val people = files.filterKeys { it != MARKER && it.startsWith(PREFIX) }
            .map { (name, bytes) -> Person.fromJson(name.removePrefix(PREFIX).removeSuffix(".json"), bytes) }
        people.forEach { save(it) }
        val keep = people.map { it.id }.toSet()
        ids().filter { it !in keep }.forEach { delete(it) }
    }

    private fun write(target: File, bytes: ByteArray) {
        dir.mkdirs()
        val part = File(dir, target.name + ".part")
        part.writeBytes(bytes)
        check(part.renameTo(target)) { "cannot save" }
    }

    companion object {
        const val PREFIX = "persona/"
        const val MARKER = "persona/index"
        private val ID = Regex("\\d{1,19}")
    }
}
