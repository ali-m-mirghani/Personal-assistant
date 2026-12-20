package com.personal.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppRulesTest {
    private fun first(text: String) = WhatsAppRules.parse(text).firstOrNull()
    private fun has(text: String, name: String, body: String) =
        WhatsAppRules.parse(text).any { it.recipient == name && it.body == body }

    // English
    @Test fun sendNameBody() = assertTrue(has("Send Ahmed good evening", "Ahmed", "good evening"))
    @Test fun sendNameTwoWordsOffered() = assertTrue(has("Send Ahmed Ali good evening", "Ahmed Ali", "good evening"))
    @Test fun sendToName() = assertTrue(has("send to Ahmed good evening", "Ahmed", "good evening"))
    @Test fun sendMessageToNameSaying() = assertTrue(has("Send a message to Ahmed saying good evening", "Ahmed", "good evening"))
    @Test fun sendWhatsAppMessageToName() = assertTrue(has("send a whatsapp message to Ahmed that I am late", "Ahmed", "I am late"))
    @Test fun colonSeparatesNameAndBody() {
        val s = WhatsAppRules.parse("Send Ahmed Ali: see you soon")
        assertEquals(listOf(MessageSplit("Ahmed Ali", "see you soon")), s)
    }
    @Test fun textVerb() = assertTrue(has("text Sara where are you", "Sara", "where are you"))
    @Test fun whatsappVerb() = assertTrue(has("WhatsApp Sara hello", "Sara", "hello"))
    @Test fun pleaseOpener() = assertTrue(has("please send Ahmed hello there", "Ahmed", "hello there"))
    @Test fun aMessageAfterName() = assertTrue(has("send Ahmed a message hello", "Ahmed", "hello"))
    @Test fun sendMe() = assertTrue(has("send me buy milk", "me", "buy milk"))
    @Test fun sendMyself() = assertTrue(has("send myself call the bank", "myself", "call the bank"))
    @Test fun noteToSelf() = assertEquals(listOf(MessageSplit("note to self", "buy milk")), WhatsAppRules.parse("note to self buy milk"))
    @Test fun bodyKeepsUserWordsAndCase() = assertTrue(has("Send Ahmed Meet me at 5PM, OK?", "Ahmed", "Meet me at 5PM, OK?"))

    // Arabic
    @Test fun arabicSend() = assertTrue(has("أرسل لأحمد مساء الخير", "أحمد", "مساء الخير"))
    @Test fun arabicSendKeepsRawVariant() = assertTrue(has("أرسل لأحمد مساء الخير", "لأحمد", "مساء الخير"))
    @Test fun arabicNameStartingWithLam() = assertTrue(has("أرسل ليلى مرحبا بك", "ليلى", "مرحبا بك"))
    @Test fun arabicSendRisalaTo() = assertTrue(has("أرسل رسالة إلى أحمد مساء الخير", "أحمد", "مساء الخير"))
    @Test fun arabicSendRisalaLam() = assertTrue(has("ارسل رسالة لأحمد مساء الخير", "أحمد", "مساء الخير"))
    @Test fun arabicTaqul() = assertTrue(has("أرسل لأحمد رسالة تقول مساء الخير", "أحمد", "مساء الخير"))
    @Test fun arabicColon() = assertTrue(has("أرسل لأحمد علي: أنا في الطريق", "أحمد علي", "أنا في الطريق"))
    @Test fun arabicSelf() = assertTrue(has("أرسل لنفسي اشتر الحليب", "نفسي", "اشتر الحليب"))
    @Test fun arabicSelfNotes() = assertTrue(has("أرسل إلى المحفوظات موعد الطبيب", "المحفوظات", "موعد الطبيب"))
    @Test fun arabicEgyptianVerb() = assertTrue(has("ابعت لماما صباح الخير", "ماما", "صباح الخير"))
    @Test fun arabicPolite() = assertTrue(has("من فضلك أرسل لأحمد أنا قادم", "أحمد", "أنا قادم"))
    @Test fun arabicDigitsKeptInBody() = assertTrue(has("أرسل لأحمد موعدنا الساعة ٥", "أحمد", "موعدنا الساعة ٥"))

    // Representative call
    @Test fun routerProducesValidToolCall() {
        val call = DefaultRuleRouter.match("Send Ahmed good evening")
        assertNotNull(call)
        assertEquals("send_whatsapp_message", call!!.name)
        assertEquals("Ahmed", call.args["recipient_query"])
        assertEquals("good evening", call.args["message_body"])
        assertTrue(ToolRouter().validate(call) is ToolValidation.Valid)
    }

    // Search order
    @Test fun searchOrderLongestFirstThenUnstripped() {
        val order = WhatsAppRules.searchOrder(WhatsAppRules.parse("أرسل لأحمد علي مرحبا"))
        assertEquals(2, order[0].nameWords)
        assertEquals(false, order[0].strippedPrefix)
        assertEquals(true, order[1].strippedPrefix)
        assertEquals(1, order.last().nameWords)
    }

    // Negative cases: must not produce a command
    @Test fun question() = assertNull(first("What is send?"))
    @Test fun questionWithVerb() = assertNull(first("Can you send Ahmed hello?"))
    @Test fun noVerb() = assertNull(first("Ahmed good evening"))
    @Test fun verbOnly() = assertNull(first("send"))
    @Test fun verbAndNameOnly() = assertNull(first("send Ahmed"))
    @Test fun emailIsNotWhatsApp() = assertNull(first("send me an email about the report"))
    @Test fun emailArabic() = assertNull(first("أرسل لأحمد ايميل"))
    @Test fun smsIsNotWhatsApp() = assertNull(first("send sms to Ahmed hello"))
    @Test fun weatherQuestion() = assertNull(first("what is the weather today"))
    @Test fun emptyText() = assertNull(first("   "))
    @Test fun arabicQuestion() = assertNull(first("ما هو الإرسال؟"))
    @Test fun alarmCommandIsNotAMessage() = assertNull(first("اضبط منبها الساعة 7"))
    @Test fun leadWordAsNameIsRejected() = assertNull(first("send saying hello"))
}
