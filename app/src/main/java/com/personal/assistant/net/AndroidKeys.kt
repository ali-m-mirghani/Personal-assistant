package com.personal.assistant.net

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

/** Encrypted on the phone, never in the repository. */
class AndroidKeys private constructor(private val prefs: SharedPreferences) : Keys {
    override fun get(id: String): String = prefs.getString(id, "") ?: ""
    override fun set(id: String, value: String) = prefs.edit().putString(id, value).apply()

    companion object {
        @Volatile private var instance: Keys? = null

        /** True after [get] had to fall back to unencrypted storage for the service keys. */
        @Volatile var unencrypted = false
            private set

        fun get(context: Context): Keys = instance ?: synchronized(this) {
            instance ?: create(context.applicationContext).also { instance = it }
        }

        private fun create(app: Context): Keys {
            // Same fallback as SettingsStore: a broken Keystore must not crash the app.
            val prefs = try {
                EncryptedSharedPreferences.create(
                    "online_keys",
                    MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
                    app,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (e: Exception) {
                unencrypted = true
                app.getSharedPreferences("online_keys_fallback", Context.MODE_PRIVATE)
            }
            return AndroidKeys(prefs)
        }
    }
}
