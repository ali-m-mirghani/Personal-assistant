package com.personal.assistant.notify

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.personal.assistant.MainActivity
import com.personal.assistant.R
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.features.ChatPresence
import com.personal.assistant.features.Completion
import com.personal.assistant.ui.LocaleContext

/**
 * Tells the user that work finished while the chat was not in front (idea 62). It never carries the reply,
 * the chat's title or any name, so the lock screen has nothing to show whatever the phone's settings.
 */
object DoneNotifier {
    /** The intent asks for the chat screen; [EXTRA_CHAT] may name the conversation. */
    const val EXTRA_OPEN = "open_chat"
    const val EXTRA_CHAT = "chat_id"
    private const val ID = 71
    private const val DOWNLOAD_ID = 72

    fun post(context: Context, kind: Completion.Kind, chat: String?) {
        if (ChatPresence.visible) return
        val app = context.applicationContext
        val language = SettingsStore.readUiLanguage(app)
        val texts = LocaleContext.forLanguage(app, language.takeIf { it == "ar" || it == "en" })
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        NotificationKind.DONE.ensure(texts, manager)
        val title = texts.getString(
            when (kind) {
                Completion.Kind.DONE -> R.string.done_reply
                Completion.Kind.FAILED -> R.string.done_failed
                Completion.Kind.WAITING -> R.string.done_waiting
                Completion.Kind.DOWNLOADED -> R.string.done_download
            }
        )
        val open = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_OPEN, true)
        if (chat != null) open.putExtra(EXTRA_CHAT, chat)
        val id = if (kind == Completion.Kind.DOWNLOADED) DOWNLOAD_ID else ID
        val notification = Notification.Builder(app, NotificationKind.DONE.channel)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(texts.getString(R.string.done_open))
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(
                PendingIntent.getActivity(app, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            )
            .build()
        runCatching { manager.notify(id, notification) }
    }

    /** The user is looking at the chat again. */
    fun clear(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(ID)
        manager.cancel(DOWNLOAD_ID)
    }
}
