package com.personal.assistant.voice

/** Decides when a recording is over, from the loudness of successive 100 ms frames. Pure Kotlin. */
class SilenceDetector(
    private val endSilenceFrames: Int = 15,
    private val noSpeechFrames: Int = 60,
    private val maxFrames: Int = 300,
) {
    private var frames = 0
    private var quiet = 0
    private var floor = 1f

    var heardSpeech = false
        private set
    var peak = 0f
        private set

    /** Feeds the RMS (0..1) of one frame; true means stop recording. */
    fun add(rms: Float): Boolean {
        frames++
        floor = minOf(floor, rms)
        peak = maxOf(peak, rms)
        val threshold = (floor * 3f).coerceIn(0.01f, 0.03f)
        if (rms > threshold) {
            heardSpeech = true
            quiet = 0
        } else {
            quiet++
        }
        return frames >= maxFrames ||
            (heardSpeech && quiet >= endSilenceFrames) ||
            (!heardSpeech && frames >= noSpeechFrames)
    }

    /** False for a silent recording: whisper invents sentences from silence, so it is not run then. */
    val worthTranscribing: Boolean get() = heardSpeech || peak > 0.02f
}
