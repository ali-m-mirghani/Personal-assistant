package com.personal.assistant.actions

import com.personal.assistant.ai.MessageSplit
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.ai.WhatsAppRules
import com.personal.assistant.contacts.ContactDecision
import com.personal.assistant.contacts.ContactEntry
import com.personal.assistant.contacts.ContactMatcher
import com.personal.assistant.contacts.ContactSource

/** The two settings the flow needs. SettingsStore provides them in the app. */
interface FlowSettings {
    val countryCode: String
    val selfNumber: String
}

data class WhatsAppRequest(
    val recipientQuery: String,
    val body: String,
    val phoneNumber: String?,
    val business: Boolean,
    /** Candidate cuts of the user's sentence into name and body (rule commands only). */
    val splits: List<MessageSplit>
)

data class ContactChoice(val name: String, val international: String, val label: String)

sealed interface FlowOutcome {
    /** Ready for the preview card. [recipientName] is null for a message to the user's own number. */
    data class Confirm(val recipientName: String?, val international: String, val body: String, val business: Boolean) : FlowOutcome
    data class Choose(val options: List<ContactChoice>, val body: String, val business: Boolean, val onlyTransliterated: Boolean, val query: String = "") : FlowOutcome
    data class NotFound(val query: String) : FlowOutcome
    object NeedPermission : FlowOutcome
    object SelfNumberMissing : FlowOutcome
    object InvalidNumber : FlowOutcome
}

sealed interface LookupOutcome {
    data class Found(val entries: List<ContactEntry>) : LookupOutcome
    data class NotFound(val query: String) : LookupOutcome
    object NeedPermission : LookupOutcome
}

/**
 * From a validated send_whatsapp_message call to something the UI can show.
 * Nothing here opens WhatsApp: the user always sees the preview first (section 9 of SPEC.md).
 * Pure Kotlin, so the whole decision path is unit-tested on the JVM.
 */
class WhatsAppFlow(
    private val settings: FlowSettings,
    private val contacts: ContactSource,
    /** The number the user chose "always" for a name, or null. */
    private val chosen: (String) -> String? = { null }
) {

    fun requestFrom(call: ToolCall, fromRules: Boolean, userText: String): WhatsAppRequest {
        val query = call.args["recipient_query"] as? String ?: ""
        val body = call.args["message_body"] as? String ?: ""
        val splits = if (fromRules) WhatsAppRules.searchOrder(WhatsAppRules.parse(userText)) else emptyList()
        return WhatsAppRequest(
            recipientQuery = query,
            body = body,
            phoneNumber = call.args["phone_number"] as? String,
            business = call.args["is_business"] as? Boolean ?: false,
            splits = splits.ifEmpty { listOf(MessageSplit(query, body)) }
        )
    }

    /** May read the contacts, so call it off the main thread. */
    fun start(req: WhatsAppRequest): FlowOutcome {
        val cc = settings.countryCode

        req.phoneNumber?.let { raw ->
            val intl = PhoneNumbers.toInternational(raw, cc) ?: return FlowOutcome.InvalidNumber
            return FlowOutcome.Confirm(req.recipientQuery.ifBlank { null }, intl, req.body, req.business)
        }

        req.splits.firstOrNull { ContactMatcher.isSelfReference(it.recipient) }?.let { self ->
            if (settings.selfNumber.isBlank()) return FlowOutcome.SelfNumberMissing
            val intl = PhoneNumbers.toInternational(settings.selfNumber, cc) ?: return FlowOutcome.InvalidNumber
            return FlowOutcome.Confirm(null, intl, self.body, req.business)
        }

        if (!contacts.hasPermission()) return FlowOutcome.NeedPermission
        val all = contacts.loadAll()
        for (split in req.splits) {
            // A chosen number counts only while the contacts still hold it.
            chosen(split.recipient)?.let { number ->
                all.firstOrNull { PhoneNumbers.toInternational(it.number, cc) == number }?.let {
                    return FlowOutcome.Confirm(it.displayName, number, split.body, req.business)
                }
            }
            val decision = ContactMatcher.decide(ContactMatcher.match(all, split.recipient))
            when (decision) {
                ContactDecision.NotFound -> continue
                is ContactDecision.Single -> {
                    val e = decision.match.entry
                    val intl = PhoneNumbers.toInternational(e.number, cc) ?: return FlowOutcome.InvalidNumber
                    return FlowOutcome.Confirm(e.displayName, intl, split.body, req.business)
                }
                is ContactDecision.Choose -> {
                    val options = decision.matches.mapNotNull { m ->
                        PhoneNumbers.toInternational(m.entry.number, cc)?.let { ContactChoice(m.entry.displayName, it, m.entry.label) }
                    }
                    if (options.isEmpty()) return FlowOutcome.InvalidNumber
                    return FlowOutcome.Choose(options, split.body, req.business, decision.onlyTransliterated, split.recipient)
                }
            }
        }
        return FlowOutcome.NotFound(req.splits.minByOrNull { it.nameWords }?.recipient ?: req.recipientQuery)
    }

    /** lookup_contact: local result shown to the user, never sent anywhere. */
    fun lookup(query: String): LookupOutcome {
        if (!contacts.hasPermission()) return LookupOutcome.NeedPermission
        val matches = ContactMatcher.match(contacts.loadAll(), query)
        return if (matches.isEmpty()) LookupOutcome.NotFound(query) else LookupOutcome.Found(matches.take(MAX_LOOKUP).map { it.entry })
    }

    private companion object { const val MAX_LOOKUP = 5 }
}
