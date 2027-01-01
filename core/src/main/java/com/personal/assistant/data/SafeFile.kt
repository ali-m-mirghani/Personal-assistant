package com.personal.assistant.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Idea 169: every data file is written beside itself first and then renamed over the old one, so a write that
 * is cut off leaves the old file whole. The temporary name is fixed, so whoever deletes a file can delete it too.
 */
object SafeFile {
    const val SUFFIX = ".tmp"

    fun temp(file: File) = File(file.path + SUFFIX)

    fun write(file: File, text: String) = write(file) { it.write(text.toByteArray(Charsets.UTF_8)) }

    fun write(file: File, bytes: ByteArray) = write(file) { it.write(bytes) }

    /** Throws [IOException] when it could not be done; [file] is then as it was. */
    @Synchronized
    fun write(file: File, body: (OutputStream) -> Unit) {
        val part = temp(file)
        try {
            FileOutputStream(part).use {
                body(it)
                it.flush()
                it.fd.sync()
            }
            // Windows does not rename over a file that exists; Files.move does.
            if (!part.renameTo(file)) Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            part.delete()
        }
    }

    /** Deletes [file] and what a cut off write may have left of it. */
    fun delete(file: File): Boolean {
        temp(file).delete()
        return file.delete()
    }
}
