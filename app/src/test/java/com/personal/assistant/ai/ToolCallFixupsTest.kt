package com.personal.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ToolCallFixupsTest {
    private val router = ToolRouter()

    @Test fun missingLabelIsFilledInTheCommandsLanguage() {
        val t = ToolCallFixups.apply(ToolCall("set_timer", mapOf("seconds" to 5400)), "ذكّرني بعد ساعة ونصف")
        assertEquals("مؤقت", t.args["label"])
        val a = ToolCallFixups.apply(ToolCall("set_alarm", mapOf("hour" to 6, "minute" to 0)), "wake me at six")
        assertEquals("Alarm", a.args["label"])
        assertEquals("Timer", ToolCallFixups.apply(ToolCall("set_timer", mapOf("seconds" to 60, "label" to " ")), "timer").args["label"])
        assertEquals("منبه", ToolCallFixups.apply(ToolCall("set_alarm", mapOf("hour" to 6, "minute" to 0)), "المنبه").args["label"])
    }

    @Test fun existingLabelIsKept() {
        val c = ToolCall("set_timer", mapOf("seconds" to 60, "label" to "pasta"))
        assertSame(c, ToolCallFixups.apply(c, "timer"))
    }

    @Test fun fixedCallNowValidates() {
        val fixed = ToolCallFixups.apply(ToolCall("set_timer", mapOf("seconds" to 5400)), "remind me in ninety minutes")
        assertEquals(ToolValidation.Valid(ToolCall("set_timer", mapOf("seconds" to 5400, "label" to "Timer"))), router.validate(fixed))
    }

    @Test fun numberInRecipientQueryBecomesPhoneNumberForCalls() {
        val c = ToolCallFixups.apply(ToolCall("make_call", mapOf("recipient_query" to "01012345678")), "اتصل 01012345678")
        assertEquals(mapOf("phone_number" to "01012345678"), c.args)
        assertEquals(ToolValidation.Valid(c), router.validate(c))
    }

    @Test fun whatsappKeepsItsRecipientQueryAndGainsThePhoneNumber() {
        val c = ToolCallFixups.apply(
            ToolCall("send_whatsapp_message", mapOf("recipient_query" to "+20 101 234 5678", "message_body" to "hi")), "send"
        )
        assertEquals("+20 101 234 5678", c.args["phone_number"])
        assertEquals("+20 101 234 5678", c.args["recipient_query"])
        assertEquals(ToolValidation.Valid(c), router.validate(c))
    }

    @Test fun namesAndExplicitPhoneNumbersAreNotTouched() {
        val a = ToolCall("make_call", mapOf("recipient_query" to "mom"))
        assertSame(a, ToolCallFixups.apply(a, "call mom"))
        val b = ToolCall("make_call", mapOf("recipient_query" to "0101234567812", "phone_number" to "0109999999"))
        assertSame(b, ToolCallFixups.apply(b, "call"))
    }

    @Test fun otherToolsPassThrough() {
        val c = ToolCall("open_app", mapOf("app_name" to "chrome"))
        assertSame(c, ToolCallFixups.apply(c, "open chrome"))
    }
}
