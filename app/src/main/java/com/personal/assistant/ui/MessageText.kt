package com.personal.assistant.ui

import android.content.Context
import com.personal.assistant.R

fun MessageBody.resolve(context: Context): String = when (this) {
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
    MessageBody.NoModel -> context.getString(R.string.msg_no_model)
    MessageBody.NotUnderstood -> context.getString(R.string.msg_not_understood)
    MessageBody.BackendError -> context.getString(R.string.msg_backend_error)
}
