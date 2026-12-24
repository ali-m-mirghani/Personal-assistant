package com.personal.assistant.net

import com.personal.assistant.data.SettingsStore
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.personal.assistant.R

private const val ACTION_CHECK = "com.personal.assistant.WATCH"
private const val CHANNEL = "watches"

private fun watchIntent(app: Context): PendingIntent = PendingIntent.getBroadcast(
    app, 0, Intent(app, WatchReceiver::class.java).setAction(ACTION_CHECK),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
)

fun cancelWatches(context: Context) {
    val app = context.applicationContext
    (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(watchIntent(app))
}

/** Sets an inexact check about every six hours while there is something to watch, and stops it otherwise. */
fun scheduleWatches(context: Context) {
    val app = context.applicationContext
    val alarms = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = watchIntent(app)
    if (Watches(app.filesDir).all().isEmpty()) alarms.cancel(intent)
    else alarms.setInexactRepeating(
        AlarmManager.RTC, System.currentTimeMillis() + AlarmManager.INTERVAL_HALF_DAY / 2,
        AlarmManager.INTERVAL_HALF_DAY / 2, intent
    )
}

class WatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> scheduleWatches(context)
            ACTION_CHECK -> {
                if (!AndroidKeys.get(context).flag(Keys.ONLINE)) return
                val app = context.applicationContext
                val pending = goAsync()
                Thread {
                    try {
                        Watches(app.filesDir).check(HttpsTransport()).forEach { notify(app, it) }
                    } catch (e: RuntimeException) {
                        // the next check tries again
                    } finally {
                        pending.finish()
                    }
                }.start()
            }
        }
    }

    private fun notify(context: Context, watch: Watch) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!manager.areNotificationsEnabled()) return
        // In quiet hours a second, silent channel is used: a channel's sound cannot be changed per notification.
        val quiet = SettingsStore(context).quietNow()
        val channel = if (quiet) CHANNEL + "_quiet" else CHANNEL
        manager.createNotificationChannel(
            NotificationChannel(
                channel, context.getString(if (quiet) R.string.channel_watches_quiet else R.string.channel_watches),
                if (quiet) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        val open = PendingIntent.getActivity(
            context, watch.url.hashCode(), Intent(Intent.ACTION_VIEW, Uri.parse(watch.url)), PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            watch.url.hashCode(),
            Notification.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(context.getString(R.string.channel_watches))
                .setContentText(watch.url)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }
}
