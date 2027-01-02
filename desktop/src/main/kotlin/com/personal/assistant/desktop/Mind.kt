package com.personal.assistant.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.personal.assistant.net.Pairing
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The loaded model and the conversation with it, as the window sees them. */
class Mind {
    /** Picks up an earlier conversation. */
    fun recall(turns: List<Pair<String, String>>) {
        history = turns
    }

    /** Drops what the model remembers of the conversation. */
    fun forget() {
        history = emptyList()
    }

    var status by mutableStateOf(tr("لا نموذج", "No model"))
        private set
    var loading by mutableStateOf(false)
        private set
    var ready by mutableStateOf(false)
        private set

    private var model: LocalModel? = null
    private var file: File? = null
    private var history = listOf<Pair<String, String>>()
    // Outside the app's folder, so that replacing the folder with a newer one keeps the choice.
    private val home = File(System.getProperty("user.home"), ".anvo")
    private val saved = File(home, "model.txt")
    private val shareMark = File(home, "share.txt")
    private val keyFile = File(home, "share-key.txt")

    /** Whether the phone may use the model; remembered between runs. */
    var sharing by mutableStateOf(shareMark.isFile)
        private set

    /** Made once and kept, so the phone is set up once. Deleting the file makes a new one. */
    val shareKey: String by lazy {
        runCatching { keyFile.readText().trim() }.getOrNull()?.takeIf { it.length >= 32 }
            ?: LocalModel.newKey().also { home.mkdirs(); keyFile.writeText(it) }
    }

    private val homeMark = File(home, "home.txt")
    private var link: HomeLink? = null

    /** The home network link, remembered like [sharing]. */
    var atHome by mutableStateOf(homeMark.isFile)
        private set
    /** What the phone scans, empty while the link is not up. */
    var pairing by mutableStateOf("")
        private set
    var linkProblem by mutableStateOf("")
        private set

    private val controlMark = File(home, "control.txt")
    private val controlKeyFile = File(home, "control-key.txt")
    private val whoFile = File(home, "approve.txt")
    private var door: HomeLink? = null

    /** Commands from the phone: off until switched on here. */
    var control by mutableStateOf(controlMark.isFile)
        private set

    private var cachedControlKey: String? = null

    /** Separate from the model's key. Switching control off forgets it, so a lost phone does not get back in. */
    val controlKey: String
        get() = cachedControlKey
            ?: (runCatching { controlKeyFile.readText().trim() }.getOrNull()?.takeIf { it.length >= 32 }
                ?: LocalModel.newKey().also { home.mkdirs(); controlKeyFile.writeText(it) })
                .also { cachedControlKey = it }

    var who by mutableStateOf(runCatching { Who.valueOf(whoFile.readText().trim()) }.getOrDefault(Who.BOTH))
        private set

    fun chooseWho(choice: Who) {
        who = choice
        runCatching { home.mkdirs(); whoFile.writeText(choice.name) }
    }

    /** Set by the window before a model is loaded. */
    var remote: RemoteApi? = null

    suspend fun allowControl(on: Boolean) {
        control = on
        runCatching { home.mkdirs(); if (on) controlMark.writeText("") else controlMark.delete() }
        if (!on) {
            cachedControlKey = null
            runCatching { controlKeyFile.delete() }
        }
        file?.let { load(it) }
    }

    suspend fun linkAtHome(on: Boolean) {
        atHome = on
        runCatching { home.mkdirs(); if (on) homeMark.writeText("") else homeMark.delete() }
        file?.let { load(it) }
    }

    private fun openLink() {
        linkProblem = ""
        val commands = remote.takeIf { control }
        if (sharing) {
            runCatching { HomeLink.local(shareKey, LocalModel.SHARE_PORT, commands) }
                .onSuccess { door = it }
                .onFailure { linkProblem = tr("تعذر فتح المنفذ ${HomeLink.DOOR}: ", "Could not open port ${HomeLink.DOOR}: ") + it.message.orEmpty() }
        }
        if (!atHome) return
        runCatching {
            val at = HomeLink.address() ?: error(tr("الحاسوب ليس على شبكة منزلية", "The computer is not on a home network"))
            HomeLink.start(at, File(home, "home.p12"), shareKey, LocalModel.SHARE_PORT, remote = commands)
        }.onSuccess {
            link = it
            pairing = Pairing(it.url, shareKey, it.pin, if (control) controlKey else "").code()
        }.onFailure { linkProblem = tr("تعذر فتح الربط: ", "Could not open the link: ") + it.message.orEmpty() }
    }

    suspend fun share(on: Boolean) {
        sharing = on
        runCatching { home.mkdirs(); if (on) shareMark.writeText("") else shareMark.delete() }
        // The engine takes its port and key at start.
        file?.let { load(it) }
    }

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
        this.file = file
        loading = true
        ready = false
        close()
        status = tr("يحمّل ${file.name}…", "Loading ${file.name}…")
        val result = withContext(Dispatchers.IO) {
            runCatching { LocalModel.start(engine, file, File(home, "engine.log"), shareKey.takeIf { sharing || atHome }) }
        }
        result.onSuccess {
            model = it
            ready = true
            status = file.name
            openLink()
            runCatching { home.mkdirs(); saved.writeText(file.absolutePath) }
        }.onFailure { status = tr("تعذر تحميل النموذج: ", "Could not load the model: ") + it.message.orEmpty() }
        loading = false
    }

    suspend fun ask(text: String, background: String, soFar: (String) -> Unit, stopped: () -> Boolean): String {
        val current = model ?: return Answers.noModel(text)
        // Only as much of the past as fits comfortably in the model's window.
        var past = history.takeLast(8)
        // An attached file takes its room from the past.
        val room = minOf(5000, 9000 - background.length)
        while (past.isNotEmpty() && past.sumOf { it.second.length } > room) past = past.drop(2)
        val system = "system" to "You are Anvo, a helpful assistant. Answer briefly, in the language of the user." + background
        val turns = listOf(system) + past + ("user" to text)
        return withContext(Dispatchers.IO) { runCatching { current.ask(turns, soFar, stopped) } }
            .onSuccess { if (it.isNotEmpty()) history = past + ("user" to text) + ("assistant" to it) }
            .map { it.ifEmpty { if (stopped()) tr("أوقفت الرد.", "Reply stopped.") else tr("لم يكتب النموذج شيئاً.", "The model wrote nothing.") } }
            .getOrElse { tr("تعذر الرد: ", "Could not reply: ") + it.message.orEmpty() }
    }

    fun close() {
        door?.close()
        door = null
        link?.close()
        link = null
        pairing = ""
        model?.close()
        model = null
        ready = false
    }
}
