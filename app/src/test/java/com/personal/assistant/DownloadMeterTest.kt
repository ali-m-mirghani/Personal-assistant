package com.personal.assistant

import com.personal.assistant.local.DownloadMeter
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadMeterTest {
    @Test fun speedAndEtaFollowTheNetwork() {
        val meter = DownloadMeter(0, 0)
        assertEquals(1000L, meter.sample(1000, 1000))
        assertEquals(9L, meter.etaSeconds(9000))
        assertEquals(3000L, meter.sample(4000, 2000))
        assertEquals(3L, meter.etaSeconds(6000))
        val stalled = DownloadMeter(0, 0)
        stalled.sample(0, 1000)
        assertEquals(-1L, stalled.etaSeconds(5000))
    }

    @Test fun formats() {
        assertEquals("1.500", DownloadMeter.megabytes(1_572_864))
        assertEquals("1:05", DownloadMeter.duration(65))
        assertEquals("1:00:01", DownloadMeter.duration(3601))
    }
}
