package com.personal.assistant.local

/** Memory tiers of SPEC.md 14.3. S has no model in models.json yet, so it runs the rule router only. */
enum class Tier {
    S, M, L;

    companion object {
        /** "S", "M" or "L" (any case); anything else, including "auto", is null. */
        fun parse(setting: String): Tier? = entries.firstOrNull { it.name.equals(setting.trim(), ignoreCase = true) }
    }
}

/**
 * Every number that decides when the model may be loaded (SPEC.md section 7). Pure Kotlin so JVM tests cover it.
 * The values are first guesses to be measured on a real phone; the final ones go to HANDOFF.md.
 */
object MemoryPolicy {
    /** The model is loaded only if at least this much memory stays free afterwards. Lowered from 700 at the user's request. */
    const val MIN_FREE_AFTER_LOAD_MB = 450

    /** Below this during generation the generation is cancelled and the model is unloaded at once. */
    const val CRITICAL_FREE_MB = 350

    /** Estimated memory of the app and compute buffers on top of the model file and the KV cache. */
    const val OVERHEAD_MB = 100

    /**
     * KV cache bytes per context token: 2 (K and V) x 28 layers x 8 KV heads x 128 head dim x 2 bytes (f16).
     * This is the Qwen3 0.6B and 1.7B architecture as I know it; it is an ESTIMATE that was not read from the
     * GGUF files here. The JNI layer keeps llama.cpp's default f16 KV cache. Replace it with the number
     * measured on the phone (free memory before and after load on the diagnostics screen).
     */
    const val KV_BYTES_PER_TOKEN_ESTIMATE = 114_688L

    /** Total memory below which the tier is S, and below which it is M (the device reports less than the box says). */
    const val TIER_M_FROM_MB = 3 * 1024L
    const val TIER_L_FROM_MB = 5 * 1024L

    /** ActivityManager level TRIM_MEMORY_RUNNING_LOW; this level or a higher one unloads the model. */
    const val TRIM_UNLOAD_LEVEL = 10

    /** Generation checks free memory every this many pieces of text. */
    const val MEMORY_CHECK_EVERY_PIECES = 8

    /** One generation, reading the prompt included. A first value, to be tuned on a phone. */
    const val GENERATION_LIMIT_SECONDS = 150

    /** Longest reply, in tokens. A tool call is about 60; a short chat reply fits easily. */
    const val MAX_NEW_TOKENS = 200
    const val MAX_THREADS = 2
    const val MAX_NEW_TOKENS_REDUCED = 96

    fun tierFor(totalMemMb: Long, isLowRamDevice: Boolean, isArm64: Boolean): Tier = when {
        isLowRamDevice || !isArm64 -> Tier.S
        totalMemMb < TIER_M_FROM_MB -> Tier.S
        totalMemMb < TIER_L_FROM_MB -> Tier.M
        else -> Tier.L
    }

    /** The tier to use: the user's choice, or the detected one for "auto". */
    fun effectiveTier(setting: String, detected: Tier): Tier = Tier.parse(setting) ?: detected

    fun nCtx(t: Tier): Int = if (t == Tier.S) 1024 else 2048

    fun idleUnloadSeconds(t: Tier): Int = when (t) {
        Tier.S -> 600   // the command model is small, and reading its tools again takes seconds
        Tier.M -> 600
        Tier.L -> 600
    }

    /**
     * Inference threads: at most 2, never more than half the cores (at least 1). With 4, ggml's threads wait for
     * the slowest one; on a 2 big + 6 little phone reading fell from 35 to 7 tokens/s while 2 threads kept 27.
     * [reduced] (power saver or a hot phone) halves that again.
     */
    fun threads(t: Tier, cores: Int, reduced: Boolean): Int {
        val base = (cores / 2).coerceIn(1, MAX_THREADS)
        return if (reduced) (base / 2).coerceAtLeast(1) else base
    }

    fun maxNewTokens(reduced: Boolean): Int = if (reduced) MAX_NEW_TOKENS_REDUCED else MAX_NEW_TOKENS

    fun kvMb(nCtx: Int): Long = ceilDiv(nCtx * KV_BYTES_PER_TOKEN_ESTIMATE, MB)

    fun fileMb(bytes: Long): Long = ceilDiv(bytes, MB)

    private const val MB = 1024L * 1024L
    private fun ceilDiv(a: Long, b: Long): Long = (a + b - 1) / b
}

enum class LoadRefusal { LOW_MEMORY_FLAG, NOT_ENOUGH_FREE }

data class LoadDecision(val allowed: Boolean, val freeAfterMb: Long, val refusal: LoadRefusal?)

/** The decisions of SPEC.md section 7 as pure functions. The Android side only feeds them numbers. */
object MemoryGuard {
    /**
     * Loading is allowed when availMem minus (file + KV cache + overhead) is at least MIN_FREE_AFTER_LOAD_MB
     * and the system does not report low memory.
     */
    fun canLoad(availMemMb: Long, lowMemory: Boolean, fileBytes: Long, nCtx: Int): LoadDecision {
        val need = MemoryPolicy.fileMb(fileBytes) + MemoryPolicy.kvMb(nCtx) + MemoryPolicy.OVERHEAD_MB
        val freeAfter = availMemMb - need
        return when {
            lowMemory -> LoadDecision(false, freeAfter, LoadRefusal.LOW_MEMORY_FLAG)
            freeAfter < MemoryPolicy.MIN_FREE_AFTER_LOAD_MB -> LoadDecision(false, freeAfter, LoadRefusal.NOT_ENOUGH_FREE)
            else -> LoadDecision(true, freeAfter, null)
        }
    }

    /** True when generation must stop and the model must be unloaded. */
    fun shouldAbortGeneration(availMemMb: Long): Boolean = availMemMb < MemoryPolicy.CRITICAL_FREE_MB

    fun shouldUnloadOnTrim(level: Int): Boolean = level >= MemoryPolicy.TRIM_UNLOAD_LEVEL
}
