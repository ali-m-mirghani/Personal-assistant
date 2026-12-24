package com.personal.assistant.tasks

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.personal.assistant.MainActivity
import com.personal.assistant.R
import com.personal.assistant.actions.WhatsAppLinks
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.features.AndroidCalendarSource
import com.personal.assistant.features.Alerts
import com.personal.assistant.features.Features
import com.personal.assistant.features.QuietHours
import com.personal.assistant.notify.NotificationKind
import com.personal.assistant.ui.LocaleContext
import java.io.File
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

private const val ACTION_TASK = "com.personal.assistant.TASK"
private const val ACTION_DIGEST = "com.personal.assistant.DIGEST"
private const val ACTION_DONE = "com.personal.assistant.TASK_DONE"
private const val ACTION_LATER = "com.personal.assistant.TASK_LATER"
private const val EXTRA_ID = "id"
private const val EXTRA_KEY = "key"
private const val DIGEST_ID = 80

fun taskStore(context: Context) = TaskStore(File(context.applicationContext.filesDir, "tasks.txt"))
fun reminderLog(context: Context) = ReminderLog(File(context.applicationContext.filesDir, "reminder_log.txt"))

private fun prayerTimes(context: Context): Recurrence.PrayerTimes? {
    val features = Features(context.filesDir)
    val city = features.savedCity() ?: return null
    return Recurrence.prayerTimes(city, features.savedMethod() ?: city.method)
}

/** Exact only when the user chose it and Android allows it; otherwise a few minutes late at most. */
private fun setAlarm(context: Context, at: Long, operation: PendingIntent, exact: Boolean) {
    val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    if (exact && Alerts.canExact(context)) {
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
            return
        } catch (e: SecurityException) {
            // the permission was taken back just now
        }
    }
    alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
}

