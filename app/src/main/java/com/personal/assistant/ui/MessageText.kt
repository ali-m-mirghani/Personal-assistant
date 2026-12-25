package com.personal.assistant.ui

import android.content.Context
import com.personal.assistant.R
import com.personal.assistant.local.Trace
import com.personal.assistant.actions.DeviceKind
import com.personal.assistant.actions.FailureReason
import com.personal.assistant.ai.ModelIssue

fun MessageBody.resolve(context: Context): String = when (this) {
    is MessageBody.NotificationList ->
        if (lines.isEmpty()) context.getString(R.string.msg_no_notifications) else lines.joinToString("\n")
    MessageBody.NotificationsNoAccess -> context.getString(R.string.msg_notifications_access)
    MessageBody.NotificationsNotReady -> context.getString(R.string.msg_notifications_not_ready)
    is MessageBody.Remembered -> context.getString(R.string.msg_remembered, alias, name)
    is MessageBody.Forgotten ->
        context.getString(if (found) R.string.msg_forgotten else R.string.msg_not_remembered, alias)
    is MessageBody.Local -> text
    is MessageBody.Personal -> text
    is MessageBody.Web -> text
    is MessageBody.FromFile -> text
    is MessageBody.FactSaved -> context.getString(R.string.msg_fact_saved, key, value)
    is MessageBody.FactAnswer -> "$key: $value"
    is MessageBody.TaskScheduled ->
        context.getString(if (canNotify) R.string.msg_task_saved else R.string.msg_task_saved_muted, line)
    is MessageBody.TaskList ->
        if (lines.isEmpty()) context.getString(R.string.msg_no_tasks) else lines.joinToString("\n")
    is MessageBody.TasksDeleted -> context.getString(R.string.msg_tasks_deleted, count)
    MessageBody.NotificationsCleared -> context.getString(R.string.msg_notifications_cleared)
    MessageBody.ReplySent -> context.getString(R.string.msg_reply_sent)
    MessageBody.ReplyFailed -> context.getString(R.string.msg_reply_failed)
    is MessageBody.MemoryList ->
        if (lines.isEmpty()) context.getString(R.string.msg_memory_empty) else lines.joinToString("\n")
    MessageBody.UnexpectedError -> context.getString(R.string.msg_unexpected_error)
    is MessageBody.Plain -> text
    is MessageBody.ToolProposed -> context.getString(R.string.msg_tool_proposed, summary)
    is MessageBody.Notice -> {
        val name = context.getString(if (lang == "ar") R.string.lang_ar else R.string.lang_en)
        when (kind) {
            NoticeKind.MIC_DENIED -> context.getString(R.string.notice_mic_denied)
            NoticeKind.NO_SPEECH -> context.getString(R.string.notice_no_speech)
            NoticeKind.STT_ERROR -> context.getString(R.string.notice_stt_error)
            NoticeKind.STT_MISSING -> context.getString(R.string.notice_stt_missing, name)
            NoticeKind.STT_NOT_LOCAL -> context.getString(R.string.notice_stt_not_local)
            NoticeKind.STT_LOW_MEMORY -> context.getString(R.string.notice_stt_low_memory)
            NoticeKind.VOICE_TAP -> context.getString(R.string.notice_voice_tap)
            NoticeKind.VOICE_LOCKED -> context.getString(R.string.notice_voice_locked)
            NoticeKind.TAKE_BREAK -> context.getString(R.string.notice_break)
            NoticeKind.STOPPED -> context.getString(R.string.notice_stopped)
            NoticeKind.TTS_MISSING -> context.getString(R.string.notice_tts_missing, name)
        }
    }
    is MessageBody.WhatsAppOpened ->
        context.getString(if (inBrowser) R.string.msg_wa_opened_browser else R.string.msg_wa_opened_app)
    MessageBody.WhatsAppFailed -> context.getString(R.string.msg_wa_failed)
    is MessageBody.ContactNotFound -> context.getString(R.string.msg_contact_not_found, query)
    is MessageBody.ContactsFound -> context.getString(R.string.msg_contacts_found, lines.joinToString("\n"))
    MessageBody.ContactsDenied -> context.getString(R.string.msg_contacts_denied)
    MessageBody.SelfNumberMissing -> context.getString(R.string.msg_self_number_missing)
    MessageBody.InvalidNumber -> context.getString(R.string.msg_invalid_number)
    MessageBody.ActionCancelled -> context.getString(R.string.msg_action_cancelled)
    is MessageBody.DeviceDone -> deviceDoneText(context, this)
    is MessageBody.DeviceFailed -> context.getString(
        when (reason) {
            FailureReason.NO_APP -> R.string.msg_failed_no_app
            FailureReason.NO_HANDLER -> R.string.msg_failed_no_handler
            FailureReason.PERMISSION_DENIED -> R.string.msg_failed_permission
            FailureReason.UNKNOWN -> R.string.msg_failed_unknown
        }
    )
    is MessageBody.AppNotFound -> context.getString(R.string.msg_app_not_found, name)
    MessageBody.InvalidTime -> context.getString(R.string.msg_invalid_time)
    MessageBody.NoModel -> context.getString(R.string.msg_no_model)
    is MessageBody.ModelUnavailable -> (context.getString(
        when (issue) {
            ModelIssue.NOT_DOWNLOADED -> R.string.msg_no_model
            ModelIssue.TIER_NO_MODEL -> R.string.msg_model_tier_s
            ModelIssue.DISABLED -> R.string.msg_model_disabled
            ModelIssue.LOW_MEMORY -> R.string.msg_model_low_memory
            ModelIssue.CPU_UNSUPPORTED -> R.string.msg_model_cpu
            ModelIssue.LOAD_FAILED -> R.string.msg_model_load_failed
            ModelIssue.MODEL_CORRUPT -> R.string.msg_model_corrupt
            ModelIssue.CRASHED -> R.string.msg_model_crashed
        }
    ) + if (issue == ModelIssue.LOW_MEMORY && Trace.lastReason.isNotEmpty()) "\n\n[debug] ${Trace.lastReason}" else "")
    MessageBody.NotUnderstood -> context.getString(R.string.msg_not_understood)
    MessageBody.Undone -> context.getString(R.string.msg_undone)
    MessageBody.PrivateNotSaved -> context.getString(R.string.msg_private_not_saved)
    MessageBody.BackendError -> context.getString(R.string.msg_backend_error)
}

