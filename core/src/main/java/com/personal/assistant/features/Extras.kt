package com.personal.assistant.features

/** Optional features. All are locked until the user opens them in Settings, and can be locked again. */
enum class Extra(val id: String) {
    PAPERS("papers"), MEMES("memes"), STUDY("study"), EXPERTS("experts"), ANALYSIS("analysis"),
    NOVELS("novels"), TONGUE("tongue"), KEYLOCK("keylock"), COMPANION("companion"), STUBBORN("stubborn")
}

object Extras {
    /** Set once at start-up from the settings; until then everything is locked. */
    @Volatile var read: (Extra) -> Boolean = { false }

    fun on(extra: Extra) = read(extra)

    fun locked(arabic: Boolean) =
        if (arabic) "هذه الميزة مقفلة. افتحها من الإعدادات ← ميزات إضافية."
        else "This feature is locked. Open it in Settings → Extra features."
}
