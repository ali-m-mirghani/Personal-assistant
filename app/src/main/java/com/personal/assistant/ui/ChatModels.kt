package com.personal.assistant.ui

import com.personal.assistant.actions.ContactChoice

enum class NoticeKind { MIC_DENIED, NO_SPEECH, STT_ERROR, STT_MISSING, STT_NOT_LOCAL, TTS_MISSING }

/** Assistant messages are stored as kinds, not text, so they follow the interface language. */
sealed interface MessageBody {
    data class Plain(val text: String) : MessageBody
    data class ToolProposed(val summary: String) : MessageBody
    /** A small system hint (voice problems). Never spoken and never sent to the model. */
    data class Notice(val kind: NoticeKind, val lang: String = "") : MessageBody
    object NoModel : MessageBody
    object NotUnderstood : MessageBody
    object BackendError : MessageBody

    // Contacts and WhatsApp (phase 3)
    data class WhatsAppOpened(val inBrowser: Boolean) : MessageBody
    object WhatsAppFailed : MessageBody
    data class ContactNotFound(val query: String) : MessageBody
    /** Lines of the form "Name: +number", shown to the user only. */
    data class ContactsFound(val lines: List<String>) : MessageBody
    object ContactsDenied : MessageBody
    object SelfNumberMissing : MessageBody
    object InvalidNumber : MessageBody
    object ActionCancelled : MessageBody
}

data class ChatMessage(val id: Long, val fromUser: Boolean, val body: MessageBody)

/** A step that waits for the user before anything happens. Shown as a card above the input. */
sealed interface PendingAction {
    data class ChooseContact(
        val options: List<ContactChoice>,
        val body: String,
        val business: Boolean,
        val onlyTransliterated: Boolean
    ) : PendingAction

    /** [recipientName] is null for a message to the user's own number. */
    data class ConfirmWhatsApp(
        val recipientName: String?,
        val international: String,
        val body: String,
        val business: Boolean
    ) : PendingAction
}
