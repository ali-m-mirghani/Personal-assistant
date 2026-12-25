package com.personal.assistant

import android.app.Application
import android.os.Build
import com.personal.assistant.learning.CrashLog
import java.time.LocalDateTime

/** Writes down where the app crashed, then lets the system handle the crash as before. */
class AnvoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val settings by lazy { com.personal.assistant.data.SettingsStore(this) }
        com.personal.assistant.features.Extras.read = { settings.extra(it) }
        val log = CrashLog(filesDir)
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()
        val device = "Android ${Build.VERSION.RELEASE} | ${Build.MANUFACTURER} ${Build.MODEL}"
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { log.record(error, version, device, LocalDateTime.now().withNano(0).toString()) }
            before?.uncaughtException(thread, error)
        }
    }
}
