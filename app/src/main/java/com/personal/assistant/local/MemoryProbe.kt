package com.personal.assistant.local

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager

data class MemorySnapshot(
    val totalMb: Long,
    val availMb: Long,
    val lowMemory: Boolean,
    val isLowRamDevice: Boolean,
)

/** Reads the numbers MemoryPolicy and MemoryGuard decide with. All decisions stay in those pure objects. */
class MemoryProbe(context: Context) {
    private val app = context.applicationContext
    private val activityManager = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val powerManager = app.getSystemService(Context.POWER_SERVICE) as PowerManager

    fun snapshot(): MemorySnapshot {
        val info = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(info)
        return MemorySnapshot(
            totalMb = info.totalMem / MB,
            availMb = info.availMem / MB,
            lowMemory = info.lowMemory,
            isLowRamDevice = activityManager.isLowRamDevice,
        )
    }

    fun availMb(): Long = snapshot().availMb

    fun isArm64(): Boolean = Build.SUPPORTED_ABIS.contains("arm64-v8a")

    fun detectedTier(): Tier {
        val s = snapshot()
        return MemoryPolicy.tierFor(s.totalMb, s.isLowRamDevice, isArm64())
    }

    fun cores(): Int = Runtime.getRuntime().availableProcessors()

    /** Power saver or a severely hot phone: fewer threads and shorter replies (SPEC.md 14.3). */
    fun reducedMode(): Boolean {
        if (powerManager.isPowerSaveMode) return true
        if (Build.VERSION.SDK_INT >= 29 && powerManager.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) return true
        return false
    }

    private companion object {
        const val MB = 1024L * 1024L
    }
}
