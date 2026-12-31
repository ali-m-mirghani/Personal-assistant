package com.personal.assistant.ui

import com.personal.assistant.actions.ContactChoice
import com.personal.assistant.actions.DeviceCommand
import com.personal.assistant.actions.DeviceKind
import com.personal.assistant.actions.FailureReason
import com.personal.assistant.ai.ModelIssue
import com.personal.assistant.ai.Source
import com.personal.assistant.ai.ToolCall

enum class NoticeKind { MIC_DENIED, NO_SPEECH, STT_ERROR, STT_MISSING, STT_NOT_LOCAL, TTS_MISSING, STT_LOW_MEMORY, STOPPED, VOICE_TAP, VOICE_LOCKED, TAKE_BREAK }

/** Assistant messages are stored as kinds, not text, so they follow the interface language. */
sealed interface MessageBody {
    data class Plain(val text: String) : MessageBody
    data class ToolProposed(val summary: String) : MessageBody
    /** A small system hint (voice problems). Never spoken and never sent to the model. */
    data class Notice(val kind: NoticeKind, val lang: String = "") : MessageBody
    object NoModel : MessageBody
    /** The model exists but cannot answer now; [issue] picks the message. Rules still work. */
    data class ModelUnavailable(val issue: ModelIssue) : MessageBody
    object NotUnderstood : MessageBody
    object Undone : MessageBody
    object PrivateNotSaved : MessageBody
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

    // Device tasks (phase 5). Stored as kinds and numbers so they follow the interface language.
    /**
     * [fallback]: the first choice was unavailable and another was used. [direct]: a call was placed directly.
     * [arg] is a name, app, place or label; [number] is the seconds of a timer, or hour * 60 + minute of an alarm.
     */
    data class DeviceDone(
        val kind: DeviceKind,
        val fallback: Boolean = false,
        val direct: Boolean = false,
        val arg: String = "",
        val number: Int = 0
    ) : MessageBody
    data class DeviceFailed(val kind: DeviceKind, val reason: FailureReason) : MessageBody
    data class AppNotFound(val name: String) : MessageBody
    object InvalidTime : MessageBody
    object UnexpectedError : MessageBody
    data class NotificationList(val lines: List<String>) : MessageBody
    object NotificationsNoAccess : MessageBody
    object NotificationsNotReady : MessageBody
    data class Remembered(val alias: String, val name: String) : MessageBody
    data class Forgotten(val alias: String, val found: Boolean) : MessageBody
    data class MemoryList(val lines: List<String>) : MessageBody
    /** An offline feature's answer, already worded. Not sent to the model. */
    data class Local(val text: String) : MessageBody
    /** Holds contacts' data: shown only, never saved, spoken or exported. */
    data class Personal(val text: String) : MessageBody
    /** Text fetched from the internet: shown with its links, never spoken and never sent to the model. */
    /** [thinking] is the cloud model's reasoning (idea 152): shown folded, under the same rules as [text]. */
    data class Web(val text: String, val thinking: String = "") : MessageBody
    /** Words of an attached file (idea 16): shown as they are; never saved, spoken or given to the model. */
    data class FromFile(val text: String) : MessageBody
    data class FactSaved(val key: String, val value: String) : MessageBody
    data class FactAnswer(val key: String, val value: String) : MessageBody
    /** [canNotify] false: notifications are off for Anvo, so the user is told to allow them. */
    data class TaskScheduled(val line: String, val canNotify: Boolean) : MessageBody
    data class TaskList(val lines: List<String>) : MessageBody
    data class TasksDeleted(val count: Int) : MessageBody
    object NotificationsCleared : MessageBody
    object ReplySent : MessageBody
    object ReplyFailed : MessageBody
}

/** [lang] is the language ("ar" or "en") the message is shown in; null follows the interface language. */
/** [source] is set on answers that came from the rules or from the on-device model (shown as a small badge). */
data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val body: MessageBody,
    val lang: String? = null,
    val source: Source? = null,
    /** Written to the saved chat, so it can have versions. */
    val stored: Boolean = false
)

/** WRITTEN: by the on-phone model. TEXT_ONLY: the formatting of the original is not kept. */
enum class FileNote { WRITTEN, TEXT_ONLY, FIRST_SHEET, PARTIAL }

/** A step that waits for the user before anything happens. Shown as a card above the input. */
sealed interface PendingAction {
    data class ChooseContact(
        val options: List<ContactChoice>,
        val body: String,
        val business: Boolean,
        val onlyTransliterated: Boolean,
        /** True when the choice is for a phone call: [body] and [business] are then unused. */
        val forCall: Boolean = false,
        /** The name that was looked up, for "always use this one". */
        val query: String = "",
        /** Set for a scheduled message. */
        val sendAt: Long? = null
    ) : PendingAction

    /** [recipientName] is null for a message to the user's own number. */
    data class ConfirmWhatsApp(
        val recipientName: String?,
        val international: String,
        val body: String,
        val business: Boolean,
        /** When set, confirming schedules a reminder that opens WhatsApp instead of opening it now. */
        val sendAt: Long? = null
    ) : PendingAction

    /** Preview of a sensitive device task (call, alarm, timer, calendar event). Confirming runs [command]. */
    data class ConfirmDevice(val command: DeviceCommand) : PendingAction

    /**
     * Preview of a tool call chosen by the model that has no preview of its own (open app, settings panel,
     * navigation, contact lookup). Confirming runs it through the normal flow. See policy.confirm_all_model_tool_calls.
     */
    data class ConfirmModelCall(val call: ToolCall, val userText: String) : PendingAction

    /** The exact text that would go to the cloud model, to be edited, sent or dropped. */
    data class ReviewCloud(val draft: com.personal.assistant.net.Services.Draft) : PendingAction

    /** A card or receipt read from a picture, to be reviewed and edited (idea 58). */
    data class ReviewScan(
        val contact: com.personal.assistant.files.CardScan.Contact? = null,
        val receipt: com.personal.assistant.files.CardScan.Receipt? = null
    ) : PendingAction

    /** A new or changed file, to be previewed and approved before it is made (ideas 17 and 18). */
    data class CreateFile(
        val name: String,
        val content: String,
        val places: List<com.personal.assistant.files.DeviceFiles.Place>,
        /** Set when the last try failed, so the card can say so and keeps what was chosen. */
        val failed: Boolean = false,
        val place: String = "",
        val path: String = "Documents",
        /** What the user should know before approving. */
        val notes: List<FileNote> = emptyList()
    ) : PendingAction

    /** A skill to be read and approved before it is saved (idea 19). [id] is set when one is being changed. */
    data class ReviewSkill(
        val name: String,
        val description: String,
        val body: String,
        val id: String? = null,
        val files: Map<String, ByteArray> = emptyMap(),
        val written: Boolean = false,
        val failed: Boolean = false
    ) : PendingAction

    data class DeleteSkill(val id: String, val name: String) : PendingAction

    /** Reading a file that a search found (idea 17). */
    data class ReadFile(val hit: com.personal.assistant.files.DeviceFiles.Hit) : PendingAction

    /** A memory, task or notification action. [detail] is exactly what the card shows. */
    data class ConfirmLocal(val call: ToolCall, val detail: String = "") : PendingAction
}
