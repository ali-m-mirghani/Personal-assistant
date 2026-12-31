package com.personal.assistant.lang

import java.util.Locale

/** The words used where a mark would go: the identity has no emoji or pictographs in any text. */
object Marks {
    private val arabic get() = Locale.getDefault().language == "ar"
    val done get() = if (arabic) "تم" else "Done"
    val failed get() = if (arabic) "تعذر" else "Failed"
    val warning get() = if (arabic) "تنبيه:" else "Warning:"
}
