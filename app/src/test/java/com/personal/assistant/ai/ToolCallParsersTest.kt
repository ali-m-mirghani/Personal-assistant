package com.personal.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallParsersTest {
    private fun json(s: String) = ToolCallParsers.parse("json_gbnf", s)

    @Test fun toolCallWithArgs() {
        val r = json("""{"tool": "set_timer", "args": {"seconds": 5400, "label": "مؤقت"}}""")
        assertEquals(ParsedModelOutput.Call("set_timer", mapOf("seconds" to 5400L, "label" to "مؤقت")), r)
    }

    @Test fun replyOnly() {
        assertEquals(ParsedModelOutput.Reply("طوكيو."), json("""{"reply": "طوكيو."}"""))
    }

    @Test fun thinkBlockAndWhitespaceAreIgnored() {
        val r = json("<think>\n\n</think>\n\n  {\"reply\": \"hi\"}  \n")
        assertEquals(ParsedModelOutput.Reply("hi"), r)
    }

    @Test fun argsThatAreNotAnObjectBecomeEmpty() {
        assertEquals(ParsedModelOutput.Call("open_app", emptyMap()), json("""{"tool": "open_app", "args": 5}"""))
        assertEquals(ParsedModelOutput.Call("open_app", emptyMap()), json("""{"tool": "open_app"}"""))
    }

    @Test fun invalidShapes() {
        for (bad in listOf("", "hello there", "{\"tool\": ", "[1,2]", "\"just text\"", "{\"x\": 1}", "{\"tool\": 5}", "{\"reply\": \"\"}", "{\"reply\": 3}", "{} trailing")) {
            assertTrue("should be invalid: $bad", json(bad) is ParsedModelOutput.Invalid)
        }
    }

    @Test fun unicodeEscapesInsideValuesAreDecoded() {
        val r = json("""{"tool": "navigate_to", "args": {"destination": "\u0645\u0648\u0644"}}""") as ParsedModelOutput.Call
        assertEquals("مول", r.args["destination"])
    }

    @Test fun listsBooleansAndNumbersKeepTheirTypes() {
        val r = json("""{"tool": "set_alarm", "args": {"hour": 6, "minute": 30, "label": "x", "days": [2, 4], "is_business": true}}""") as ParsedModelOutput.Call
        assertEquals(listOf(2L, 4L), r.args["days"])
        assertEquals(true, r.args["is_business"])
    }

    @Test fun parsedOutputPassesToolRouterWhenValid() {
        val r = json("""{"tool": "set_alarm", "args": {"hour": 6, "minute": 30, "label": "x", "days": [2]}}""") as ParsedModelOutput.Call
        assertTrue(ToolRouter().validate(ToolCall(r.name, r.args)) is ToolValidation.Valid)
    }

    // ---------------------------------------------------------------- FunctionGemma

    private fun fg(s: String) = ToolCallParsers.parse("functiongemma", s)

    @Test fun functionGemmaCallWithEscapedTextAndTypedNumbers() {
        val r = fg("<start_function_call>call:set_timer{seconds:<escape>300<escape>,label:<escape>مؤقت<escape>}<end_function_call>")
        assertEquals(ParsedModelOutput.Call("set_timer", mapOf("seconds" to 300L, "label" to "مؤقت")), r)
    }

    @Test fun functionGemmaBareValuesListsAndBooleans() {
        val r = fg("call:set_alarm{hour:6,minute:30,label:<escape>x<escape>,days:[2, 4]}") as ParsedModelOutput.Call
        assertEquals(6L, r.args["hour"])
        assertEquals(listOf(2L, 4L), r.args["days"])
        val w = fg("call:send_whatsapp_message{recipient_query:<escape>منى<escape>,message_body:<escape>وصلت<escape>,is_business:true}") as ParsedModelOutput.Call
        assertEquals(true, w.args["is_business"])
    }

    @Test fun functionGemmaPlainTextAndBrokenCalls() {
        assertEquals(ParsedModelOutput.Reply("Tokyo."), fg("  Tokyo. "))
        assertTrue(fg("<start_function_call>call:set_timer") is ParsedModelOutput.Invalid)
        assertTrue(fg("") is ParsedModelOutput.Invalid)
    }

    @Test fun unknownFormatIsInvalid() {
        assertTrue(ToolCallParsers.parse("xml", "<a/>") is ParsedModelOutput.Invalid)
        assertTrue(!ToolCallParsers.supports("xml"))
    }
}
