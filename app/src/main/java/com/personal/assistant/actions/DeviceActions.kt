package com.personal.assistant.actions

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat

/**
 * Starts the phone's own apps through the official intents only (SPEC.md sections 1 and 9): no
 * accessibility service, no click injection. Every start is wrapped, so a missing app or a refused
 * permission becomes a [FailureReason] and never a crash. The recipes themselves live in the pure,
 * unit-testable [DeviceIntents].
 */
class DeviceActions(context: Context) : ActionExecutor {
    private val app = context.applicationContext

    override fun hasCallPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    override fun execute(command: DeviceCommand): ActionResult = try {
        when (command) {
            is DeviceCommand.Dial -> dial(command)
            is DeviceCommand.SetAlarm -> first(listOf(DeviceIntents.alarm(command)))
            is DeviceCommand.SetTimer -> first(listOf(DeviceIntents.timer(command)))
            is DeviceCommand.OpenApp -> openApp(command.packageName)
            is DeviceCommand.OpenSettingsPanel -> first(DeviceIntents.settingsPanel(command.panel, Build.VERSION.SDK_INT))
            is DeviceCommand.Navigate -> first(DeviceIntents.navigate(command.destination))
            is DeviceCommand.CreateEvent -> first(listOf(DeviceIntents.event(command)))
        }
    } catch (e: SecurityException) {
        ActionResult.Failure(FailureReason.PERMISSION_DENIED)
    } catch (e: RuntimeException) {
        ActionResult.Failure(FailureReason.UNKNOWN)
    }

    /** Direct call only when the user chose it in Settings and the permission is granted; else the dialer. */
    private fun dial(c: DeviceCommand.Dial): ActionResult {
        if (c.direct && hasCallPermission()) {
            val direct = first(listOf(DeviceIntents.call(c.international)))
            if (direct is ActionResult.Success) return direct
        }
        val result = first(listOf(DeviceIntents.dial(c.international)))
        return if (result is ActionResult.Success) ActionResult.Success(fallback = c.direct) else result
    }

    private fun openApp(packageName: String): ActionResult {
        val intent = app.packageManager.getLaunchIntentForPackage(packageName)
            ?: return ActionResult.Failure(FailureReason.NO_APP)
        return try {
            app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionResult.Success()
        } catch (e: ActivityNotFoundException) {
            ActionResult.Failure(FailureReason.NO_APP)
        }
    }

    /** Tries the recipes in order. Success after the first one is reported as a fallback. */
    private fun first(specs: List<IntentSpec>): ActionResult {
        var denied = false
        for ((index, spec) in specs.withIndex()) {
            try {
                app.startActivity(toIntent(spec))
                return ActionResult.Success(fallback = index > 0)
            } catch (e: ActivityNotFoundException) {
                // try the next recipe
            } catch (e: SecurityException) {
                denied = true
            }
        }
        return ActionResult.Failure(if (denied) FailureReason.PERMISSION_DENIED else FailureReason.NO_HANDLER)
    }

    private fun toIntent(spec: IntentSpec): Intent {
        val intent = Intent(spec.action)
        spec.data?.let { intent.data = Uri.parse(it) }
        spec.pkg?.let { intent.setPackage(it) }
        for ((key, value) in spec.extras) {
            when (value) {
                is Int -> intent.putExtra(key, value)
                is Long -> intent.putExtra(key, value)
                is Boolean -> intent.putExtra(key, value)
                is String -> intent.putExtra(key, value)
                is List<*> -> intent.putIntegerArrayListExtra(key, ArrayList(value.filterIsInstance<Int>()))
            }
        }
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** The apps that have a launcher icon, for resolving "open Chrome" to a package. */
class InstalledApps(context: Context) : InstalledAppsSource {
    private val app = context.applicationContext

    /**
     * Reading every label takes seconds on a phone with many apps, so the list is shared by all instances.
     * An old list is returned at once and read again in the background.
     */
    override fun launchableApps(): List<InstalledApp> {
        val list = cached
        if (list.isEmpty()) return synchronized(lock) { cached.ifEmpty { read() } }
        if (SystemClock.elapsedRealtime() - cachedAt >= 60_000L) Thread { synchronized(lock) { read() } }.start()
        return list
    }

    private fun read(): List<InstalledApp> {
        // Another thread may have read it while this one waited.
        if (cached.isNotEmpty() && SystemClock.elapsedRealtime() - cachedAt < 60_000L) return cached
        val pm = app.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val infos = try {
            pm.queryIntentActivities(main, 0)
        } catch (e: RuntimeException) {
            return cached
        }
        cached = infos.mapNotNull { r ->
            val pkg = r.activityInfo?.packageName ?: return@mapNotNull null
            InstalledApp(r.loadLabel(pm).toString(), pkg)
        }.distinctBy { it.packageName }
        cachedAt = SystemClock.elapsedRealtime()
        return cached
    }

    private companion object {
        val lock = Any()
        @Volatile var cached: List<InstalledApp> = emptyList()
        @Volatile var cachedAt = 0L
    }
}
