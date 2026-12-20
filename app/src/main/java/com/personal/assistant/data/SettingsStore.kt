package com.personal.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

/**
 * Personal settings in EncryptedSharedPreferences. If the Keystore fails on a device,
 * falls back to private plain preferences so the app never crashes (see HANDOFF.md).
 * The interface language lives in plain preferences because it is not sensitive and is
 * read very early, before the activity is created.
 */
class SettingsStore(context: Context) {
    private val app = context.applicationContext

    private val secure: SharedPreferences = try {
        EncryptedSharedPreferences.create(
            "secure_settings",
            MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
            app,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        app.getSharedPreferences("secure_settings_fallback", Context.MODE_PRIVATE)
    }

    private val plain: SharedPreferences = app.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)

    var userName: String
        get() = secure.getString("user_name", "") ?: ""
        set(v) = secure.edit().putString("user_name", v).apply()

    var selfNumber: String
        get() = secure.getString("self_number", "") ?: ""
        set(v) = secure.edit().putString("self_number", v).apply()

    var countryCode: String
        get() = secure.getString("country_code", "") ?: ""
        set(v) = secure.edit().putString("country_code", v).apply()

    var modelEnabled: Boolean
        get() = secure.getBoolean("model_enabled", true)
        set(v) = secure.edit().putBoolean("model_enabled", v).apply()

    /** Whether replies are spoken aloud. */
    var speakReplies: Boolean
        get() = secure.getBoolean("speak_replies", true)
        set(v) = secure.edit().putBoolean("speak_replies", v).apply()

    /** "auto", "S", "M" or "L". */
    var memoryTier: String
        get() = secure.getString("memory_tier", "auto") ?: "auto"
        set(v) = secure.edit().putString("memory_tier", v).apply()

    /** "system", "en" or "ar". */
    var uiLanguage: String
        get() = plain.getString(KEY_LANG, "system") ?: "system"
        set(v) = plain.edit().putString(KEY_LANG, v).apply()

    companion object {
        private const val UI_PREFS = "ui_settings"
        private const val KEY_LANG = "ui_language"

        fun readUiLanguage(context: Context): String =
            context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_LANG, "system") ?: "system"
    }
}
