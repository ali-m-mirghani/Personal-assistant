package com.personal.assistant.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.personal.assistant.R

/** Every notification channel of the app. Ids and importance must match the places that post to them. */
enum class NotificationKind(val channel: String, val label: Int, private val importance: Int) {
    TASKS("tasks", R.string.channel_tasks, NotificationManager.IMPORTANCE_HIGH),
    WATCHES("watches", R.string.channel_watches, NotificationManager.IMPORTANCE_DEFAULT),
    WATCHES_QUIET("watches_quiet", R.string.channel_watches_quiet, NotificationManager.IMPORTANCE_LOW),
    DOWNLOAD("download", R.string.channel_download, NotificationManager.IMPORTANCE_LOW),
    ADHAN("adhan", R.string.channel_adhan, NotificationManager.IMPORTANCE_HIGH),
    BIRTHDAYS("birthdays", R.string.channel_birthdays, NotificationManager.IMPORTANCE_HIGH),
    DONE("done", R.string.channel_done, NotificationManager.IMPORTANCE_DEFAULT),
    SUMMARIES("summaries", R.string.channel_summaries, NotificationManager.IMPORTANCE_DEFAULT),
    PLACES("places", R.string.channel_places, NotificationManager.IMPORTANCE_HIGH);

    /** Creates the channel so its system screen exists. The user's own choices are never overwritten. */
    fun ensure(context: Context, manager: NotificationManager) =
        manager.createNotificationChannel(NotificationChannel(channel, context.getString(label), importance))

    /** A channel not created yet counts as on. */
    fun enabled(manager: NotificationManager): Boolean =
        manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE
}
