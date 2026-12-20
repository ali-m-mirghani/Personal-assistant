package com.personal.assistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

enum class SpeakResult { SPOKEN, VOICE_MISSING, NOT_READY }

/** Text to speech. The voice follows the language of the reply, not the device language. */
class SpeechOutput(context: Context) {
    @Volatile private var ready = false
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
        }
    }

    fun speak(text: String, language: String): SpeakResult {
        val engine = tts
        if (!ready || engine == null) return SpeakResult.NOT_READY
        val locale = if (language == "ar") Locale("ar") else Locale.ENGLISH
        if (engine.isLanguageAvailable(locale) < TextToSpeech.LANG_AVAILABLE) return SpeakResult.VOICE_MISSING
        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) return SpeakResult.VOICE_MISSING
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "anvo-reply")
        return SpeakResult.SPOKEN
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