private fun deviceDoneText(context: Context, d: MessageBody.DeviceDone): String = when (d.kind) {
    DeviceKind.CALL -> context.getString(
        when {
            d.direct -> R.string.msg_done_call_direct
            d.fallback -> R.string.msg_done_call_fallback
            else -> R.string.msg_done_call
        },
        d.arg
    )
    DeviceKind.ALARM -> context.getString(R.string.msg_done_alarm, clockText(context, d.number))
    DeviceKind.TIMER -> context.getString(R.string.msg_done_timer, durationText(context, d.number))
    DeviceKind.APP -> context.getString(R.string.msg_done_app, d.arg)
    DeviceKind.PANEL -> context.getString(
        if (d.fallback) R.string.msg_done_panel_fallback else R.string.msg_done_panel,
        context.getString(
            when (d.arg) {
                "wifi" -> R.string.panel_wifi
                "volume" -> R.string.panel_volume
                else -> R.string.panel_internet
            }
        )
    )
    DeviceKind.NAVIGATE -> context.getString(
        if (d.fallback) R.string.msg_done_navigate_fallback else R.string.msg_done_navigate,
        d.arg
    )
    DeviceKind.EVENT -> context.getString(R.string.msg_done_event, d.arg)
}

/** "07:30" from hour * 60 + minute, with the interface language's digits. */
internal fun clockText(context: Context, minutesOfDay: Int): String =
    String.format(context.resources.configuration.locales[0], "%02d:%02d", minutesOfDay / 60, minutesOfDay % 60)

/** "1 h 30 min 5 s" from seconds, using only the parts that are not zero. */
internal fun durationText(context: Context, seconds: Int): String {
    val parts = ArrayList<String>()
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val sec = seconds % 60
    if (h > 0) parts.add(context.getString(R.string.duration_h, h))
    if (m > 0) parts.add(context.getString(R.string.duration_m, m))
    if (sec > 0 || parts.isEmpty()) parts.add(context.getString(R.string.duration_s, sec))
    return parts.joinToString(" ")
}

