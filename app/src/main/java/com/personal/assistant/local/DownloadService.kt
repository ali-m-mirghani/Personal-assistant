package com.personal.assistant.local

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.personal.assistant.MainActivity
import com.personal.assistant.R
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.features.ChatPresence
import com.personal.assistant.features.Completion
import com.personal.assistant.notify.DoneNotifier
import com.personal.assistant.notify.NotificationKind
import com.personal.assistant.ui.LocaleContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Keeps the model download alive after the user leaves the app and shows it in the notification shade, with
 * pause, resume and cancel. The download itself stays in [LocalModelManager].
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null
    private var spec: ModelSpec? = null

    private val models by lazy { LocalModels.get(applicationContext, SettingsStore(applicationContext)) }
    private val manager by lazy { getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
    private val texts: Context by lazy {
        val language = SettingsStore.readUiLanguage(this)
        LocaleContext.forLanguage(this, language.takeIf { it == "ar" || it == "en" })
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, texts.getString(R.string.channel_download), NotificationManager.IMPORTANCE_LOW)
        )
        val target = (models.manager.state.value as? ModelState.Downloading)?.spec ?: spec
            ?: intent?.getStringExtra(EXTRA_FILE)?.let { WhisperCatalog.byFile(it) }
            ?: models.specInUse()
        spec = target
        // Android requires the notification right away, whatever the action.
        show(build(texts.getString(R.string.channel_download), null, 0, emptyList()))
        if (target == null) {
            finish(keep = false)
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_PAUSE -> models.manager.pause()
            ACTION_RESUME -> models.manager.startDownload(target, models.settings.allowMobileDownload)
            ACTION_CANCEL -> models.manager.discard(target)
        }
        watcher?.cancel()
        watcher = scope.launch { models.manager.state.collect { render(it, target) } }
        return START_NOT_STICKY
    }

    private fun render(state: ModelState, target: ModelSpec) {
        val cancel = action(ACTION_CANCEL, R.string.model_cancel)
        val resume = action(ACTION_RESUME, R.string.model_resume)
        when (state) {
            is ModelState.Downloading -> show(
                build(
                    target.name,
                    progressText(state) + "\n" + speedText(state),
                    percent(state.done, state.total),
                    listOf(action(ACTION_PAUSE, R.string.model_pause), cancel)
                )
            )
            is ModelState.Verifying -> show(build(target.name, texts.getString(R.string.model_verifying), -1, listOf(cancel)))
            is ModelState.Paused -> {
                show(
                    build(
                        target.name,
                        texts.getString(R.string.model_paused, DownloadMeter.megabytes(state.done), DownloadMeter.megabytes(state.total)),
                        percent(state.done, state.total), listOf(resume, cancel), ongoing = false
                    )
                )
                finish(keep = true)
            }
            is ModelState.Failed -> {
                show(build(target.name, texts.getString(R.string.model_download_failed), null, listOf(resume, cancel), ongoing = false))
                announce(Completion.Kind.FAILED)
                finish(keep = true)
            }
            ModelState.Idle -> {
                val done = models.manager.isReady(target)
                if (done) show(build(target.name, texts.getString(R.string.model_state_ready), null, emptyList(), ongoing = false))
                // The "finished" alert replaces the quiet progress notification.
                finish(keep = done && !(done && announce(Completion.Kind.DOWNLOADED)))
            }
        }
    }

    /** True when a "work finished" notification was posted (idea 62). */
    private fun announce(kind: Completion.Kind): Boolean {
        if (ChatPresence.visible || !models.settings.notifyDone || !manager.areNotificationsEnabled() ||
            !NotificationKind.DONE.enabled(manager)
        ) return false
        DoneNotifier.post(this, kind, null)
        return true
    }

    private fun percent(done: Long, total: Long) = if (total > 0) (done * 100 / total).toInt() else 0

    private fun progressText(s: ModelState.Downloading) = texts.getString(
        R.string.model_progress, DownloadMeter.megabytes(s.done), DownloadMeter.megabytes(s.total), percent(s.done, s.total)
    )

    private fun speedText(s: ModelState.Downloading) = texts.getString(
        R.string.model_speed, DownloadMeter.megabytes(s.speed), DownloadMeter.duration(s.eta)
    )

    private fun action(name: String, label: Int): Notification.Action {
        val pending = PendingIntent.getForegroundService(
            this, name.hashCode(), Intent(this, DownloadService::class.java).setAction(name).putExtra(EXTRA_FILE, spec?.file),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(null, texts.getString(label), pending).build()
    }

    /** [progress]: null for no bar, -1 for a moving one. */
    private fun build(
        title: String, text: String?, progress: Int?, actions: List<Notification.Action>, ongoing: Boolean = true
    ): Notification {
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setContentIntent(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
        if (text != null) builder.setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
        if (progress != null) builder.setProgress(100, progress.coerceAtLeast(0), progress < 0)
        actions.forEach { builder.addAction(it) }
        return builder.build()
    }

    private fun show(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(ID, notification)
    }

    private fun finish(keep: Boolean) {
        watcher?.cancel()
        stopForeground(if (keep) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "download"
        private const val ID = 41
        private const val EXTRA_FILE = "file"
        private const val ACTION_PAUSE = "com.personal.assistant.download.PAUSE"
        private const val ACTION_RESUME = "com.personal.assistant.download.RESUME"
        private const val ACTION_CANCEL = "com.personal.assistant.download.CANCEL"

        /** Call right after [LocalModelManager.startDownload]. */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, DownloadService::class.java))
        }
    }
}
