package com.personal.assistant.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CpuFeaturesTest {
    private val withDotProd = """
        processor	: 0
        BogoMIPS	: 38.40
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm lrcpc dcpop asimddp
        CPU implementer	: 0x41
    """.trimIndent()

    private val withoutDotProd = """
        processor	: 0
        Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 cpuid
        CPU implementer	: 0x41
    """.trimIndent()

    @Test fun detectsDotProd() = assertTrue(CpuFeatures.hasDotProd(withDotProd))

    @Test fun missingDotProd() = assertFalse(CpuFeatures.hasDotProd(withoutDotProd))

    @Test fun onlyWholeWordCounts() =
        assertFalse(CpuFeatures.hasDotProd("Features\t: fp asimd asimddpx"))

    @Test fun x86HasNoFeaturesLine() =
        assertFalse(CpuFeatures.hasDotProd("flags\t: fpu vme de pse asimddp"))

    @Test fun emptyText() = assertFalse(CpuFeatures.hasDotProd(""))
}
