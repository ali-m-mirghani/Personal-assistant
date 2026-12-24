package com.personal.assistant.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import com.personal.assistant.features.FontFiles
import java.io.ByteArrayOutputStream
import java.io.File

/** Font files the user imports for reading (idea 121): one for Latin text, one for Arabic. */
object ReadingFonts {
    private val cache = HashMap<String, Typeface?>()

    private fun folder(context: Context) = File(context.filesDir, "fonts").apply { mkdirs() }

    /** The new file name, or null when the chosen file is not a usable font. */
    fun import(context: Context, uri: Uri, arabic: Boolean): String? = try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (out.size() <= FontFiles.MAX_BYTES) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }
        if (bytes == null || bytes.size > FontFiles.MAX_BYTES || !FontFiles.looksLikeFont(bytes)) null
        else {
            val prefix = if (arabic) "arabic-" else "latin-"
            val file = File(folder(context), prefix + System.currentTimeMillis())
            file.writeBytes(bytes)
            if (Typeface.Builder(file).build() == null) {
                file.delete()
                null
            } else {
                folder(context).listFiles()?.filter { it.name.startsWith(prefix) && it.name != file.name }
                    ?.forEach { it.delete() }
                file.name
            }
        }
    } catch (e: Exception) {
        null
    }

    fun typeface(context: Context, name: String): Typeface? {
        if (name.isEmpty()) return null
        return cache.getOrPut(name) {
            val file = File(folder(context), name)
            try {
                if (file.exists()) Typeface.Builder(file).build() else null
            } catch (e: Exception) {
                null
            }
        }
    }
}
