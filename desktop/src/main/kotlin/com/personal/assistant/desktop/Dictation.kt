package com.personal.assistant.desktop

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.TargetDataLine

/** Speech to text on this computer, with whisper.cpp. The recording is deleted once it has been read. */
object Dictation {
    /** What Whisper reads: 16 kHz, 16 bit, one channel. */
    val format = AudioFormat(16_000f, 16, 1, true, false)
    private const val LONGEST = 16_000 * 2 * 120

    class Recording(private val line: TargetDataLine) {
        private val sound = ByteArrayOutputStream()
        @Volatile private var going = true
        private val reader = Thread {
            val part = ByteArray(3200)
            // Two minutes at most: a microphone left on must not fill the memory.
            while (going && sound.size() < LONGEST) {
                val n = line.read(part, 0, part.size)
                if (n > 0) sound.write(part, 0, n)
            }
        }.apply { isDaemon = true; start() }

        fun stop(): ByteArray {
            going = false
            line.stop()
            reader.join(2000)
            line.close()
            return sound.toByteArray()
        }
    }

    /** Throws when there is no microphone or Windows does not allow it. */
    fun record(): Recording {
        val line = AudioSystem.getTargetDataLine(format)
        line.open(format)
        line.start()
        return Recording(line)
    }

    fun writeWav(sound: ByteArray, to: File) {
        val frames = (sound.size / format.frameSize).toLong()
        AudioInputStream(sound.inputStream(), format, frames).use { AudioSystem.write(it, AudioFileFormat.Type.WAVE, to) }
    }

    /** Without the marks Whisper puts for silence and noises, such as [BLANK_AUDIO]. */
    fun clean(output: String) = output.replace(Regex("\\[[^\\]\\n]*]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Blocks. The words in [sound]; throws with the reason when the engine fails. */
    fun transcribe(engine: File, model: File, sound: ByteArray, work: File): String {
        work.mkdirs()
        val wav = File(work, "dictation.wav")
        val out = File(work, "dictation.txt")
        val log = File(work, "whisper.log")
        try {
            writeWav(sound, wav)
            // A relative name: the user's folder may have letters the engine cannot take in its arguments.
            val process = ProcessBuilder(engine.absolutePath, "-m", model.absolutePath, "-f", wav.name, "-l", "auto", "-nt", "-np")
                .directory(work).redirectOutput(out).redirectError(log).start()
            if (!process.waitFor(5, TimeUnit.MINUTES)) {
                process.destroyForcibly()
                error("timed out")
            }
            if (process.exitValue() != 0) error(log.readText().takeLast(300))
            return clean(out.readText(Charsets.UTF_8))
        } finally {
            wav.delete()
            out.delete()
        }
    }
}
