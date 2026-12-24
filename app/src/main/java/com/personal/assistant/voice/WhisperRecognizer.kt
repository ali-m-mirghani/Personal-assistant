package com.personal.assistant.voice

import android.os.Handler
import android.os.Looper
import com.personal.assistant.local.LocalModels
import com.personal.assistant.local.ModelSpec
import com.personal.assistant.local.WhisperBridge
import com.personal.assistant.local.WhisperCatalog
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors

/** Offline speech to text with whisper.cpp. Call every method on the main thread. */
class WhisperRecognizer(private val models: LocalModels) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "anvo-whisper") }

    /** Grows with every start and cancel; a job whose number is old delivers nothing. */
    @Volatile private var session = 0
    private var capture: AudioCapture? = null
    private var listener: SpeechListener? = null
    @Volatile private var transcribing = false

    val active: Boolean get() = listener != null

    fun start(spec: ModelSpec, language: String, fast: Boolean, listener: SpeechListener, hold: Boolean = false) {
        cancel()
        val mine = ++session
        val audio = AudioCapture(endOnSilence = !hold)
        capture = audio
        this.listener = listener
        worker.execute { run(mine, spec, language, fast, audio, listener) }
    }

    /** While recording: transcribe what was heard. While transcribing: give up. */
    fun stop() {
        val current = listener ?: return
        if (transcribing) {
            cancel()
            current.onCancelled()
        } else {
            capture?.stop()
        }
    }

    fun cancel() {
        session++
        capture?.stop()
        capture = null
        listener = null
        if (transcribing) WhisperBridge.nativeCancel()
    }

    private fun run(mine: Int, spec: ModelSpec, language: String, fast: Boolean, audio: AudioCapture, out: SpeechListener) {
        fun deliver(action: () -> Unit) {
            main.post {
                if (mine == session) {
                    capture = null
                    listener = null
                    action()
                }
            }
        }
        try {
            if (mine != session) return
            val pcm = audio.record()
            if (mine != session) return
            if (pcm == null) return deliver { out.onError(SpeechError.NO_SPEECH) }
            transcribing = true
            main.post { if (mine == session) out.onProcessing() }
            // The language model is freed first and cannot reload until transcription ends.
            val result: String? = runBlocking {
                models.engine.withModelUnloaded {
                    val mem = models.probe.snapshot()
                    if (!WhisperCatalog.fits(spec, mem.availMb, mem.lowMemory)) return@withModelUnloaded null
                    WhisperBridge.nativeReset()
                    if (mine != session) return@withModelUnloaded ""
                    val threads = (models.probe.cores() / 2).coerceIn(1, 4)
                    WhisperBridge.nativeTranscribe(
                        models.manager.fileFor(spec).absolutePath.toByteArray(), pcm, language.toByteArray(), threads, fast,
                    )?.toString(Charsets.UTF_8).orEmpty()
                }
            }
            if (result == null) return deliver { out.onError(SpeechError.LOW_MEMORY) }
            val text = clean(result)
            deliver { if (text.isEmpty()) out.onError(SpeechError.NO_SPEECH) else out.onFinal(text) }
        } catch (e: SecurityException) {
            deliver { out.onError(SpeechError.PERMISSION) }
        } catch (t: Throwable) { // includes OutOfMemoryError: speech must never crash the app
            deliver { out.onError(SpeechError.GENERIC) }
        } finally {
            transcribing = false
        }
    }

    companion object {
        private val ANNOTATION = Regex("""\[[^\]]*]|\([^)]*\)""")

        /** Drops whisper's sound annotations such as [BLANK_AUDIO] or (music). */
        fun clean(text: String): String = text.replace(ANNOTATION, " ").replace(Regex("\\s+"), " ").trim()
    }
}
