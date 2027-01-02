package com.personal.assistant.desktop

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val anvo = File(System.getProperty("user.home"), ".anvo")
private val chosenModel = File(anvo, "whisper.txt")

private fun savedModel() = runCatching { File(chosenModel.readText().trim()) }.getOrNull()?.takeIf { it.isFile }

/** The Whisper model file, remembered. Null when none was picked. */
fun pickWhisperModel(): File? {
    val dialog = FileDialog(null as Frame?, "Whisper (ggml-*.bin)", FileDialog.LOAD)
    dialog.file = "ggml-*.bin"
    dialog.isVisible = true
    val file = dialog.file?.let { File(dialog.directory, it) } ?: return null
    runCatching { anvo.mkdirs(); chosenModel.writeText(file.absolutePath) }
    return file
}

/** Press to talk, press again to stop. The words go to the input box and are not sent. */
@Composable
fun DictationButton(onText: (String) -> Unit, onProblem: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var recording by remember { mutableStateOf<Dictation.Recording?>(null) }
    var working by remember { mutableStateOf(false) }
    // Leaving the chat closes the microphone.
    DisposableEffect(Unit) { onDispose { recording?.stop() } }

    TextButton(enabled = !working, onClick = {
        val current = recording
        if (current == null) {
            val name = if (System.getProperty("os.name").startsWith("Windows")) "whisper-cli.exe" else "whisper-cli"
            val engine = File(System.getProperty("compose.application.resources.dir") ?: ".", name)
            when {
                !engine.isFile -> onProblem(tr("محرك Whisper غير موجود في هذه النسخة.", "This copy has no Whisper engine."))
                savedModel() == null && pickWhisperModel() == null ->
                    onProblem(tr("اختر ملف نموذج Whisper (مثل ggml-small-q5_1.bin).", "Choose a Whisper model file (such as ggml-small-q5_1.bin)."))
                else -> runCatching { Dictation.record() }
                    .onSuccess { recording = it }
                    .onFailure { onProblem(tr("تعذر فتح الميكروفون. راجع إذن الميكروفون في ويندوز.", "Could not open the microphone. Check the Windows microphone permission.")) }
            }
        } else {
            recording = null
            working = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val sound = current.stop()
                        val model = savedModel() ?: error("no model")
                        val engine = File(System.getProperty("compose.application.resources.dir") ?: ".",
                            if (System.getProperty("os.name").startsWith("Windows")) "whisper-cli.exe" else "whisper-cli")
                        Dictation.transcribe(engine, model, sound, anvo)
                    }
                }
                working = false
                result.onSuccess { if (it.isEmpty()) onProblem(tr("لم أسمع كلاماً.", "I heard no words.")) else onText(it) }
                    .onFailure { onProblem(tr("تعذر التعرف على الكلام: ", "Could not transcribe: ") + it.message.orEmpty()) }
            }
        }
    }) {
        Text(if (working) "…" else if (recording != null) tr("أوقف", "Stop") else tr("إملاء", "Dictate"))
    }
}
