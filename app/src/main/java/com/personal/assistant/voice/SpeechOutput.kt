package com.personal.assistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.personal.assistant.data.SettingsStore
import java.util.Locale

enum class SpeakResult { SPOKEN, VOICE_MISSING, NOT_READY }

/** Text to speech. The voice follows the language of the reply, not the device language. */
class SpeechOutput(context: Context, private val onReady: () -> Unit = {}) {
    @Volatile private var ready = false
    private var tts: TextToSpeech? = null
    private val settings = SettingsStore(context)

    /** Called (not on the main thread) when the last started reading ends or is stopped. */
    @Volatile var onFinished: () -> Unit = {}
    /** Only when a reading ran to its end, not when it was stopped. */
    @Volatile var onCompleted: () -> Unit = {}
    @Volatile private var lastPiece = ""
    private var readings = 0

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) onReady()
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                ended(utteranceId)
                if (utteranceId == lastPiece) android.os.Handler(android.os.Looper.getMainLooper()).post { onCompleted() }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = ended(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = ended(utteranceId)
        })
    }

    private fun ended(utteranceId: String?) {
        if (utteranceId == lastPiece) onFinished()
    }

    /** The installed voices of [language] that work on the phone itself, so no text leaves it. */
    fun voices(language: String): List<String> = runCatching {
        tts?.voices.orEmpty()
            .filter {
                it.locale.language == language && !it.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
            }
            .map { it.name }.sorted()
    }.getOrDefault(emptyList())

    fun speak(text: String, language: String): SpeakResult {
        val engine = tts
        if (!ready || engine == null) return SpeakResult.NOT_READY
        val locale = if (language == "ar") Locale("ar") else Locale.ENGLISH
        if (engine.isLanguageAvailable(locale) < TextToSpeech.LANG_AVAILABLE) return SpeakResult.VOICE_MISSING
        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) return SpeakResult.VOICE_MISSING
        val wanted = settings.voiceName(language)
        if (wanted.isNotEmpty()) {
            runCatching { engine.voices?.firstOrNull { it.name == wanted }?.let { engine.setVoice(it) } }
        }
        engine.setSpeechRate(settings.speechRate)
        // The engine refuses very long texts, so they are queued in pieces.
        val pieces = text.chunked(TextToSpeech.getMaxSpeechInputLength() - 1)
        val reading = ++readings
        lastPiece = "anvo-$reading-${pieces.lastIndex}"
        pieces.forEachIndexed { i, piece ->
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(piece, mode, null, "anvo-$reading-$i")
        }
        return SpeakResult.SPOKEN
    }

    fun stop() {
        tts?.stop()
        onFinished()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
