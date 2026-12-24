package com.personal.assistant.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.sqrt

/** Records 16 kHz mono from the microphone until silence, [stop] or 30 seconds. Audio stays in memory only. */
class AudioCapture(private val endOnSilence: Boolean = true) {
    @Volatile private var stopped = false

    fun stop() {
        stopped = true
    }

    /** Blocks the calling thread. Returns null when nothing worth transcribing was heard. */
    @SuppressLint("MissingPermission") // the chat screen asks for RECORD_AUDIO before listening
    fun record(): FloatArray? {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(min > 0) { "16 kHz recording is not supported" }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME * 4),
        )
        try {
            check(recorder.state == AudioRecord.STATE_INITIALIZED) { "the microphone cannot be opened" }
            recorder.startRecording()
            // While the button is held only the 30 second limit ends the recording.
            val detector = if (endOnSilence) SilenceDetector()
            else SilenceDetector(endSilenceFrames = Int.MAX_VALUE, noSpeechFrames = Int.MAX_VALUE)
            val frame = ShortArray(FRAME)
            var all = FloatArray(RATE * 5)
            var size = 0
            var done = false
            while (!done && !stopped) {
                var got = 0
                while (got < FRAME && !stopped) {
                    val n = recorder.read(frame, got, FRAME - got)
                    check(n >= 0) { "microphone error $n" }
                    got += n
                }
                if (size + got > all.size) all = all.copyOf(all.size * 2)
                var sum = 0.0
                for (i in 0 until got) {
                    val v = frame[i] / 32768f
                    all[size++] = v
                    sum += v * v
                }
                if (got == FRAME) done = detector.add(sqrt(sum / got).toFloat())
            }
            return if (detector.worthTranscribing) all.copyOf(size) else null
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
    }

    private companion object {
        const val RATE = 16_000
        const val FRAME = RATE / 10
    }
}
