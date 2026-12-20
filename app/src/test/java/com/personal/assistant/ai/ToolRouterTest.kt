package com.personal.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolRouterTest {
    private val router = ToolRouter()

    private fun call(name: String, vararg args: Pair<String, Any?>) = ToolCall(name, mapOf(*args))
    private fun assertValid(c: ToolCall) = assertTrue(router.validate(c) is ToolValidation.Valid)
    private fun assertInvalid(c: ToolCall) = assertTrue(router.validate(c) is ToolValidation.Invalid)
    private fun alarm(hour: Any? = 7, minute: Any? = 0, vararg extra: Pair<String, Any?>) =
        call("set_alarm", "hour" to hour, "minute" to minute, "label" to "wake", *extra)

    @Test fun validAlarm() = assertValid(alarm())
    @Test fun alarmHour24Invalid() = assertInvalid(alarm(hour = 24))
    @Test fun alarmMinute60Invalid() = assertInvalid(alarm(minute = 60))
    @Test fun alarmNegativeMinuteInvalid() = assertInvalid(alarm(minute = -1))
    @Test fun alarmMissingLabelInvalid() = assertInvalid(call("set_alarm", "hour" to 7, "minute" to 0))
    @Test fun alarmDaysValid() = assertValid(alarm(7, 0, "days" to listOf(1, 7)))
    @Test fun alarmDaysOutOfRangeInvalid() = assertInvalid(alarm(7, 0, "days" to listOf(8)))
    @Test fun alarmDaysEmptyInvalid() = assertInvalid(alarm(7, 0, "days" to emptyList<Int>()))
    @Test fun alarmHourStringInvalid() = assertInvalid(alarm(hour = "7"))
    @Test fun alarmFractionalHourInvalid() = assertInvalid(alarm(hour = 7.5))

    @Test fun wholeDoubleIsCoercedToInt() {
        val v = router.validate(alarm(hour = 7.0)) as ToolValidation.Valid
        assertEquals(7, v.call.args["hour"])
    }

    @Test fun unknownToolInvalid() = assertInvalid(call("launch_rocket"))
    @Test fun unknownParameterInvalid() = assertInvalid(alarm(7, 0, "volume" to 3))

    @Test fun timerValid() = assertValid(call("set_timer", "seconds" to 300, "label" to "tea"))
    @Test fun timerZeroInvalid() = assertInvalid(call("set_timer", "seconds" to 0, "label" to "x"))

    @Test fun callNeedsOneOfTwo() = assertInvalid(call("make_call"))
    @Test fun callWithQueryValid() = assertValid(call("make_call", "recipient_query" to "Ahmed"))
    @Test fun callWithPhoneValid() = assertValid(call("make_call", "phone_number" to "+201001234567"))
    @Test fun callWithBadPhoneInvalid() = assertInvalid(call("make_call", "phone_number" to "abc"))
    @Test fun callWithShortPhoneInvalid() = assertInvalid(call("make_call", "phone_number" to "12345"))

    @Test fun panelWifiValid() = assertValid(call("open_settings_panel", "panel" to "wifi"))
    @Test fun panelUnknownInvalid() = assertInvalid(call("open_settings_panel", "panel" to "bluetooth"))

    @Test fun whatsappValid() =
        assertValid(call("send_whatsapp_message", "recipient_query" to "Ahmed", "message_body" to "hi"))

    @Test fun whatsappMissingBodyInvalid() =
        assertInvalid(call("send_whatsapp_message", "recipient_query" to "Ahmed"))

    @Test fun whatsappBlankBodyInvalid() =
        assertInvalid(call("send_whatsapp_message", "recipient_query" to "Ahmed", "message_body" to "  "))

    @Test fun whatsappBusinessFlagMustBeBoolean() = assertInvalid(
        call("send_whatsapp_message", "recipient_query" to "A", "message_body" to "hi", "is_business" to "yes")
    )
}
