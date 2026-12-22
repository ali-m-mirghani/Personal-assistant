package com.personal.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

enum class SpeechError { RECOGNIZER_MISSING, LANGUAGE_UNAVAILABLE, NO_SPEECH, PERMISSION, GENERIC }

interface SpeechListener {
    fun onPartial(text: String)
    fun onFinal(text: String)
    fun onError(error: SpeechError)
    /** Called when only a recognizer that may use the network is available. */
    fun onNotLocal()
}

/** Speech to text. Prefers the on-device recognizer. Call every method on the main thread. */
class SpeechInput(context: Context) {
    private val app = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var cancelled = false

    fun start(language: String, listener: SpeechListener) {
        try {
            startRecognizer(language, listener)
        } catch (e: RuntimeException) { // some vendors' recognizers throw instead of reporting an error
            release()
            listener.onError(SpeechError.GENERIC)
        }
    }

    private fun startRecognizer(language: String, listener: SpeechListener) {
        cancel()
        cancelled = false
        val r: SpeechRecognizer
        if (Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(app)) {
            r = SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
        } else if (SpeechRecognizer.isRecognitionAvailable(app)) {
            listener.onNotLocal()
            r = SpeechRecognizer.createSpeechRecognizer(app)
        } else {
            listener.onError(SpeechError.RECOGNIZER_MISSING)
            return
        }

        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                if (cancelled) return
                val text = first(partialResults)
                if (text.isNotEmpty()) listener.onPartial(text)
            }

            override fun onResults(results: Bundle?) {
                if (cancelled) return
                val text = first(results)
                release()
                if (text.isEmpty()) listener.onError(SpeechError.NO_SPEECH) else listener.onFinal(text)
            }

            override fun onError(error: Int) {
                if (cancelled) return
                release()
                listener.onError(map(error))
            }
        })
        recognizer = r
        r.startListening(buildIntent(language))
    }

    /** Ends listening and delivers what was heard so far. */
    fun stop() {
        recognizer?.stopListening()
    }

    /** Drops the session without a result. */
    fun cancel() {
        cancelled = true
        release()
    }

    fun destroy() = cancel()

    private fun release() {
        val r = recognizer ?: return
        recognizer = null
        try {
            r.cancel()
            r.destroy()
        } catch (e: Exception) {
            // Nothing to recover: the session is being dropped anyway.
        }
    }

    private fun first(b: Bundle?): String =
        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()

    private fun map(code: Int): SpeechError = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechError.NO_SPEECH
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechError.PERMISSION
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> SpeechError.LANGUAGE_UNAVAILABLE
        else -> SpeechError.GENERIC
    }

    private fun buildIntent(language: String): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (language == "ar") "ar" else "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
        }
}
