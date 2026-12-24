package com.personal.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RunawayReplyTest {
    @Test fun unclosedReplyIsKept() {
        assertEquals("سنبدأ بالخطة…", RunawayReply.salvage("{\"reply\": \"سنبدأ بالخطة"))
        assertEquals("We can start…", RunawayReply.salvage("{\"reply\":\"We can start"))
    }

    @Test fun loopIsCutToOne() {
        val said = RunawayReply.salvage("{\"reply\":\"نعم. " + "سنفعل ذلك. ".repeat(10))!!
        assertEquals(1, Regex("سنفعل").findAll(said).count())
    }

    @Test fun ordinaryTextAndToolCallsAreLeftAlone() {
        assertEquals(0, RunawayReply.repeated("ha ha ha, that was a good one"))
        assertEquals(0, RunawayReply.repeated("-".repeat(100)))
        assertNull(RunawayReply.salvage("{\"tool\": \"set_timer\""))
        assertNull(RunawayReply.salvage(""))
    }
}
