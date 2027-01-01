package com.personal.assistant.local

import java.io.File

/** Reads CPU capabilities from /proc/cpuinfo. Pure logic, unit-tested on the JVM. */
object CpuFeatures {
    // On arm64 Linux the Dot Product extension is reported as "asimddp" in the "Features" line.
    private val dotProd = Regex("(?m)^Features\\s*:.*\\basimddp\\b")

    fun hasDotProd(cpuinfo: String): Boolean = dotProd.containsMatchIn(cpuinfo)

    fun readCpuInfo(): String? = try {
        File("/proc/cpuinfo").readText()
    } catch (e: Exception) {
        null
    }
}
