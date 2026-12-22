package com.personal.assistant

import com.personal.assistant.ai.ChatTitler
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatTitlerTest {
    @Test fun titlesAreTidied() {
        assertEquals("ضبط منبه الصباح", ChatTitler.clean("<think>\n\n</think>\n«ضبط منبه الصباح».\nشرح"))
        assertEquals("Morning alarm", ChatTitler.clean("Title: \"Morning alarm\""))
        assertEquals(null, ChatTitler.clean("  \"\" "))
    }
}
