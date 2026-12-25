package com.personal.assistant

import com.personal.assistant.ai.WritingStyle
import com.personal.assistant.features.AnvoTongue
import com.personal.assistant.features.Extras
import org.junit.Assert.assertEquals
import org.junit.Test

class ExtraLocksTest {
    @Test fun lockedUntilOpened() {
        val before = Extras.read
        try {
            Extras.read = { false }
            assertEquals(Extras.locked(true), AnvoTongue.reply("دليل لسان أنفو"))
            assertEquals(WritingStyle.DEFAULT, WritingStyle.of("stubborn"))
            Extras.read = { true }
            assertEquals(WritingStyle.STUBBORN, WritingStyle.of("stubborn"))
        } finally {
            Extras.read = before
        }
    }
}
