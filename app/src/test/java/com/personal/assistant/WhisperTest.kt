package com.personal.assistant

import com.personal.assistant.local.WhisperCatalog
import com.personal.assistant.voice.SilenceDetector
import com.personal.assistant.voice.WhisperRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhisperTest {
    @Test fun everyModelCanBeVerified() {
        assertTrue(WhisperCatalog.all.all { it.usable })
        assertEquals(WhisperCatalog.all.size, WhisperCatalog.all.map { it.file }.toSet().size)
    }

    @Test fun recommendationFollowsMemory() {
        assertEquals(WhisperCatalog.base, WhisperCatalog.recommended(2800))
        assertEquals(WhisperCatalog.small, WhisperCatalog.recommended(3800))
        assertEquals(WhisperCatalog.small, WhisperCatalog.recommended(11000))
        assertFalse(WhisperCatalog.suitsPhone(WhisperCatalog.turbo, 5600))
    }

    @Test fun lowMemoryIsRefused() {
        assertTrue(WhisperCatalog.fits(WhisperCatalog.small, 1500, false))
        assertFalse(WhisperCatalog.fits(WhisperCatalog.small, 1000, false))
        assertFalse(WhisperCatalog.fits(WhisperCatalog.small, 4000, true))
    }

    @Test fun recordingEndsAfterSpeechThenSilence() {
        val d = SilenceDetector()
        repeat(5) { assertFalse(d.add(0.002f)) }
        repeat(10) { assertFalse(d.add(0.1f)) }
        repeat(14) { assertFalse(d.add(0.002f)) }
        assertTrue(d.add(0.002f))
        assertTrue(d.worthTranscribing)
    }

    @Test fun silenceIsNeverTranscribed() {
        val d = SilenceDetector()
        repeat(59) { assertFalse(d.add(0.002f)) }
        assertTrue(d.add(0.002f))
        assertFalse(d.worthTranscribing)
    }

    @Test fun soundAnnotationsAreRemoved() {
        assertEquals("", WhisperRecognizer.clean(" [BLANK_AUDIO] "))
        assertEquals("افتح الكاميرا", WhisperRecognizer.clean(" (موسيقى) افتح الكاميرا"))
    }
}
