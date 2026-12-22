package com.personal.assistant.tasks

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.personal.assistant.MainActivity
import com.personal.assistant.R
import java.io.File
import java.time.ZonedDateTime

private const val ACTION_TASK = "com.personal.assistant.TASK"
private const val EXTRA_ID = "id"
private const val CHANNEL = "tasks"

fun taskStore(context: Context) = TaskStore(File(context.applicationContext.filesDir, "tasks.txt"))

/** Inexact alarms (no extra permission): the system may deliver them a few minutes late to save battery. */
class AndroidTaskScheduler(context: Context) : TaskScheduler {
    private val app = context.applicationContext
    private val alarms get() = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val notifications get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun intent(task: Task): PendingIntent = PendingIntent.getBroadcast(
        app, task.id,
        Intent(app, TaskReceiver::class.java).setAction(ACTION_TASK).putExtra(EXTRA_ID, task.id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    override fun schedule(task: Task) = alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, task.atMillis, intent(task))

    override fun cancel(task: Task) = alarms.cancel(intent(task))

    override fun canNotify(): Boolean = notifications.areNotificationsEnabled()

    override fun openNotificationSettings() {
        try {
            app.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: RuntimeException) {
            // the message still tells the user what to allow
        }
    }
}

/** Shows a due task, and sets the alarms again after a restart or an update (the system drops them). */
class TaskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = taskStore(context)
        when (intent.action) {
            ACTION_TASK -> store.all().firstOrNull { it.id == intent.getIntExtra(EXTRA_ID, -1) }
                ?.let { show(context, store, it) }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val scheduler = AndroidTaskScheduler(context)
                for (task in store.all()) {
                    if (task.atMillis <= System.currentTimeMillis()) show(context, store, task)
                    else scheduler.schedule(task)
                }
            }
        }
    }

    private fun show(context: Context, store: TaskStore, task: Task) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Without the permission the task stays in the list, so it is not lost.
        if (!manager.areNotificationsEnabled()) {
            // A repeating one still moves on to its next time.
            store.next(task, ZonedDateTime.now())?.let { AndroidTaskScheduler(context).schedule(it) }
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_tasks), NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            task.id,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(context.getString(R.string.channel_tasks))
                .setContentText(task.title)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
        val next = store.next(task, ZonedDateTime.now())
        if (next != null) AndroidTaskScheduler(context).schedule(next) else store.remove(task.id)
    }
}
