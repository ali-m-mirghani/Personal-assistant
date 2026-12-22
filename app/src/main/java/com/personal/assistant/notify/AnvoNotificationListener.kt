package com.personal.assistant.notify

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.os.Bundle
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat

/** Only gives access to what is on the status bar now. It keeps nothing and reacts to nothing. */
class AnvoNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        instance = this
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    companion object {
        @Volatile var instance: AnvoNotificationListener? = null
    }
}

class AndroidNotificationSource(context: Context) : NotificationSource {
    private val app = context.applicationContext

    override fun hasAccess(): Boolean = app.packageName in NotificationManagerCompat.getEnabledListenerPackages(app)

    override fun current(): List<NotificationItem>? {
        val listener = AnvoNotificationListener.instance
        if (listener == null) {
            NotificationListenerService.requestRebind(ComponentName(app, AnvoNotificationListener::class.java))
            return null
        }
        return try {
            listener.activeNotifications.orEmpty()
                .filter { it.packageName != app.packageName && !it.isOngoing }
                .map { toItem(it) }
        } catch (e: RuntimeException) { // includes SecurityException when access was just removed
            null
        }
    }

    private fun toItem(sbn: StatusBarNotification): NotificationItem {
        val extras = sbn.notification.extras
        val pm = app.packageManager
        val label = try {
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) {
            sbn.packageName
        }
        return NotificationItem(
            label,
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
            sbn.postTime,
            sbn.key,
            replyAction(sbn.notification) != null
        )
    }

    private fun replyAction(n: Notification): Notification.Action? =
        n.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() }

    override fun clear(): Boolean {
        val listener = AnvoNotificationListener.instance ?: return false
        return try {
            listener.cancelAllNotifications()
            true
        } catch (e: RuntimeException) {
            false
        }
    }

    /** Sends [text] through the notification's own reply button. Called only after the user confirmed it. */
    override fun reply(key: String, text: String): Boolean {
        val listener = AnvoNotificationListener.instance ?: return false
        return try {
            val sbn = listener.activeNotifications.orEmpty().firstOrNull { it.key == key } ?: return false
            val action = replyAction(sbn.notification) ?: return false
            val inputs = action.remoteInputs ?: return false
            val intent = Intent()
            val results = Bundle()
            inputs.forEach { results.putCharSequence(it.resultKey, text) }
            RemoteInput.addResultsToIntent(inputs, intent, results)
            action.actionIntent.send(app, 0, intent)
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        } catch (e: RuntimeException) {
            false
        }
    }

    override fun openAccessSettings() {
        try {
            app.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: RuntimeException) {
            // the message still tells the user where to go
        }
    }
}
