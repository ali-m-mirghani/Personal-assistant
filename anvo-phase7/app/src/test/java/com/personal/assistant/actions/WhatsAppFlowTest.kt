package com.personal.assistant.actions

import com.personal.assistant.ai.DefaultRuleRouter
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.contacts.ContactEntry
import com.personal.assistant.contacts.ContactSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppFlowTest {
    private class Settings(override val countryCode: String = "20", override val selfNumber: String = "") : FlowSettings
    private class Contacts(val granted: Boolean, val entries: List<ContactEntry>) : ContactSource {
        var loads = 0
        override fun hasPermission() = granted
        override fun loadAll(): List<ContactEntry> { loads++; return entries }
    }

    private val book = listOf(
        ContactEntry(1, "Ahmed", "01012345678", "Mobile"),
        ContactEntry(2, "Omar Hassan", "+20 111 222 3333", "Mobile"),
        ContactEntry(3, "أحمد علي", "٠١٠٩٩٩٩٩٩٩٩", "جوال"),
        ContactEntry(4, "Layla", "01234567890", "Mobile")
    )

    private fun run(text: String, contacts: Contacts, settings: Settings = Settings()): FlowOutcome {
        val call = DefaultRuleRouter.match(text) ?: error("no rule matched: $text")
        val flow = WhatsAppFlow(settings, contacts)
        return flow.start(flow.requestFrom(call, true, text))
    }

    // The acceptance example of phase 3
    @Test fun englishCommandGivesPreview() {
        val o = run("Send Ahmed good evening", Contacts(true, listOf(book[0], book[1])))
        assertEquals(FlowOutcome.Confirm("Ahmed", "201012345678", "good evening", false), o)
    }

    @Test fun arabicCommandGivesPreviewOfTheSameContact() {
        val o = run("أرسل لأحمد مساء الخير", Contacts(true, listOf(book[2], book[1])))
        assertEquals(FlowOutcome.Confirm("أحمد علي", "201099999999", "مساء الخير", false), o)
    }

    @Test fun arabicCommandAgainstEnglishContactMustAsk() {
        val o = run("أرسل لأحمد مساء الخير", Contacts(true, listOf(book[0], book[1])))
        assertTrue(o is FlowOutcome.Choose && o.onlyTransliterated && o.options.size == 1)
        assertEquals("مساء الخير", (o as FlowOutcome.Choose).body)
    }

    @Test fun englishCommandAgainstArabicContactMustAsk() {
        val o = run("Send Ahmed good evening", Contacts(true, listOf(book[2])))
        assertTrue(o is FlowOutcome.Choose && o.onlyTransliterated)
    }

    @Test fun twoWordNameWinsOverFirstWord() {
        val o = run("Send Omar Hassan see you at five", Contacts(true, book))
        assertEquals(FlowOutcome.Confirm("Omar Hassan", "201112223333", "see you at five", false), o)
    }

    @Test fun firstWordUsedWhenTwoWordNameDoesNotExist() {
        val o = run("Send Layla good night", Contacts(true, book))
        assertEquals(FlowOutcome.Confirm("Layla", "201234567890", "good night", false), o)
    }

    @Test fun nameStartingWithLamIsNotStripped() {
        val book2 = listOf(ContactEntry(9, "ليلى", "01011112222"))
        val o = run("أرسل ليلى مرحبا", Contacts(true, book2))
        assertEquals(FlowOutcome.Confirm("ليلى", "201011112222", "مرحبا", false), o)
    }

    @Test fun duplicateNamesAskTheUser() {
        val two = listOf(ContactEntry(1, "Ahmed Ali", "01011111111"), ContactEntry(2, "Ahmed Samir", "01022222222"))
        val o = run("Send Ahmed hello", Contacts(true, two))
        assertTrue(o is FlowOutcome.Choose && !o.onlyTransliterated && o.options.size == 2)
    }

    @Test fun missingPermissionAsksForIt() {
        val c = Contacts(false, book)
        assertEquals(FlowOutcome.NeedPermission, run("Send Ahmed hello", c))
        assertEquals(0, c.loads)
    }

    @Test fun unknownNameNotFound() {
        assertEquals(FlowOutcome.NotFound("Zed"), run("Send Zed hello", Contacts(true, book)))
    }

    @Test fun selfMessageUsesSavedNumberWithoutContactsPermission() {
        val c = Contacts(false, emptyList())
        val o = run("send me buy milk", c, Settings(selfNumber = "01055556666"))
        assertEquals(FlowOutcome.Confirm(null, "201055556666", "buy milk", false), o)
        assertEquals(0, c.loads)
    }

    @Test fun selfMessageArabic() {
        val o = run("أرسل لنفسي اشتر الحليب", Contacts(false, emptyList()), Settings(selfNumber = "٠١٠٥٥٥٥٦٦٦٦"))
        assertEquals(FlowOutcome.Confirm(null, "201055556666", "اشتر الحليب", false), o)
    }

    @Test fun selfWithoutNumberExplains() {
        assertEquals(FlowOutcome.SelfNumberMissing, run("send myself hi there", Contacts(true, book)))
    }

    @Test fun invalidContactNumber() {
        val bad = listOf(ContactEntry(1, "Ahmed", "123"))
        assertEquals(FlowOutcome.InvalidNumber, run("Send Ahmed hello", Contacts(true, bad)))
    }

    @Test fun localNumberNeedsCountryCode() {
        assertEquals(FlowOutcome.InvalidNumber, run("Send Ahmed hello", Contacts(true, book), Settings(countryCode = "")))
    }

    @Test fun modelCallWithExplicitNumberSkipsContacts() {
        val c = Contacts(false, emptyList())
        val flow = WhatsAppFlow(Settings(), c)
        val call = ToolCall("send_whatsapp_message", mapOf("recipient_query" to "Mom", "phone_number" to "+٢٠١٠١٢٣٤٥٦٧٨", "message_body" to "hi", "is_business" to true))
        val o = flow.start(flow.requestFrom(call, false, "ignored"))
        assertEquals(FlowOutcome.Confirm("Mom", "201012345678", "hi", true), o)
        assertEquals(0, c.loads)
    }

    @Test fun modelCallUsesItsOwnFieldsNotTheSentence() {
        val flow = WhatsAppFlow(Settings(), Contacts(true, book))
        val call = ToolCall("send_whatsapp_message", mapOf("recipient_query" to "Omar Hassan", "message_body" to "on my way"))
        val o = flow.start(flow.requestFrom(call, false, "tell omar hassan on my way"))
        assertEquals(FlowOutcome.Confirm("Omar Hassan", "201112223333", "on my way", false), o)
    }

    @Test fun previewBodyIsExactlyTheUsersWords() {
        val o = run("Send Ahmed Meet me at 5PM, OK?", Contacts(true, listOf(book[0], book[1]))) as FlowOutcome.Confirm
        assertEquals("Meet me at 5PM, OK?", o.body)
    }

    @Test fun lookupFindsAndNeverNeedsModel() {
        val flow = WhatsAppFlow(Settings(), Contacts(true, book))
        val r = flow.lookup("Omar")
        assertTrue(r is LookupOutcome.Found && r.entries.single().displayName == "Omar Hassan")
        assertEquals(LookupOutcome.NotFound("Zed"), flow.lookup("Zed"))
        assertEquals(LookupOutcome.NeedPermission, WhatsAppFlow(Settings(), Contacts(false, book)).lookup("Omar"))
    }
}
