package com.personal.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.personal.assistant.actions.FlowSettings

/**
 * Personal settings in EncryptedSharedPreferences. If the Keystore fails on a device,
 * falls back to private plain preferences so the app never crashes (see HANDOFF.md).
 * The interface language lives in plain preferences because it is not sensitive and is
 * read very early, before the activity is created.
 */
class SettingsStore(context: Context) : FlowSettings {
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

    override var selfNumber: String
        get() = secure.getString("self_number", "") ?: ""
        set(v) = secure.edit().putString("self_number", v).apply()

    override var countryCode: String
        get() = secure.getString("country_code", "") ?: ""
        set(v) = secure.edit().putString("country_code", v).apply()

    /**
     * Phone calls: false (default) opens the dialer with the number, true places the call directly after
     * the user confirms (needs the CALL_PHONE permission, asked only then).
     */
    var directCall: Boolean
        get() = secure.getBoolean("direct_call", false)
        set(v) = secure.edit().putBoolean("direct_call", v).apply()

    /** File name of the chosen Whisper model; empty means the system recognizer. */
    var speechModel: String
        get() = secure.getString("speech_model", "") ?: ""
        set(v) = secure.edit().putString("speech_model", v).apply()

    /** Shorter Whisper encoding for short recordings: quicker, may be less accurate. */
    var fastSpeech: Boolean
        get() = secure.getBoolean("speech_fast", false)
        set(v) = secure.edit().putBoolean("speech_fast", v).apply()

    /** 0 no lock, 1 the whole app, 2 the memory screen only. */
    var lockMode: Int
        get() = secure.getInt("lock_mode", 0)
        set(v) = secure.edit().putInt("lock_mode", v).apply()

    var modelEnabled: Boolean
        get() = secure.getBoolean("model_enabled", true)
        set(v) = secure.edit().putBoolean("model_enabled", v).apply()

    /** Download the model over mobile data too (default false: Wi-Fi or any unmetered network only). */
    var allowMobileDownload: Boolean
        get() = secure.getBoolean("allow_mobile_download", false)
        set(v) = secure.edit().putBoolean("allow_mobile_download", v).apply()

    /** Whether replies are spoken aloud. */
    var speakReplies: Boolean
        get() = secure.getBoolean("speak_replies", true)
        set(v) = secure.edit().putBoolean("speak_replies", v).apply()

    /** Keep the conversation on this phone (off by default). */
    var saveHistory: Boolean
        get() = secure.getBoolean("save_history", false)
        set(v) = secure.edit().putBoolean("save_history", v).apply()

    /** "auto", "S", "M" or "L". */
    var memoryTier: String
        get() = secure.getString("memory_tier", "auto") ?: "auto"
        set(v) = secure.edit().putString("memory_tier", v).apply()

    /** Set once the first-run assistant screen was finished or skipped. Not sensitive. */
    var onboardingDone: Boolean
        get() = plain.getBoolean("onboarding_done", false)
        set(v) = plain.edit().putBoolean("onboarding_done", v).apply()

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
