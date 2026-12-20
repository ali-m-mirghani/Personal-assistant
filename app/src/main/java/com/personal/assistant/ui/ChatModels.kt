package com.personal.assistant.ui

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
}

data class ChatMessage(val id: Long, val fromUser: Boolean, val body: MessageBody)
