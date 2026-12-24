package com.personal.assistant.local

import android.app.ActivityManager
import android.app.ApplicationExitInfo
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

    /** How the last process of the app ended, as Android recorded it (Android 11 and later). */
    fun lastExit(): String {
        if (Build.VERSION.SDK_INT < 30) return ""
        val e = runCatching { activityManager.getHistoricalProcessExitReasons(app.packageName, 0, 1).firstOrNull() }
            .getOrNull() ?: return ""
        val why = when (e.reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
            ApplicationExitInfo.REASON_CRASH -> "app crash"
            ApplicationExitInfo.REASON_ANR -> "not responding"
            ApplicationExitInfo.REASON_SIGNALED -> "killed by signal"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive resource use"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "closed by the user"
            else -> "other"
        }
        return "exit: $why (reason ${e.reason}, status ${e.status}), memory ${e.rss / 1024} MB, ${e.description.orEmpty()}"
    }

    private companion object {
        const val MB = 1024L * 1024L
    }
}
