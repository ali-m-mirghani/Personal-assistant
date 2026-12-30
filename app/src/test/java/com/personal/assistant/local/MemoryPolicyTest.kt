package com.personal.assistant.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryPolicyTest {
    @Test fun tierFollowsTotalMemory() {
        assertEquals(Tier.S, MemoryPolicy.tierFor(2_000, false, true))
        assertEquals(Tier.S, MemoryPolicy.tierFor(3 * 1024L - 1, false, true))
        assertEquals(Tier.M, MemoryPolicy.tierFor(3 * 1024L, false, true))
        assertEquals(Tier.M, MemoryPolicy.tierFor(3_500, false, true)) // a "4 GB" phone reports about 3.5 GB
        assertEquals(Tier.M, MemoryPolicy.tierFor(5 * 1024L - 1, false, true))
        assertEquals(Tier.L, MemoryPolicy.tierFor(5 * 1024L, false, true))
        assertEquals(Tier.L, MemoryPolicy.tierFor(11_000, false, true))
    }

    @Test fun lowRamDeviceOrNon64BitIsAlwaysTierS() {
        assertEquals(Tier.S, MemoryPolicy.tierFor(8_000, true, true))
        assertEquals(Tier.S, MemoryPolicy.tierFor(8_000, false, false))
    }

    @Test fun settingOverridesDetectionOnlyWhenNotAuto() {
        assertEquals(Tier.M, MemoryPolicy.effectiveTier("auto", Tier.M))
        assertEquals(Tier.L, MemoryPolicy.effectiveTier("L", Tier.S))
        assertEquals(Tier.S, MemoryPolicy.effectiveTier("s", Tier.L))
        assertEquals(Tier.M, MemoryPolicy.effectiveTier("garbage", Tier.M))
        assertNull(Tier.parse("auto"))
    }

    @Test fun contextAndIdleTimesPerTier() {
        assertEquals(1024, MemoryPolicy.nCtx(Tier.S))
        assertEquals(2048, MemoryPolicy.nCtx(Tier.M))
        assertEquals(2048, MemoryPolicy.nCtx(Tier.L))
        assertEquals(600, MemoryPolicy.idleUnloadSeconds(Tier.S))
        assertEquals(600, MemoryPolicy.idleUnloadSeconds(Tier.M))
        assertEquals(600, MemoryPolicy.idleUnloadSeconds(Tier.L))
    }

    @Test fun threadsAreCappedAndHalvedWhenReduced() {
        assertEquals(2, MemoryPolicy.threads(Tier.L, 8, false))
        assertEquals(2, MemoryPolicy.threads(Tier.M, 16, false))
        assertEquals(2, MemoryPolicy.threads(Tier.S, 8, false))
        assertEquals(1, MemoryPolicy.threads(Tier.M, 1, false))
        assertEquals(1, MemoryPolicy.threads(Tier.L, 8, true))
        assertEquals(1, MemoryPolicy.threads(Tier.S, 2, true))
        assertEquals(200, MemoryPolicy.maxNewTokens(false))
        assertTrue(MemoryPolicy.maxNewTokens(true) < MemoryPolicy.maxNewTokens(false))
    }

    @Test fun kvEstimateForQwen3At2048Is224Mb() {
        assertEquals(224L, MemoryPolicy.kvMb(2048))
        assertEquals(112L, MemoryPolicy.kvMb(1024))
        assertEquals(379L, MemoryPolicy.fileMb(396_705_472L))
    }

    // need for the 0.6B model at 2048 = 379 + 224 + 100 = 703 MB
    private val smallModel = 396_705_472L

    @Test fun canLoadBoundaryIsExactlyMinFreeAfterLoad() {
        val need = 703L
        assertTrue(MemoryGuard.canLoad(need + 450, false, smallModel, 2048).allowed)
        assertFalse(MemoryGuard.canLoad(need + 449, false, smallModel, 2048).allowed)
        assertEquals(LoadRefusal.NOT_ENOUGH_FREE, MemoryGuard.canLoad(need + 449, false, smallModel, 2048).refusal)
        assertEquals(450L, MemoryGuard.canLoad(need + 450, false, smallModel, 2048).freeAfterMb)
    }

    @Test fun lowMemoryFlagRefusesEvenWithPlentyFree() {
        val d = MemoryGuard.canLoad(10_000, true, smallModel, 2048)
        assertFalse(d.allowed)
        assertEquals(LoadRefusal.LOW_MEMORY_FLAG, d.refusal)
    }

    @Test fun twoGbPhoneNeverLoadsAModel() {
        // about 800 MB free on a 2 GB phone: far below what any model needs
        assertFalse(MemoryGuard.canLoad(800, false, smallModel, 2048).allowed)
    }

    @Test fun abortAndTrimThresholds() {
        assertTrue(MemoryGuard.shouldAbortGeneration(349))
        assertFalse(MemoryGuard.shouldAbortGeneration(350))
        assertFalse(MemoryGuard.shouldUnloadOnTrim(5))
        assertTrue(MemoryGuard.shouldUnloadOnTrim(10)) // TRIM_MEMORY_RUNNING_LOW
        assertTrue(MemoryGuard.shouldUnloadOnTrim(20)) // TRIM_MEMORY_UI_HIDDEN: the app left the foreground
    }
}
