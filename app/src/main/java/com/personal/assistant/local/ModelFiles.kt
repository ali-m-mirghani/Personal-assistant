package com.personal.assistant.local

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

enum class FileCheck { OK, MISSING, SIZE_MISMATCH, HASH_MISMATCH }

/**
 * Checking a downloaded model file (SPEC.md 14.3): the SHA-256 is verified before the first load, and a file
 * that fails is never loaded. Hashing 1 GB takes seconds, so a small marker file next to the model records
 * that this exact file (name, size, date, hash) already passed, and later loads only compare the marker.
 */
object ModelFiles {
    private const val BUFFER = 256 * 1024

    fun sha256(input: InputStream, isCancelled: () -> Boolean = { false }): String? {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER)
        while (true) {
            if (isCancelled()) return null
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256(file: File, isCancelled: () -> Boolean = { false }): String? =
        file.inputStream().use { sha256(it, isCancelled) }

    private fun marker(file: File, dir: File?) = File(dir ?: file.parentFile, file.name + ".ok")

    private fun markerText(file: File, sha: String) = "${sha.lowercase()}\n${file.length()}\n${file.lastModified()}\n"

    /** True when the marker says this exact file was verified against [spec] (cheap: no hashing). */
    fun isVerified(file: File, spec: ModelSpec, markerDir: File? = null): Boolean {
        if (!file.isFile || file.length() != spec.sizeBytes) return false
        val m = marker(file, markerDir)
        return m.isFile && runCatching { m.readText() }.getOrNull() == markerText(file, spec.sha256)
    }

    /** Hashes the file against the catalog and, when it matches, writes the marker. */
    fun verify(file: File, spec: ModelSpec, isCancelled: () -> Boolean = { false }): FileCheck? =
        verify(file, spec, null, isCancelled)

    /** [markerDir] is where the marker is kept, for a model outside the app's storage. */
    fun verify(file: File, spec: ModelSpec, markerDir: File?, isCancelled: () -> Boolean): FileCheck? {
        if (!file.isFile) return FileCheck.MISSING
        if (file.length() != spec.sizeBytes) return FileCheck.SIZE_MISMATCH
        val actual = sha256(file, isCancelled) ?: return null // cancelled
        if (!actual.equals(spec.sha256, ignoreCase = true)) return FileCheck.HASH_MISMATCH
        runCatching { marker(file, markerDir).writeText(markerText(file, spec.sha256)) }
        return FileCheck.OK
    }

    fun deleteWithMarker(file: File, markerDir: File? = null) {
        marker(file, markerDir).delete()
        file.delete()
    }
}
