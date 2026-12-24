package com.personal.assistant.local

import java.io.File
import java.io.IOException

/**
 * Idea 175: the model kept in a folder of the user's own files, so it survives a reinstall. It is moved, never
 * duplicated: the source goes only after the copy passed its SHA-256 check and [works] could use it.
 */
object ModelFolder {
    enum class Result { OK, MISSING, NO_SPACE, CANNOT_WRITE, BAD_COPY, NOT_LOADABLE, CANCELLED }

    private const val MARGIN = 50L * 1024 * 1024

    /**
     * The file path behind a folder picked with Android's picker, or null when it has none that llama.cpp
     * could open (a cloud provider, the Downloads provider). [primary] is the shared storage root.
     */
    fun path(authority: String?, treeId: String, primary: String): String? {
        if (authority != "com.android.externalstorage.documents") return null
        val volume = treeId.substringBefore(':')
        val rest = treeId.substringAfter(':', "").trim('/')
        if (volume.isEmpty() || volume == ".." || rest.split('/').any { it == ".." }) return null
        val root = when (volume) {
            "primary" -> primary
            "home" -> "$primary/Documents"
            else -> "/storage/$volume"
        }
        return if (rest.isEmpty()) root else "$root/$rest"
    }

    /**
     * Moves [source] to [dest]. A good file already at [dest] is used as it is (after a reinstall, [source]
     * is then missing). Whatever fails, [source] stays.
     */
    fun move(
        source: File, dest: File, spec: ModelSpec, markerDir: File,
        cancelled: () -> Boolean = { false },
        progress: (Long) -> Unit = {},
        verifying: () -> Unit = {},
        works: (File) -> Boolean = { true }
    ): Result {
        val part = File(dest.path + ".part")
        var made = false
        try {
            var good = dest.isFile && dest.length() == spec.sizeBytes &&
                ModelFiles.sha256(dest, cancelled).equals(spec.sha256, ignoreCase = true)
            if (cancelled()) return Result.CANCELLED
            if (!good) {
                if (!source.isFile) return if (dest.isFile) Result.BAD_COPY else Result.MISSING
                val parent = dest.parentFile ?: return Result.CANNOT_WRITE
                if (!parent.isDirectory && !parent.mkdirs()) return Result.CANNOT_WRITE
                if (parent.usableSpace < source.length() + MARGIN) return Result.NO_SPACE
                var copied = 0L
                source.inputStream().use { input ->
                    part.outputStream().use { out ->
                        val buffer = ByteArray(256 * 1024)
                        while (!cancelled()) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            copied += n
                            progress(copied)
                        }
                    }
                }
                if (cancelled()) return Result.CANCELLED
                verifying()
                val sha = ModelFiles.sha256(part, cancelled) ?: return Result.CANCELLED
                if (part.length() != spec.sizeBytes || !sha.equals(spec.sha256, ignoreCase = true)) return Result.BAD_COPY
                if (dest.exists() && !dest.delete()) return Result.CANNOT_WRITE
                if (!part.renameTo(dest)) return Result.CANNOT_WRITE
                made = true
                good = true
            }
            verifying()
            if (ModelFiles.verify(dest, spec, markerDir, cancelled) != FileCheck.OK) return Result.CANCELLED
            if (!works(dest)) {
                // Our own copy is removed; a file the user already had there is left alone.
                if (made) ModelFiles.deleteWithMarker(dest, markerDir)
                return Result.NOT_LOADABLE
            }
            // Only the file: the marker has the same name and now describes [dest].
            if (source.isFile && source.canonicalFile != dest.canonicalFile) source.delete()
            return Result.OK
        } catch (e: IOException) {
            return Result.CANNOT_WRITE
        } catch (e: SecurityException) {
            return Result.CANNOT_WRITE
        } finally {
            part.delete()
        }
    }
}
