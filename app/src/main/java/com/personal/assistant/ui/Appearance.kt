package com.personal.assistant.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Everything the user can change about the look. The defaults are the look of earlier versions. */
data class Look(
    val mode: Int = SYSTEM,
    /** 0 sans, 1 serif, 2 monospace. */
    val font: Int = 0,
    /** 0 serif, 1 same as the interface, 2 monospace. */
    val responseFont: Int = 1,
    /** "#RRGGBB", or empty for the theme's own colour. */
    val accent: String = "",
    val background: String = "",
    val bubble: String = "",
    val textPercent: Int = 100,
    val linePercent: Int = 100,
    val corner: Int = 18,
    val spacing: Int = 16,
    val userBubble: Boolean = true,
    /** Imported reading fonts (see [ReadingFonts]); empty means the phone's own. */
    val latinFont: String = "",
    val arabicFont: String = "",
    /** [NEW] or [CLASSIC]. */
    val style: Int = NEW,
) {
    val classic get() = style == CLASSIC

    companion object {
        const val LIGHT = 1
        const val DARK = 2
        const val SYSTEM = 0
        const val NEW = 0
        const val CLASSIC = 1

        /** 0xFFRRGGBB, or null when the text is not a colour. */
        fun color(hex: String): Long? {
            val digits = hex.trim().removePrefix("#")
            if (digits.length != 6) return null
            return digits.toLongOrNull(16)?.takeIf { it >= 0 }?.let { it or 0xFF000000L }
        }
    }
}

/** The current look. Compose redraws when it changes; plain preferences keep it. */
object Appearance {
    var look by mutableStateOf(Look())
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(context)
        val d = Look()
        look = Look(
            p.getInt("mode", d.mode), p.getInt("font", d.font), p.getInt("response_font", d.responseFont),
            p.getString("accent", "") ?: "", p.getString("background", "") ?: "", p.getString("bubble", "") ?: "",
            p.getInt("text", d.textPercent), p.getInt("line", d.linePercent), p.getInt("corner", d.corner),
            p.getInt("spacing", d.spacing), p.getBoolean("user_bubble", d.userBubble),
            p.getString("latin_font", "") ?: "", p.getString("arabic_font", "") ?: "",
            p.getInt("style", d.style),
        )
    }

    fun set(context: Context, value: Look) {
        look = value
        prefs(context).edit()
            .putInt("mode", value.mode).putInt("font", value.font).putInt("response_font", value.responseFont)
            .putString("accent", value.accent).putString("background", value.background).putString("bubble", value.bubble)
            .putInt("text", value.textPercent).putInt("line", value.linePercent).putInt("corner", value.corner)
            .putInt("spacing", value.spacing).putBoolean("user_bubble", value.userBubble)
            .putString("latin_font", value.latinFont).putString("arabic_font", value.arabicFont)
            .putInt("style", value.style)
            .apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
}
