package com.personal.assistant.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * The language of the window: Arabic unless English was chosen in Settings. What a command answers still
 * follows the language it was typed in where the shared logic already does that.
 */
object Lang {
    private val file = File(System.getProperty("user.home"), ".anvo/lang.txt")

    var english by mutableStateOf(runCatching { file.readText().trim() == "en" }.getOrDefault(false))
        private set

    fun choose(inEnglish: Boolean) {
        english = inEnglish
        runCatching { file.parentFile.mkdirs(); file.writeText(if (inEnglish) "en" else "ar") }
    }
}

fun tr(ar: String, en: String): String = if (Lang.english) en else ar