class AndroidTaskScheduler(context: Context) : TaskScheduler {
    private val app = context.applicationContext
    private val alarms get() = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val notifications get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun intent(task: Task): PendingIntent = PendingIntent.getBroadcast(
        app, task.id,
        Intent(app, TaskReceiver::class.java).setAction(ACTION_TASK).putExtra(EXTRA_ID, task.id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    override fun schedule(task: Task) =
        setAlarm(app, task.atMillis, intent(task), SettingsStore(app).exactReminders)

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

/** All reminder and summary alarms. */
object Reminders {
    /** Sets every alarm again. A time that passed fires at once. Prayer reminders follow the city and the clock. */
    fun reschedule(context: Context) {
        val app = context.applicationContext
        val store = taskStore(app)
        val scheduler = AndroidTaskScheduler(app)
        val times = prayerTimes(app)
        val now = ZonedDateTime.now()
        for (task in store.all()) {
            var current = task
            if (task.prayer >= 0 && times != null && task.atMillis > now.toInstant().toEpochMilli()) {
                val date = Instant.ofEpochMilli(task.atMillis - task.offset * 60_000L).atZone(now.zone).toLocalDate()
                val at = if (task.repeats) Recurrence.next(task, now, times)
                else times.at(task.prayer, date)?.plusSeconds(task.offset * 60L)?.toEpochMilli()
                if (at != null && at > now.toInstant().toEpochMilli()) {
                    current = task.copy(atMillis = at)
                    store.update(current)
                }
            }
            scheduler.schedule(current)
        }
        digests(app)
    }

    private fun digestIntent(context: Context, kind: Digest) = PendingIntent.getBroadcast(
        context, DIGEST_ID + kind.ordinal,
        Intent(context, TaskReceiver::class.java).setAction(ACTION_DIGEST).putExtra(EXTRA_KEY, kind.name),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun on(settings: SettingsStore, kind: Digest) = when (kind) {
        Digest.MORNING -> settings.morningDigest
        Digest.WEEKLY -> settings.weeklyDigest
        Digest.MONTHLY -> settings.monthlyDigest
    }

    /** Automatic summaries wait for the end of the quiet hours. */
    fun digests(context: Context) {
        val app = context.applicationContext
        val settings = SettingsStore(app)
        val alarms = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (kind in Digest.values()) {
            val operation = digestIntent(app, kind)
            if (!on(settings, kind)) {
                alarms.cancel(operation)
                continue
            }
            val at = Digests.nextTime(
                kind, ZonedDateTime.now(), settings.morningMinute,
                { settings.quietHours && QuietHours.contains(it, settings.quietFrom, settings.quietTo) }, settings.quietTo
            )
            setAlarm(app, at.toInstant().toEpochMilli(), operation, false)
        }
    }

    fun cancelDigests(context: Context) {
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        Digest.values().forEach { alarms.cancel(digestIntent(context.applicationContext, it)) }
    }
}

/** Shows due reminders and summaries, answers their buttons, and sets the alarms again when the system drops them. */
class TaskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val store = taskStore(app)
        when (intent.action) {
            ACTION_TASK -> store.all().firstOrNull { it.id == intent.getIntExtra(EXTRA_ID, -1) }?.let {
                // An alarm left over from before a restore may name a task that is not due.
                if (it.atMillis > System.currentTimeMillis() + 60_000) AndroidTaskScheduler(app).schedule(it)
                else show(app, store, it)
            }
            ACTION_DONE, ACTION_LATER -> answer(app, intent.getStringExtra(EXTRA_KEY) ?: return, intent.action == ACTION_LATER)
            ACTION_DIGEST -> {
                val kind = Digest.values().firstOrNull { it.name == intent.getStringExtra(EXTRA_KEY) } ?: return
                digest(app, kind)
                Reminders.digests(app)
            }
            else -> Reminders.reschedule(app)
        }
    }

    private fun texts(context: Context) =
        LocaleContext.forLanguage(context, SettingsStore.readUiLanguage(context).takeIf { it == "ar" || it == "en" })

    private fun manager(context: Context) = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun open(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    /** Nothing of the content shows on a locked screen. */
    private fun builder(context: Context, kind: NotificationKind, title: String, body: String): Notification.Builder {
        val public = Notification.Builder(context, kind.channel)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .build()
        return Notification.Builder(context, kind.channel)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setAutoCancel(true)
    }

    /** Opens WhatsApp with the text typed; the user presses Send there. */
    private fun whatsApp(context: Context, entry: LogEntry): PendingIntent {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(WhatsAppLinks.chatUrl(entry.phone, entry.body)))
        WhatsAppLinks.packagesFor(false).firstOrNull {
            runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess
        }?.let { view.setPackage(it) }
        return PendingIntent.getActivity(context, entry.key.hashCode(), view, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun button(context: Context, entry: LogEntry, action: String, label: String): Notification.Action {
        val intent = Intent(context, TaskReceiver::class.java).setAction(action)
            .setData(Uri.parse("anvo://task/" + Uri.encode(entry.key)))
            .putExtra(EXTRA_KEY, entry.key)
        val pending = PendingIntent.getBroadcast(context, entry.key.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(null as android.graphics.drawable.Icon?, label, pending).build()
    }

    private fun show(context: Context, store: TaskStore, task: Task) {
        val manager = manager(context)
        val log = reminderLog(context)
        val now = System.currentTimeMillis()
        // Without the permission a single reminder stays in the list, so it is not lost.
        if (!manager.areNotificationsEnabled()) {
            if (task.repeats) {
                log.fired(task, now)
                move(context, store, task)
            }
            return
        }
        val entry = log.fired(task, now)
        val text = texts(context)
        NotificationKind.TASKS.ensure(text, manager)
        val title = text.getString(
            when (task.kind) {
                TaskKind.REMINDER -> R.string.channel_tasks
                TaskKind.MEDICINE -> R.string.reminder_medicine
                TaskKind.FOLLOWUP -> R.string.reminder_followup
                TaskKind.MESSAGE -> R.string.reminder_message
            }
        )
        val message = task.kind == TaskKind.MESSAGE
        val body = if (message) task.title + "\n" + task.body else task.title
        val notification = builder(context, NotificationKind.TASKS, title, body)
            .setContentIntent(if (message) whatsApp(context, entry) else open(context))
            .setCategory(Notification.CATEGORY_REMINDER)
        if (message) notification.addAction(
            Notification.Action.Builder(
                null as android.graphics.drawable.Icon?, text.getString(R.string.reminder_open_whatsapp),
                whatsApp(context, entry)
            ).build()
        )
        val done = if (task.kind == TaskKind.MEDICINE) R.string.reminder_taken else R.string.reminder_done
        val later = if (task.kind == TaskKind.REMINDER) R.string.reminder_snooze else R.string.reminder_later
        notification.addAction(button(context, entry, ACTION_DONE, text.getString(done)))
        notification.addAction(button(context, entry, ACTION_LATER, text.getString(later)))
        manager.notify(entry.key, 0, notification.build())
        if (task.repeats) move(context, store, task) else store.remove(task.id)
    }

    private fun move(context: Context, store: TaskStore, task: Task) {
        store.next(task, ZonedDateTime.now(), prayerTimes(context))?.let { AndroidTaskScheduler(context).schedule(it) }
    }

    private fun answer(context: Context, key: String, later: Boolean) {
        val log = reminderLog(context)
        val entry = log.find(key) ?: return manager(context).cancel(key, 0)
        val now = System.currentTimeMillis()
        if (later && entry.state == LogState.OPEN) {
            val minutes = if (entry.kind == TaskKind.FOLLOWUP || entry.kind == TaskKind.MESSAGE) 60 else 10
            // A copy that fires once; a repeating series is not moved. A full list keeps the notification.
            val copy = taskStore(context).add(
                Task(0, now + minutes * 60_000L, entry.title, kind = entry.kind, phone = entry.phone, body = entry.body)
            ) ?: return
            AndroidTaskScheduler(context).schedule(copy)
        }
        log.answer(key, if (later) LogState.SNOOZED else LogState.DONE, now)
        manager(context).cancel(key, 0)
    }

    /** Never holds the text of other apps' notifications. */
    private fun digest(context: Context, kind: Digest) {
        val manager = manager(context)
        if (!manager.areNotificationsEnabled()) return
        val text = texts(context)
        val ar = text.resources.configuration.locales[0].language == "ar"
        val now = ZonedDateTime.now()
        val features = Features(context.filesDir)
        val body = when (kind) {
            Digest.MORNING -> {
                val calendar = AndroidCalendarSource(context)
                val start = now.toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val events = if (!calendar.hasAccess()) emptyList()
                else calendar.events(start, start + 86_400_000L - 1).map { "${it.time}  ${it.title}" }
                Digests.morning(now.toLocalDate().toString(), events, taskStore(context).all(), now, ar)
            }
            Digest.WEEKLY -> features.weekly(ar)
            // Sent on the 1st, about the month that ended.
            Digest.MONTHLY -> features.monthly(YearMonth.from(now).minusMonths(1), ar)
        }
        NotificationKind.SUMMARIES.ensure(text, manager)
        val title = text.getString(
            when (kind) {
                Digest.MORNING -> R.string.digest_morning
                Digest.WEEKLY -> R.string.digest_weekly
                Digest.MONTHLY -> R.string.digest_monthly
            }
        )
        manager.notify(
            "digest", kind.ordinal,
            builder(context, NotificationKind.SUMMARIES, title, body).setContentIntent(open(context)).build()
        )
    }
}
