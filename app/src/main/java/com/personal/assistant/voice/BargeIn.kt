package com.personal.assistant.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Idea 102, experimental: true once a voice is heard over the spoken reply. Nothing is kept. */
object BargeIn {
    private const val RATE = 16000

    @SuppressLint("MissingPermission")
    suspend fun heard(): Boolean = withContext(Dispatchers.IO) {
        // Without echo cancelling the reply would interrupt itself.
        if (!AcousticEchoCanceler.isAvailable()) return@withContext false
        val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 3200)
        var record: AudioRecord? = null
        var echo: AcousticEchoCanceler? = null
        try {
            record = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
            echo = AcousticEchoCanceler.create(record.audioSessionId)
            if (echo == null || record.state != AudioRecord.STATE_INITIALIZED) return@withContext false
            echo.enabled = true
            record.startRecording()
            val frame = ShortArray(1600)
            val gate = BargeGate()
            while (coroutineContext.isActive) {
                val n = record.read(frame, 0, frame.size)
                if (n <= 0) break
                var sum = 0.0
                for (i in 0 until n) sum += frame[i].toDouble() * frame[i]
                if (gate.feed(sqrt(sum / n))) return@withContext true
            }
            false
        } catch (e: RuntimeException) {
            false
        } finally {
            echo?.release()
            record?.release()
        }
    }
}
