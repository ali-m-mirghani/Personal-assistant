package com.personal.assistant.data

import java.io.File

/** The files part of "erase all my data" (idea 125). */
object DataWipe {
    /** Downloaded and imported models, in filesDir. Kept unless the user asks. */
    const val MODELS = "models"

    fun confirmed(typed: String): Boolean = typed.trim().lowercase() in setOf("حذف", "delete")

    /** Empties both folders. False when something could not be deleted; the rest is still attempted. */
    fun deleteFiles(filesDir: File, cacheDir: File, includeModels: Boolean): Boolean {
        val targets = filesDir.listFiles().orEmpty().filter { includeModels || it.name != MODELS } +
            cacheDir.listFiles().orEmpty()
        return targets.map { it.deleteRecursively() }.all { it }
    }
}
