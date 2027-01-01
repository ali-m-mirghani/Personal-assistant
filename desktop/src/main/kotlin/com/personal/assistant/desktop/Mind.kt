package com.personal.assistant.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The loaded model and the conversation with it, as the window sees them. */
class Mind {
    var status by mutableStateOf("لا نموذج")
        private set
    var loading by mutableStateOf(false)
        private set
    var ready by mutableStateOf(false)
        private set

    private var model: LocalModel? = null
    private var history = listOf<Pair<String, String>>()
    // Outside the app's folder, so that replacing the folder with a newer one keeps the choice.
    private val home = File(System.getProperty("user.home"), ".anvo")
    private val saved = File(home, "model.txt")

    private val engine: File
        get() {
            val name = if (System.getProperty("os.name").startsWith("Windows")) "llama-server.exe" else "llama-server"
            return File(System.getProperty("compose.application.resources.dir") ?: ".", name)
        }

    suspend fun loadSaved() {
        if (model != null || loading) return
        val file = runCatching { File(saved.readText().trim()) }.getOrNull()
        if (file != null && file.isFile) load(file)
    }

    suspend fun load(file: File) {
        loading = true
        ready = false
        close()
        status = "يحمّل ${file.name}…"
        val result = withContext(Dispatchers.IO) {
            runCatching { LocalModel.start(engine, file, File(home, "engine.log")) }
        }
        result.onSuccess {
            model = it
            ready = true
            status = file.name
            runCatching { home.mkdirs(); saved.writeText(file.absolutePath) }
        }.onFailure { status = "تعذر تحميل النموذج: " + it.message.orEmpty() }
        loading = false
    }

    suspend fun ask(text: String): String {
        val current = model ?: return Answers.noModel(text)
        // Only as much of the past as fits comfortably in the model's window.
        var past = history.takeLast(8)
        while (past.sumOf { it.second.length } > 5000) past = past.drop(2)
        val system = "system" to "You are Anvo, a helpful assistant. Answer briefly, in the language of the user."
        val turns = listOf(system) + past + ("user" to text)
        return withContext(Dispatchers.IO) { runCatching { current.ask(turns) } }
            .onSuccess { history = past + ("user" to text) + ("assistant" to it) }
            .getOrElse { "تعذر الرد: " + it.message.orEmpty() }
    }

    fun close() {
        model?.close()
        model = null
        ready = false
    }
}
