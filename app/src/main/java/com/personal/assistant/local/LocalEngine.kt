package com.personal.assistant.local

import com.personal.assistant.ai.ModelIssue
import com.personal.assistant.ai.PartialReply
import com.personal.assistant.ai.RunawayReply
import com.personal.assistant.data.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/** What the diagnostics screen shows: the numbers the user records in HANDOFF.md after the phone test. */
data class EngineReport(
    val tier: Tier? = null,
    val modelName: String = "",
    val loaded: Boolean = false,
    val loadMs: Double = 0.0,
    val freeBeforeLoadMb: Long = -1,
    val freeAfterLoadMb: Long = -1,
    val freeAfterUnloadMb: Long = -1,
    val promptTokens: Int = 0,
    val promptMs: Double = 0.0,
    val generatedTokens: Int = 0,
    val tokensPerSecond: Double = 0.0,
    val lastIssue: ModelIssue? = null,
    val lastError: String = "",
    val generations: Int = 0,
)

/**
 * The real [TextEngine]: llama.cpp behind the memory rules of SPEC.md section 7.
 *
 * - The model is loaded on first use (never at app start) only if [MemoryGuard] allows it, on one dedicated thread.
 * - During generation free memory is checked every few pieces; below the critical level the generation is
 *   cancelled and the model unloaded at once.
 * - After each answer an idle timer unloads the model (15 s on S, 10 min on M and L).
 * - [unload] is called when the app is trimmed (see MainActivity.onTrimMemory).
 * - If the chosen tier does not fit in memory, a smaller downloaded model is used instead.
 * Every failure becomes a [ModelIssue]; nothing here throws to the caller except coroutine cancellation.
 */
