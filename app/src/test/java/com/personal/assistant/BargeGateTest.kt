package com.personal.assistant

import com.personal.assistant.voice.BargeGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BargeGateTest {
    @Test fun needsSustainedSound() {
        val gate = BargeGate()
        assertFalse(gate.feed(5000.0))
        assertFalse(gate.feed(100.0))
        assertFalse(gate.feed(5000.0))
        assertFalse(gate.feed(5000.0))
        assertTrue(gate.feed(5000.0))
    }
}
