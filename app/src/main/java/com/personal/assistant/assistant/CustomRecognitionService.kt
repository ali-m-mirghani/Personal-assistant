package com.personal.assistant.assistant

import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Android expects every voice interaction service to name a recognition service. Anvo recognizes
 * speech through the system's own recognizer (SpeechInput), so this one only reports that it
 * cannot listen. It declares no intent filter, so it never appears in the list of recognizers.
 */
class CustomRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        try {
            listener?.error(SpeechRecognizer.ERROR_CLIENT)
        } catch (e: Exception) {
            // The caller is gone; nothing to report.
        }
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) = Unit
}
