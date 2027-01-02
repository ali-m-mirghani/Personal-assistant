package com.personal.assistant.desktop

import java.util.Base64

/**
 * Reads an answer aloud with the voices Windows already has, offline. The text goes in through the program's
 * input and never into its command line, so nothing written in it can run.
 */
object Speech {
    private const val NO_VOICE = 3
    private const val MAX = 2000

    val available = System.getProperty("os.name").orEmpty().startsWith("Windows")

    private var running: Process? = null

    private val SCRIPT = """
        ${'$'}ErrorActionPreference = 'Stop'
        Add-Type -AssemblyName System.Speech
        ${'$'}reader = New-Object System.IO.StreamReader([Console]::OpenStandardInput(), [Text.Encoding]::UTF8)
        ${'$'}text = ${'$'}reader.ReadToEnd()
        ${'$'}speaker = New-Object System.Speech.Synthesis.SpeechSynthesizer
        ${'$'}voice = ${'$'}speaker.GetInstalledVoices() |
            Where-Object { ${'$'}_.Enabled -and ${'$'}_.VoiceInfo.Culture.TwoLetterISOLanguageName -eq ${'$'}env:ANVO_LANG } |
            Select-Object -First 1
        if (${'$'}voice) { ${'$'}speaker.SelectVoice(${'$'}voice.VoiceInfo.Name) } elseif (${'$'}env:ANVO_LANG -eq 'ar') { exit $NO_VOICE }
        ${'$'}speaker.Speak(${'$'}text)
    """.trimIndent()

    /** "ar" when most of the letters are Arabic: the voice follows the answer, not the window. */
    fun language(text: String): String {
        val arabic = text.count { it in '\u0621'..'\u064A' }
        return if (arabic > text.count { it in 'a'..'z' || it in 'A'..'Z' }) "ar" else "en"
    }

    /** An answer as it is read out: without code blocks and the marks that only format it. */
    fun plain(text: String): String = text
        .replace(Regex("(?s)```.*?(```|$)"), " ")
        .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1")
        .replace(Regex("(?m)^\\s*(#{1,6}|[-*>•])\\s+"), "")
        .replace("**", "").replace("__", "").replace("`", "")
        .trim()

    fun command(): List<String> = listOf(
        "powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand",
        Base64.getEncoder().encodeToString(SCRIPT.toByteArray(Charsets.UTF_16LE)),
    )

    /** [noVoice] is called when Windows has no voice for an Arabic answer. Whatever was being read stops. */
    @Synchronized
    fun say(text: String, noVoice: () -> Unit = {}) {
        stop()
        val words = plain(text).take(MAX)
        if (!available || words.isEmpty()) return
        val process = runCatching {
            val builder = ProcessBuilder(command())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD)
            builder.environment()["ANVO_LANG"] = language(words)
            builder.start().also { p -> p.outputStream.use { it.write(words.toByteArray()) } }
        }.getOrNull() ?: return
        running = process
        Thread { if (process.waitFor() == NO_VOICE) noVoice() }.apply { isDaemon = true }.start()
    }

    @Synchronized
    fun stop() {
        running?.destroy()
        running = null
    }
}
