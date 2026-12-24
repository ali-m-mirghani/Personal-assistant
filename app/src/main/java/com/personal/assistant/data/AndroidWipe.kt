package com.personal.assistant.data

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import com.personal.assistant.features.Alerts
import com.personal.assistant.local.DownloadService
import com.personal.assistant.local.LocalModels
import com.personal.assistant.net.cancelWatches
import com.personal.assistant.tasks.AndroidTaskScheduler
import com.personal.assistant.tasks.Reminders
import com.personal.assistant.tasks.taskStore
import java.io.File

object AndroidWipe {
    /** Cancels every pending alarm, then deletes files and all preferences. Call [restart] after a success. */
    fun erase(context: Context, includeModels: Boolean): Boolean {
        val app = context.applicationContext
        // Alarms first: the task alarms are only known while the task list exists.
        val alarms = runCatching {
            val scheduler = AndroidTaskScheduler(app)
            taskStore(app).all().forEach { scheduler.cancel(it) }
            Reminders.cancelDigests(app)
            cancelWatches(app)
            Alerts.cancelAll(app)
            com.personal.assistant.features.AndroidPlaces.cancel(app, com.personal.assistant.features.Places(app.filesDir).reminders().map { it.id })
        }.isSuccess
        LocalModels.peek()?.manager?.pause()
        app.stopService(Intent(app, DownloadService::class.java))
        (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancelAll()

        // Folder permissions live in Android, not in the files removed below.
        app.contentResolver.persistedUriPermissions.forEach {
            val flags = (if (it.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                (if (it.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            runCatching { app.contentResolver.releasePersistableUriPermission(it.uri, flags) }
        }

        var ok = DataWipe.deleteFiles(app.filesDir, app.cacheDir, includeModels)
        // Settings, keys, appearance and the rest. commit(): the process ends right after.
        File(app.applicationInfo.dataDir, "shared_prefs").list().orEmpty()
            .filter { it.endsWith(".xml") }
            .forEach {
                val prefs = app.getSharedPreferences(it.removeSuffix(".xml"), Context.MODE_PRIVATE)
                ok = prefs.edit().clear().commit() && ok
            }
        return alarms && ok
    }

    /** A new process, so nothing held in memory (chat, keys, settings) is written back. */
    fun restart(context: Context) {
        val app = context.applicationContext
        val main = app.packageManager.getLaunchIntentForPackage(app.packageName)?.component
        if (main != null) app.startActivity(Intent.makeRestartActivityTask(main))
        Runtime.getRuntime().exit(0)
    }
}