class LocalEngine(
    private val settings: SettingsStore,
    private val catalog: ModelCatalog,
    private val manager: LocalModelManager,
    private val probe: MemoryProbe,
) : TextEngine {
    private class Loaded(val spec: ModelSpec, val llama: NativeLlama)

    /** Carries a [ModelIssue] out of the load path. */
    private class Blocked(val issue: ModelIssue, message: String) : Exception(message)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "anvo-llama") }.asCoroutineDispatcher()
    private val lock = Mutex()

    @Volatile private var loaded: Loaded? = null
    private var crashMarker: CrashMarker? = null

    @Synchronized
    private fun marker(spec: ModelSpec): CrashMarker =
        crashMarker ?: CrashMarker(File(manager.dir, "engine.running")).also { crashMarker = it }
    private var idleJob: Job? = null

    private val _report = MutableStateFlow(EngineReport())
    val report: StateFlow<EngineReport> = _report.asStateFlow()

    fun effectiveTier(): Tier = MemoryPolicy.effectiveTier(settings.memoryTier, probe.detectedTier())

    // ------------------------------------------------------------------ TextEngine

    override fun resolve(): Resolution {
        if (!settings.modelEnabled) return Resolution.Unavailable(ModelIssue.DISABLED)
        NativeLlama.availability()?.let { return Resolution.Unavailable(ModelIssue.CPU_UNSUPPORTED) }

        val tier = effectiveTier()
        // The chosen tier first, then smaller ones that have a downloaded file (S has no model).
        val candidates = Tier.entries.filter { it.ordinal <= tier.ordinal }.reversed()
            .mapNotNull { t -> catalog.specFor(t) }
        if (candidates.isEmpty()) return Resolution.Unavailable(ModelIssue.TIER_NO_MODEL)
        val present = candidates.filter { manager.hasFile(it) }
        if (present.isEmpty()) return Resolution.Unavailable(ModelIssue.NOT_DOWNLOADED)

        if (marker(present.first()).consumeCrash()) {
            // Why the system ended the process, for the diagnostics screen: a kill for memory is not the only one.
            note(ModelIssue.CRASHED, probe.lastExit())
            return Resolution.Unavailable(ModelIssue.CRASHED)
        }

        val mem = probe.snapshot()
        val fits = present.firstOrNull { MemoryGuard.canLoad(mem.availMb, mem.lowMemory, it.sizeBytes, it.nCtx).allowed }
            // the model that is already loaded costs no new memory
            ?: present.firstOrNull { loaded?.spec?.file == it.file }
        if (fits != null) return Resolution.Ready(fits)
        val smallest = present.last()
        val d = MemoryGuard.canLoad(mem.availMb, mem.lowMemory, smallest.sizeBytes, smallest.nCtx)
        note(
            ModelIssue.LOW_MEMORY, "not loaded (${smallest.name}): free ${mem.availMb} MB, needs " +
                "${mem.availMb - d.freeAfterMb + MemoryPolicy.MIN_FREE_AFTER_LOAD_MB} MB, system low memory=${mem.lowMemory}"
        )
        return Resolution.Unavailable(ModelIssue.LOW_MEMORY)
    }

    override fun maxNewTokens(): Int = MemoryPolicy.maxNewTokens(probe.reducedMode())

    override suspend fun generate(spec: ModelSpec, job: EngineJob): EngineOutcome = coroutineScope {
        lock.withLock {
            idleJob?.cancel()
            val work = async(dispatcher) { generateBlocking(spec, job) { isActive } }
            try {
                work.await()
            } catch (e: CancellationException) {
                loaded?.llama?.cancel() // the native call cannot be interrupted any other way
                throw e
            }
        }
    }

    val generating: Boolean get() = lock.isLocked

    /** What [warmUp] reads after loading, so that the first message finds it already read. */
    @Volatile var primer: ((ModelSpec) -> EngineJob)? = null

    /** Loads the model and reads [primer] before the first message. Silent if it cannot. */
    fun warmUp() {
        scope.launch {
            // A leftover marker means the last load or reply was killed: leave it for the next request to report.
            if (File(manager.dir, "engine.running").exists()) return@launch
            lock.withLock {
                val spec = (resolve() as? Resolution.Ready)?.spec ?: return@withLock
                withContext(dispatcher) {
                    try {
                        marker(spec).guard { prime(spec, ensureLoaded(spec)) }
                        scheduleIdleUnload(spec.tier)
                    } catch (e: Exception) {
                        Trace.log("warm up failed: ${e.message}")
                    } catch (e: OutOfMemoryError) {
                        unloadLocked()
                        Trace.log("warm up failed: out of memory")
                    }
                }
            }
        }
    }

    private fun prime(spec: ModelSpec, llama: NativeLlama) {
        val job = primer?.invoke(spec) ?: return
        val threads = MemoryPolicy.threads(spec.tier, probe.cores(), probe.reducedMode())
        val s = llama.generate(job.messages, job.assistantPrefix, null, job.maxTokens, threads).stats
        Trace.log("primed: ${s.stop}, ${s.promptTokens}/${s.promptTotal} tokens, ${s.promptMs.toLong()} ms")
    }

    /** Diagnostics: reads the same short prompt with several thread counts. Results go to the debug log. */
    suspend fun speedTest(spec: ModelSpec) = lock.withLock {
        idleJob?.cancel()
        val work = scope.async(dispatcher) { speedTestBlocking(spec) }
        try {
            work.await()
        } catch (e: CancellationException) {
            work.cancel()
            loaded?.llama?.cancel()
            throw e
        }
    }

    private suspend fun CoroutineScope.speedRun(llama: NativeLlama, threads: Int) {
        val prompt = listOf("user" to "Reply with one word. The quick brown fox jumps over the lazy dog near the river.")
        val watchdog = scope.launch {
            delay(60_000L)
            llama.cancel()
        }
        try {
            val s = llama.generate(prompt, maxTokens = 1, threads = threads).stats
            val speed = if (s.promptMs > 0) s.promptTokens * 1000.0 / s.promptMs else 0.0
            Trace.log(
                "speed: $threads threads, read ${s.promptTokens}/${s.promptTotal} tokens in ${s.promptMs.toLong()} ms, " +
                    String.format(java.util.Locale.US, "%.1f tokens/s", speed)
            )
        } finally {
            watchdog.cancel()
        }
    }

    private suspend fun CoroutineScope.speedTestBlocking(spec: ModelSpec) {
        try {
            Trace.log("speed test: ${spec.name}, file ${manager.fileFor(spec).path}, ${cpuSummary()}")
            val llama = marker(spec).guard { ensureLoaded(spec) }
            for (threads in listOf(1, 2, 4, 6).filter { it <= probe.cores() }) {
                if (!isActive) return
                speedRun(llama, threads)
            }
            Trace.log("speed test finished")
        } catch (e: Exception) {
            Trace.log("speed test failed: ${e.message}")
        } finally {
            scheduleIdleUnload(spec.tier)
        }
    }

    /** Which cores Android lets the app use now, and how fast each core can go. */
    private fun cpuSummary(): String {
        val allowed = runCatching {
            File("/proc/self/status").readLines().first { it.startsWith("Cpus_allowed_list") }.substringAfter(':').trim()
        }.getOrDefault("?")
        val mhz = (0 until probe.cores()).joinToString(",") { n ->
            runCatching {
                (File("/sys/devices/system/cpu/cpu$n/cpufreq/cpuinfo_max_freq").readText().trim().toLong() / 1000).toString()
            }.getOrDefault("?")
        }
        return "allowed cpus $allowed, max MHz $mhz, reduced=${probe.reducedMode()}"
    }

    /** Unloads the model now (app trimmed, model deleted, user asked). A running generation is cancelled first. */
    fun unload() {
        loaded?.llama?.cancel()
        scope.launch {
            lock.withLock {
                idleJob?.cancel()
                unloadLocked()
            }
        }
    }

    /** Same, but returns only when the model is gone (used before deleting the file). */
    suspend fun unloadAndWait() {
        loaded?.llama?.cancel()
        lock.withLock {
            idleJob?.cancel()
            unloadLocked()
        }
    }

    /** Frees the model (after a running answer finishes) and keeps it unloaded while [block] runs. */
    suspend fun <T> withModelUnloaded(block: suspend () -> T): T = lock.withLock {
        idleJob?.cancel()
        unloadLocked()
        block()
    }

    // ------------------------------------------------------------------ on the engine thread

    private fun generateBlocking(spec: ModelSpec, job: EngineJob, wanted: () -> Boolean): EngineOutcome {
        val tier = spec.tier
        try {
            Trace.log(
                "request: ${spec.name}, ${job.messages.size} messages, free ${probe.availMb()} MB, " +
                    "file ${manager.fileFor(spec).path}"
            )
            val llama = marker(spec).guard { ensureLoaded(spec) }
            val reduced = probe.reducedMode()
            val threads = MemoryPolicy.threads(tier, probe.cores(), reduced)
            Trace.log("threads $threads of ${probe.cores()} cores, reduced=$reduced, max new ${job.maxTokens}")
            var pieces = 0
            var memoryAbort = false
            val written = java.io.ByteArrayOutputStream()
            val expired = java.util.concurrent.atomic.AtomicBoolean()
            val sink = TokenSink { piece ->
                if (!wanted()) return@TokenSink false // stopped by the user
                if (piece.isEmpty()) { // still reading the prompt
                    llama.lastStats()?.let {
                        Trace.log("read ${it.promptTokens}/${it.promptTotal} tokens, ${it.promptMs.toLong()} ms")
                    }
                    if (job.onPartial != null) llama.lastStats()?.let {
                        ReadingProgress.state.value =
                            ReadingProgress.At(it.promptTokens, it.promptTotal, (it.promptMs / 1000).toInt())
                    }
                    return@TokenSink true
                }
                written.write(piece)
                Trace.log("wrote: " + String(piece, Charsets.UTF_8))
                job.onPartial?.invoke(written.toString("UTF-8"))
                pieces++
                // A reply that only repeats itself is ended here, not at the length limit.
                if (pieces % MemoryPolicy.MEMORY_CHECK_EVERY_PIECES == 0 &&
                    RunawayReply.repeated(written.toString("UTF-8")) > 0
                ) return@TokenSink false
                if (pieces % MemoryPolicy.MEMORY_CHECK_EVERY_PIECES == 0 &&
                    MemoryGuard.shouldAbortGeneration(probe.availMb())
                ) {
                    memoryAbort = true
                    false
                } else true
            }
            // Stopped while the model was loading: llama.cancel() had nothing to cancel then.
            if (!wanted()) return EngineOutcome.Failed("cancelled")
            val watchdog = scope.launch {
                delay(MemoryPolicy.GENERATION_LIMIT_SECONDS * 1_000L)
                expired.set(true)
                Trace.log("time limit of ${MemoryPolicy.GENERATION_LIMIT_SECONDS} s reached, cancelling")
                llama.cancel()
            }
            Trace.log("generate: starting, ${job.messages.sumOf { it.second.length }} characters")
            val result = try {
                marker(spec).guard {
                    llama.generate(
                        job.messages, job.assistantPrefix, job.grammar,
                        job.maxTokens.coerceAtMost(MemoryPolicy.MAX_NEW_TOKENS), threads, sink,
                    )
                }
            } finally {
                watchdog.cancel()
                ReadingProgress.state.value = null
            }
            result.stats.let {
                Trace.log(
                    "generate: ended ${it.stop}, read ${it.promptTokens}/${it.promptTotal} in ${it.promptMs.toLong()} ms, " +
                        "wrote ${it.generatedTokens} in ${it.generatedMs.toLong()} ms"
                )
            }
            if (memoryAbort) {
                unloadLocked()
                note(ModelIssue.LOW_MEMORY, "free memory fell below ${MemoryPolicy.CRITICAL_FREE_MB} MB during generation")
                return EngineOutcome.Unavailable(ModelIssue.LOW_MEMORY)
            }
            // Ended by the time limit or by the system asking for memory, with nothing to show: asking the model
            // again at once, as for a bad answer, would only repeat the same work.
            if (result.stats.stop == StopReason.CANCELLED && wanted() && PartialReply.of(result.text).isNullOrBlank()) {
                if (!expired.get()) {
                    note(
                        ModelIssue.LOW_MEMORY, "cancelled by the app or system before any text, free ${probe.availMb()} MB, " +
                            "read ${result.stats.promptTokens}/${result.stats.promptTotal} tokens"
                    )
                    return EngineOutcome.Unavailable(ModelIssue.LOW_MEMORY)
                }
                val at = result.stats
                note(
                    null, "no answer within ${MemoryPolicy.GENERATION_LIMIT_SECONDS} s: read ${at.promptTokens} of " +
                        "${at.promptTotal} prompt tokens in ${(at.promptMs / 1000).toInt()} s, wrote ${at.generatedTokens}, " +
                        "$threads threads, ${spec.name}"
                )
                return EngineOutcome.Failed("timeout")
            }
            val s = result.stats
            _report.value = _report.value.copy(
                promptTokens = s.promptTokens, promptMs = s.promptMs, generatedTokens = s.generatedTokens,
                tokensPerSecond = s.tokensPerSecond, lastIssue = null, lastError = "",
                generations = _report.value.generations + 1,
            )
            scheduleIdleUnload(tier)
            return EngineOutcome.Text(result.text, s)
        } catch (b: Blocked) {
            note(b.issue, b.message ?: "")
            return EngineOutcome.Unavailable(b.issue)
        } catch (e: NativeLlamaException) {
            if (e.kind == NativeFailure.OUT_OF_MEMORY) {
                unloadLocked()
                note(ModelIssue.LOW_MEMORY, e.message ?: "")
                return EngineOutcome.Unavailable(ModelIssue.LOW_MEMORY)
            }
            note(null, "${e.kind}: ${e.message}")
            return EngineOutcome.Failed(e.message ?: e.kind.name)
        } catch (e: OutOfMemoryError) {
            unloadLocked()
            note(ModelIssue.LOW_MEMORY, "out of memory")
            return EngineOutcome.Unavailable(ModelIssue.LOW_MEMORY)
        } catch (e: Exception) {
            note(null, e.message ?: e.javaClass.simpleName)
            return EngineOutcome.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun ensureLoaded(spec: ModelSpec): NativeLlama {
        loaded?.let {
            if (it.spec.file == spec.file) return it.llama
            unloadLocked() // a different model was asked for
        }
        val file = manager.fileFor(spec)
        if (!ModelFiles.isVerified(file, spec, manager.dir)) {
            Trace.log("checking the file (SHA-256)")
            when (ModelFiles.verify(file, spec, manager.dir) { false }) {
                FileCheck.OK -> Unit
                FileCheck.MISSING -> throw Blocked(ModelIssue.NOT_DOWNLOADED, "model file is missing")
                else -> {
                    ModelFiles.deleteWithMarker(file, manager.dir) // a file that fails the check is never loaded, and is removed
                    throw Blocked(ModelIssue.MODEL_CORRUPT, "SHA-256 or size does not match")
                }
            }
        }
        val mem = probe.snapshot()
        val decision = MemoryGuard.canLoad(mem.availMb, mem.lowMemory, spec.sizeBytes, spec.nCtx)
        if (!decision.allowed) {
            throw Blocked(ModelIssue.LOW_MEMORY, "refused: ${decision.refusal}, free after load would be ${decision.freeAfterMb} MB")
        }
        val reduced = probe.reducedMode()
        val threads = MemoryPolicy.threads(spec.tier, probe.cores(), reduced)
        Trace.log("loading the model, context ${spec.nCtx}, $threads threads")
        val t0 = System.nanoTime()
        val llama = try {
            NativeLlama.load(file.absolutePath, spec.nCtx, threads)
        } catch (e: NativeLlamaException) {
            throw when (e.kind) {
                NativeFailure.CPU_UNSUPPORTED, NativeFailure.UNAVAILABLE -> Blocked(ModelIssue.CPU_UNSUPPORTED, e.message ?: "")
                NativeFailure.OUT_OF_MEMORY -> Blocked(ModelIssue.LOW_MEMORY, e.message ?: "")
                else -> Blocked(ModelIssue.LOAD_FAILED, e.message ?: e.kind.name)
            }
        }
        val loadMs = (System.nanoTime() - t0) / 1e6
        Trace.log("loaded in ${loadMs.toLong()} ms. ${NativeLlama.systemInfo()}")
        loaded = Loaded(spec, llama)
        _report.value = _report.value.copy(
            tier = spec.tier, modelName = spec.name, loaded = true, loadMs = loadMs,
            freeBeforeLoadMb = mem.availMb, freeAfterLoadMb = probe.availMb(), lastIssue = null, lastError = "",
        )
        return llama
    }

    private fun unloadLocked() {
        val l = loaded ?: return
        loaded = null
        try {
            l.llama.close()
        } catch (e: Exception) {
            note(null, "unload: ${e.message}")
        }
        _report.value = _report.value.copy(loaded = false, freeAfterUnloadMb = probe.availMb())
        scope.launch { // the kernel needs a moment to give the pages back; measure again
            delay(1_500)
            if (loaded == null) _report.value = _report.value.copy(freeAfterUnloadMb = probe.availMb())
        }
    }

    private fun scheduleIdleUnload(tier: Tier) {
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(MemoryPolicy.idleUnloadSeconds(tier) * 1_000L)
            lock.withLock { unloadLocked() }
        }
    }

    private fun note(issue: ModelIssue?, error: String) {
        if (issue == ModelIssue.LOW_MEMORY) Trace.reason(error)
        Trace.log("engine: ${issue?.name ?: "-"} $error")
        _report.value = _report.value.copy(lastIssue = issue, lastError = error)
    }
}
