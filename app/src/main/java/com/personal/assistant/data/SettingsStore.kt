package com.personal.assistant.data

import com.personal.assistant.features.PrayerAlerts
import com.personal.assistant.features.QuietHours
import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.personal.assistant.actions.FlowSettings
import com.personal.assistant.ai.Profile
import com.personal.assistant.ai.WritingStyle

/**
 * Personal settings in EncryptedSharedPreferences. If the Keystore fails on a device,
 * falls back to private plain preferences so the app never crashes (see HANDOFF.md).
 * The interface language lives in plain preferences because it is not sensitive and is
 * read very early, before the activity is created.
 */
class SettingsStore(context: Context) : FlowSettings, com.personal.assistant.memory.MemorySwitches,
    com.personal.assistant.learning.LearningSwitches {
    private val app = context.applicationContext

    /** False when the Keystore failed and settings are kept without encryption. */
    var encrypted = true
        private set

    /** Opening the Keystore is slow, so it happens once and every SettingsStore shares the result. */
    private val secure: SharedPreferences = synchronized(SettingsStore::class.java) {
        shared ?: open(app).also { shared = it }
    }.let { (prefs, safe) ->
        encrypted = safe
        prefs
    }

    private val plain: SharedPreferences = app.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)

    var userName: String
        get() = secure.getString("user_name", "") ?: ""
        set(v) = secure.edit().putString("user_name", v).apply()

    private fun text(key: String) = secure.getString(key, "") ?: ""
    private fun putText(key: String, value: String) = secure.edit().putString(key, value).apply()

    /** What Anvo calls the user; empty falls back to [userName]. */
    var nickname: String
        get() = text("nickname")
        set(v) = putText("nickname", v)

    var job: String
        get() = text("job")
        set(v) = putText("job", v)

    var replyInstructions: String
        get() = text("reply_instructions")
        set(v) = putText("reply_instructions", v)

    /** A [WritingStyle.id]; empty is the default style. */
    var writingStyle: String
        get() = text("writing_style")
        set(v) = putText("writing_style", v)

    val displayName: String get() = nickname.ifBlank { userName }.trim()

    fun profile() = Profile(displayName, job, replyInstructions, WritingStyle.of(writingStyle))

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

    /** "Work finished" notifications (idea 62). */
    var notifyDone: Boolean
        get() = secure.getBoolean("notify_done", true)
        set(v) = setFlag("notify_done", v)

    /** The notification permission is asked for once on its own. */
    var askedNotify: Boolean
        get() = plain.getBoolean("asked_notify", false)
        set(v) = plain.edit().putBoolean("asked_notify", v).apply()

    /** Speech input language, "ar" or "en"; empty follows the interface language. */
    var voiceLang: String
        get() = secure.getString("voice_lang", "") ?: ""
        set(v) = secure.edit().putString("voice_lang", v).apply()

    /** Vibrate when listening starts or ends and when an action is confirmed. */
    var haptics: Boolean
        get() = secure.getBoolean("haptics", true)
        set(v) = secure.edit().putBoolean("haptics", v).apply()

    /** Reading speed of replies, 1 is normal. */
    var speechRate: Float
        get() = secure.getFloat("speech_rate", 1f)
        set(v) = secure.edit().putFloat("speech_rate", v).apply()

    /** The chosen reading voice of "ar" or "en"; empty leaves the engine's own. */
    fun voiceName(language: String): String = secure.getString("tts_voice_$language", "") ?: ""

    fun setVoiceName(language: String, name: String) = secure.edit().putString("tts_voice_$language", name).apply()

    /** "auto", "S", "M" or "L". */
    var memoryTier: String
        get() = secure.getString("memory_tier", "auto") ?: "auto"
        set(v) = secure.edit().putString("memory_tier", v).apply()

    private fun flag(key: String) = secure.getBoolean(key, false)
    private fun setFlag(key: String, on: Boolean) = secure.edit().putBoolean(key, on).apply()

    fun extra(extra: com.personal.assistant.features.Extra) = flag("extra_" + extra.id)
    fun setExtra(extra: com.personal.assistant.features.Extra, on: Boolean) = setFlag("extra_" + extra.id, on)

    /** Cards may be answered by voice (idea 124); off by default. */
    var voiceConfirm: Boolean
        get() = flag("voice_confirm")
        set(v) = setFlag("voice_confirm", v)

    var voiceWhenLocked: Boolean
        get() = flag("voice_when_locked")
        set(v) = setFlag("voice_when_locked", v)

    /** Press and hold the microphone to talk (idea 117) instead of stopping at silence. */
    var holdToTalk: Boolean
        get() = flag("hold_to_talk")
        set(v) = setFlag("hold_to_talk", v)

    /** Idea 36: listen again after a spoken reply to a spoken command. */
    var continuousVoice: Boolean
        get() = flag("continuous_voice")
        set(v) = setFlag("continuous_voice", v)

    /** Idea 102: speaking over a reply stops it. Experimental. */
    var bargeIn: Boolean
        get() = flag("barge_in")
        set(v) = setFlag("barge_in", v)

    override var memoryPaused: Boolean
        get() = flag("memory_paused")
        set(v) = setFlag("memory_paused", v)

    override var memorySensitive: Boolean
        get() = flag("memory_sensitive")
        set(v) = setFlag("memory_sensitive", v)

    /** On unless switched off. */
    override var chatSearch: Boolean
        get() = !flag("chat_search_off")
        set(v) = setFlag("chat_search_off", !v)

    override var logMisunderstood: Boolean
        get() = flag("log_misunderstood")
        set(v) = setFlag("log_misunderstood", v)

    /** On unless switched off. */
    override var askRating: Boolean
        get() = !flag("rating_ask_off")
        set(v) = setFlag("rating_ask_off", !v)

    var hideAmounts: Boolean
        get() = flag("hide_amounts")
        set(v) = setFlag("hide_amounts", v)

    var quietHours: Boolean
        get() = flag("quiet_hours")
        set(v) = setFlag("quiet_hours", v)

    var quietFrom: Int
        get() = secure.getInt("quiet_from", 22)
        set(v) = secure.edit().putInt("quiet_from", v).apply()

    var quietTo: Int
        get() = secure.getInt("quiet_to", 7)
        set(v) = secure.edit().putInt("quiet_to", v).apply()

    var exactReminders: Boolean
        get() = flag("exact_reminders")
        set(v) = setFlag("exact_reminders", v)

    var morningDigest: Boolean
        get() = flag("morning_digest")
        set(v) = setFlag("morning_digest", v)

    var morningMinute: Int
        get() = secure.getInt("morning_minute", 7 * 60)
        set(v) = secure.edit().putInt("morning_minute", v).apply()

    var weeklyDigest: Boolean
        get() = flag("weekly_digest")
        set(v) = setFlag("weekly_digest", v)

    var monthlyDigest: Boolean
        get() = flag("monthly_digest")
        set(v) = setFlag("monthly_digest", v)

    var breakReminder: Boolean
        get() = flag("break_reminder")
        set(v) = setFlag("break_reminder", v)

    var breakMinutes: Int
        get() = secure.getInt("break_minutes", 30)
        set(v) = secure.edit().putInt("break_minutes", v).apply()

    /** Start buttons follow the commands used most (idea 5). */
    var learnButtons: Boolean
        get() = secure.getBoolean("learn_buttons", true)
        set(v) = setFlag("learn_buttons", v)

    /** Days added to the Umm al-Qura date (idea 39), -2..2. */
    var hijriAdjust: Int
        get() = secure.getInt("hijri_adjust", 0)
        set(v) = secure.edit().putInt("hijri_adjust", v).apply()

    var birthdayReminders: Boolean
        get() = flag("birthday_reminders")
        set(v) = setFlag("birthday_reminders", v)

    /** Adhan alerts (idea 56); off by default. Quiet hours do not silence them: the user asked for them. */
    var adhanOn: Boolean
        get() = flag("adhan_on")
        set(v) = setFlag("adhan_on", v)

    var adhanBefore: Int
        get() = secure.getInt("adhan_before", 0)
        set(v) = secure.edit().putInt("adhan_before", v).apply()

    /** Indexes into Prayer.times; all five by default. */
    var adhanPrayers: Set<Int>
        get() = secure.getInt("adhan_prayers", 0b111101).let { mask -> PrayerAlerts.PRAYERS.filter { mask and (1 shl it) != 0 }.toSet() }
        set(v) = secure.edit().putInt("adhan_prayers", v.fold(0) { m, i -> m or (1 shl i) }).apply()

    fun quietNow(): Boolean =
        quietHours && QuietHours.contains(java.time.LocalTime.now().hour, quietFrom, quietTo)

    /** Set once the first-run assistant screen was finished or skipped. Not sensitive. */
    var onboardingDone: Boolean
        get() = plain.getBoolean("onboarding_done", false)
        set(v) = plain.edit().putBoolean("onboarding_done", v).apply()

    /** "system", "en" or "ar". */
    var uiLanguage: String
        get() = plain.getString(KEY_LANG, "system") ?: "system"
        set(v) = plain.edit().putString(KEY_LANG, v).apply()

    companion object {
        private var shared: Pair<SharedPreferences, Boolean>? = null

        private fun open(app: Context): Pair<SharedPreferences, Boolean> = try {
            CachedPrefs(
                EncryptedSharedPreferences.create(
                    "secure_settings",
                    MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
                    app,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            ) to true
        } catch (e: Exception) {
            CachedPrefs(app.getSharedPreferences("secure_settings_fallback", Context.MODE_PRIVATE)) to false
        }

        private const val UI_PREFS = "ui_settings"
        private const val KEY_LANG = "ui_language"

        fun readUiLanguage(context: Context): String =
            context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_LANG, "system") ?: "system"
    }
}
