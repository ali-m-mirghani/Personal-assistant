package com.personal.assistant.local

import android.os.Build
import com.personal.assistant.BuildConfig

/** Receives generated text as it is produced. Return false to stop generation. Bytes are complete UTF-8. */
fun interface TokenSink {
    fun onPiece(bytes: ByteArray): Boolean
}

enum class NativeFailure { UNAVAILABLE, CPU_UNSUPPORTED, LOAD_FAILED, OUT_OF_MEMORY, BAD_INPUT, GENERATE_FAILED }

/** Every native error reaches Kotlin as this exception; nothing from C++ is allowed to crash the app. */
class NativeLlamaException(val kind: NativeFailure, message: String, cause: Throwable? = null) : Exception(message, cause)

enum class StopReason { END_OF_TEXT, MAX_TOKENS, CANCELLED, SINK_STOPPED }

data class GenerationStats(
    val promptTokens: Int,
    val promptMs: Double,
    val generatedTokens: Int,
    val generatedMs: Double,
    val loadMs: Double,
    val stop: StopReason,
    val promptTotal: Int = 0,
) {
    val tokensPerSecond: Double get() = if (generatedMs > 0) generatedTokens * 1000.0 / generatedMs else 0.0
}

data class GenerationResult(val text: String, val stats: GenerationStats)

/** JNI entry points (see app/src/main/cpp/llama_jni.cpp). Use [NativeLlama], not this object. */
object NativeBridge {
    external fun nativeLoad(path: ByteArray, nCtx: Int, nThreads: Int): Long
    external fun nativeGenerate(
        handle: Long, roles: Array<ByteArray>, contents: Array<ByteArray>, assistantPrefix: ByteArray,
        grammar: ByteArray, maxTokens: Int, nThreads: Int, sink: TokenSink?,
    ): ByteArray?
    external fun nativeCancel(handle: Long)
    external fun nativeUnload(handle: Long)
    external fun nativeStats(handle: Long): DoubleArray?
    external fun nativeSystemInfo(): ByteArray?
}

/**
 * A loaded GGUF model. Calls are serialized; [cancel] may be called from any thread; [close] unloads.
 * The native code is CPU-only llama.cpp (arm64-v8a); on any other device [availability] explains why.
 */
class NativeLlama private constructor(private var handle: Long, val contextSize: Int) : AutoCloseable {
    private val handleLock = Any()
    private val runLock = Any()

    fun generate(
        messages: List<Pair<String, String>>,
        assistantPrefix: String = "",
        grammar: String? = null,
        maxTokens: Int = 256,
        threads: Int = defaultThreads(),
        sink: TokenSink? = null,
    ): GenerationResult {
        require(messages.isNotEmpty()) { "messages must not be empty" }
        return synchronized(runLock) {
            val h = synchronized(handleLock) { handle }
            if (h == 0L) throw NativeLlamaException(NativeFailure.UNAVAILABLE, "model is not loaded")
            try {
                val bytes = NativeBridge.nativeGenerate(
                    h,
                    Array(messages.size) { messages[it].first.toByteArray(Charsets.UTF_8) },
                    Array(messages.size) { messages[it].second.toByteArray(Charsets.UTF_8) },
                    assistantPrefix.toByteArray(Charsets.UTF_8),
                    (grammar ?: "").toByteArray(Charsets.UTF_8),
                    maxTokens, threads, sink,
                ) ?: throw NativeLlamaException(NativeFailure.GENERATE_FAILED, "native generation returned nothing")
                GenerationResult(String(bytes, Charsets.UTF_8), readStats(h))
            } catch (e: NativeLlamaException) {
                throw e
            } catch (e: OutOfMemoryError) {
                throw NativeLlamaException(NativeFailure.OUT_OF_MEMORY, "not enough memory to generate", e)
            } catch (e: IllegalArgumentException) {
                throw NativeLlamaException(NativeFailure.BAD_INPUT, e.message ?: "bad input", e)
            } catch (e: RuntimeException) {
                throw NativeLlamaException(NativeFailure.GENERATE_FAILED, e.message ?: "generation failed", e)
            }
        }
    }

    /** Statistics of the most recent [generate]; also the load time. */
    fun lastStats(): GenerationStats? = synchronized(handleLock) { if (handle == 0L) null else readStats(handle) }

    fun cancel() {
        synchronized(handleLock) { if (handle != 0L) NativeBridge.nativeCancel(handle) }
    }

    override fun close() {
        cancel()
        synchronized(runLock) {  // waits for a running generate() to finish after the cancel above
            val h = synchronized(handleLock) { handle.also { handle = 0L } }
            if (h != 0L) NativeBridge.nativeUnload(h)
        }
    }

    private fun readStats(h: Long): GenerationStats {
        val s = NativeBridge.nativeStats(h) ?: DoubleArray(7)
        val stop = StopReason.entries.getOrElse(s[5].toInt()) { StopReason.END_OF_TEXT }
        return GenerationStats(s[0].toInt(), s[1], s[2].toInt(), s[3], s[4], stop, s[6].toInt())
    }

    companion object {
        private val libraryError: Throwable? by lazy {
            try {
                System.loadLibrary("anvo_llama")
                null
            } catch (t: Throwable) {  // UnsatisfiedLinkError is an Error, not an Exception
                t
            }
        }

        /** null when the engine can run on this device, otherwise why not. Cheap; call before [load]. */
        fun availability(): NativeFailure? {
            if (!Build.SUPPORTED_ABIS.contains("arm64-v8a")) return NativeFailure.UNAVAILABLE
            if (BuildConfig.ANVO_REQUIRES_DOTPROD) {
                // Unreadable cpuinfo counts as unsupported: a clear message beats an illegal-instruction crash.
                val info = CpuFeatures.readCpuInfo()
                if (info == null || !CpuFeatures.hasDotProd(info)) return NativeFailure.CPU_UNSUPPORTED
            }
            return if (libraryError != null) NativeFailure.UNAVAILABLE else null
        }

        fun defaultThreads(): Int = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)

        /** CPU features as llama.cpp sees them (diagnostics screen). */
        fun systemInfo(): String =
            if (availability() == null) String(NativeBridge.nativeSystemInfo() ?: ByteArray(0), Charsets.UTF_8) else ""

        fun load(path: String, contextSize: Int, threads: Int = defaultThreads()): NativeLlama {
            availability()?.let { throw NativeLlamaException(it, "native engine unavailable: $it", libraryError) }
            try {
                val h = NativeBridge.nativeLoad(path.toByteArray(Charsets.UTF_8), contextSize, threads)
                if (h == 0L) throw NativeLlamaException(NativeFailure.LOAD_FAILED, "model did not load")
                return NativeLlama(h, contextSize)
            } catch (e: NativeLlamaException) {
                throw e
            } catch (e: OutOfMemoryError) {
                throw NativeLlamaException(NativeFailure.OUT_OF_MEMORY, "not enough memory to load the model", e)
            } catch (e: IllegalArgumentException) {
                throw NativeLlamaException(NativeFailure.BAD_INPUT, e.message ?: "bad parameters", e)
            } catch (e: RuntimeException) {
                throw NativeLlamaException(NativeFailure.LOAD_FAILED, e.message ?: "load failed", e)
            }
        }
    }
}
