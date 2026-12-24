package com.personal.assistant.features

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.personal.assistant.MainActivity
import com.personal.assistant.R
import com.personal.assistant.contacts.AndroidBirthdays
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.ui.LocaleContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

private const val ACTION_ADHAN = "com.personal.assistant.ADHAN"
private const val ACTION_BIRTHDAYS = "com.personal.assistant.BIRTHDAYS"
private const val EXTRA_AT = "at"
private const val EXTRA_PRAYER = "prayer"
private const val EXTRA_EARLY = "early"
private const val ADHAN_DUE = "adhan_due"
private const val BIRTHDAY_DUE = "birthday_due"
private const val BIRTHDAY_HOUR = 9

/**
 * The alarms of the adhan alerts and the birthday reminders: one pending alarm each, set again after it fires.
 * Without [force], an alarm that is due but not yet delivered is left alone instead of being replaced.
 */
object Alerts {
    private fun alarms(context: Context) = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun prefs(context: Context) = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)

    /** Android 12 and later let the user refuse exact alarms; 14 refuses them until allowed. */
    fun canExact(context: Context): Boolean = Build.VERSION.SDK_INT < 31 || alarms(context).canScheduleExactAlarms()

    fun exactSettings(context: Context): Intent? = if (Build.VERSION.SDK_INT < 31) null
    else Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName))

    private fun pending(context: Context, intent: Intent): PendingIntent = PendingIntent.getBroadcast(
        context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun intent(context: Context, action: String) = Intent(context, AlertReceiver::class.java).setAction(action)

    private fun overdue(context: Context, key: String, grace: Long): Boolean {
        val now = System.currentTimeMillis()
        return prefs(context).getLong(key, 0) in (now - grace)..now
    }

    fun reschedule(context: Context, force: Boolean = false) {
        adhan(context.applicationContext, force)
        birthdays(context.applicationContext, force)
    }

    /** Removes both alarms whatever the settings say. */
    fun cancelAll(context: Context) {
        val app = context.applicationContext
        listOf(ACTION_ADHAN, ACTION_BIRTHDAYS).forEach { alarms(app).cancel(pending(app, intent(app, it))) }
    }

    fun adhan(context: Context, force: Boolean, after: Long = System.currentTimeMillis()) {
        val settings = SettingsStore(context)
        val features = Features(context.filesDir)
        val city = features.savedCity()
        val alert = if (!settings.adhanOn || city == null) null else PrayerAlerts.next(
            city, features.savedMethod() ?: city.method, settings.adhanPrayers, settings.adhanBefore,
            Instant.ofEpochMilli(after)
        )
        if (alert == null) {
            alarms(context).cancel(pending(context, intent(context, ACTION_ADHAN)))
            prefs(context).edit().remove(ADHAN_DUE).apply()
            return
        }
        if (!force && overdue(context, ADHAN_DUE, 15 * 60_000L)) return
        val operation = pending(
            context,
            intent(context, ACTION_ADHAN).putExtra(EXTRA_AT, alert.atMillis)
                .putExtra(EXTRA_PRAYER, alert.prayer).putExtra(EXTRA_EARLY, alert.early)
        )
        prefs(context).edit().putLong(ADHAN_DUE, alert.atMillis).apply()
        if (canExact(context)) {
            try {
                alarms(context).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alert.atMillis, operation)
                return
            } catch (e: SecurityException) {
                // the permission was taken back just now
            }
        }
        alarms(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alert.atMillis, operation)
    }

    /** Once a day in the morning; a few minutes' delay does not matter, so no exact alarm. */
    fun birthdays(context: Context, force: Boolean) {
        val operation = pending(context, intent(context, ACTION_BIRTHDAYS))
        if (!SettingsStore(context).birthdayReminders) {
            alarms(context).cancel(operation)
            prefs(context).edit().remove(BIRTHDAY_DUE).apply()
            return
        }
        if (!force && overdue(context, BIRTHDAY_DUE, 3 * 3600_000L)) return
        val now = ZonedDateTime.now()
        var at = now.toLocalDate().atTime(BIRTHDAY_HOUR, 0).atZone(now.zone)
        if (!at.isAfter(now)) at = at.plusDays(1)
        val millis = at.toInstant().toEpochMilli()
        prefs(context).edit().putLong(BIRTHDAY_DUE, millis).apply()
        alarms(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, operation)
    }
}

/** Shows due alerts, and sets the alarms again after a restart, an update or a clock change. */
class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            ACTION_ADHAN -> {
                val at = intent.getLongExtra(EXTRA_AT, 0)
                val early = intent.getIntExtra(EXTRA_EARLY, 0)
                val now = System.currentTimeMillis()
                // A very late alarm, or an early one that arrives after the prayer, says nothing useful.
                val late = now - at > 30 * 60_000L || (early > 0 && now >= at + early * 60_000L)
                if (SettingsStore(app).adhanOn && !late) showAdhan(app, intent.getIntExtra(EXTRA_PRAYER, 0), early)
                Alerts.adhan(app, force = true, after = maxOf(now, at))
            }
            ACTION_BIRTHDAYS -> {
                val result = goAsync()
                Thread {
                    try {
                        if (SettingsStore(app).birthdayReminders) showBirthdays(app)
                        Alerts.birthdays(app, force = true)
                    } finally {
                        result.finish()
                    }
                }.start()
            }
            else -> Alerts.reschedule(app, force = true)
        }
    }

    private fun localized(context: Context) = LocaleContext.forLanguage(context, SettingsStore.readUiLanguage(context))

    private fun showAdhan(context: Context, prayer: Int, early: Int) {
        val text = localized(context)
        val name = text.resources.getStringArray(R.array.prayer_names).getOrNull(prayer) ?: return
        show(
            context, "adhan", text.getString(R.string.channel_adhan),
            if (early > 0) text.getString(R.string.adhan_soon, name, early) else text.getString(R.string.adhan_now, name)
        )
    }

    private fun showBirthdays(context: Context) {
        val today = Birthdays.upcoming(AndroidBirthdays(context).all(), LocalDate.now()).filter { it.second == 0L }
        if (today.isEmpty()) return
        val text = localized(context)
        show(context, "birthdays", text.getString(R.string.channel_birthdays), today.joinToString("، ") { it.first.name })
    }

    private fun show(context: Context, channel: String, title: String, body: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(channel, title, NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            channel, 1,
            Notification.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }
}

/** The typed commands for the alerts, acting on the settings and the alarm. */
class AndroidAdhanSwitch(context: Context, private val settings: SettingsStore) : AdhanSwitch {
    private val app = context.applicationContext

    override fun enable(on: Boolean): AdhanProblem {
        settings.adhanOn = on
        return apply(on)
    }

    override fun before(minutes: Int): AdhanProblem {
        settings.adhanBefore = minutes
        // Asking for an early alert asks for the alerts.
        if (minutes > 0) settings.adhanOn = true
        return apply(settings.adhanOn)
    }

    private fun apply(on: Boolean): AdhanProblem {
        Alerts.adhan(app, force = true)
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return when {
            !on -> AdhanProblem.NONE
            Features(app.filesDir).savedCity() == null -> AdhanProblem.NO_CITY
            !manager.areNotificationsEnabled() -> {
                com.personal.assistant.tasks.AndroidTaskScheduler(app).openNotificationSettings()
                AdhanProblem.NO_NOTIFICATIONS
            }
            !Alerts.canExact(app) -> AdhanProblem.INEXACT
            else -> AdhanProblem.NONE
        }
    }
}
