package com.personal.assistant.local

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.concurrent.atomic.AtomicLong
import android.content.ContentResolver
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

enum class ManagerError {
    OFFLINE, NEED_WIFI, NO_SPACE, NETWORK, HTTP, BAD_SIZE, HASH_MISMATCH, IMPORT_FAILED,
    FOLDER_WRITE, FOLDER_MISSING, NOT_LOADABLE, HASH_MISMATCH_KEPT
}

sealed interface ModelState {
    object Idle : ModelState
    /** [speed] in bytes per second; [eta] in seconds, -1 while unknown. */
    data class Downloading(
        val spec: ModelSpec, val done: Long, val total: Long, val importing: Boolean = false,
        val speed: Long = 0, val eta: Long = -1
    ) : ModelState
    data class Paused(val spec: ModelSpec, val done: Long, val total: Long) : ModelState
    data class Verifying(val spec: ModelSpec) : ModelState
    data class Failed(val spec: ModelSpec, val error: ManagerError, val detail: String) : ModelState
}

enum class FileState { NONE, PARTIAL, UNVERIFIED, READY }

/**
 * Where the model file lives and how it gets there: a one-time download from the settings screen (Wi-Fi only
 * unless the user allows mobile data), resumed after any interruption, or an import of a GGUF file the user
 * picked. Every file is checked against the SHA-256 of models.json before it counts as ready; a file that
 * fails is deleted. The model lives in filesDir/models, or in a folder the user chose (idea 175), never in the
 * APK or the repository.
 *
 * The work runs in the app's own scope, so it survives the screen being recreated; if the process is killed
 * the partial file stays and the next tap continues from it.
 */
class LocalModelManager(
    context: Context,
    private val downloader: ModelDownloader = ModelDownloader(),
) {
    private val app = context.applicationContext
    /** The app's own model folder: downloads, imports, markers and the crash note. */
    val dir = File(app.filesDir, "models").also { it.mkdirs() }
    private val prefs = app.getSharedPreferences("model_store", Context.MODE_PRIVATE)

    /** The folder chosen for language models, or null. Speech models always stay in the app. */
    val folder: File? get() = prefs.getString("folder", null)?.let(::File)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<ModelState>(ModelState.Idle)
    val state: StateFlow<ModelState> = _state.asStateFlow()

    /** Changes whenever a model file appears or disappears, so the screen can ask [fileState] again. */
    private val _filesVersion = MutableStateFlow(0)
    val filesVersion: StateFlow<Int> = _filesVersion.asStateFlow()

    @Volatile private var cancelled = false
    /** Cancel also removes the partial file; pause keeps it. */
    @Volatile private var discarding = false
    @Volatile private var job: Job? = null

    val busy: Boolean get() = job?.isActive == true

    private fun internalFile(spec: ModelSpec) = File(dir, spec.file)

    private fun folderFile(spec: ModelSpec): File? =
        folder?.takeIf { spec.file.endsWith(".gguf") }?.let { File(it, spec.file) }

    /** The copy in the chosen folder when it can be read, else the one in the app. */
    fun fileFor(spec: ModelSpec): File = folderFile(spec)?.takeIf { it.isFile } ?: internalFile(spec)

    /** True when the model in use is read from the chosen folder. */
    fun inFolder(spec: ModelSpec): Boolean = folderFile(spec)?.isFile == true
    private fun partFor(spec: ModelSpec) = File(dir, spec.file + ".part")

    fun hasFile(spec: ModelSpec): Boolean = fileFor(spec).isFile
    fun isReady(spec: ModelSpec): Boolean = ModelFiles.isVerified(fileFor(spec), spec, dir)
    fun partialBytes(spec: ModelSpec): Long = partFor(spec).let { if (it.isFile) it.length() else 0L }

    fun fileState(spec: ModelSpec): FileState = when {
        isReady(spec) -> FileState.READY
        hasFile(spec) -> FileState.UNVERIFIED
        partialBytes(spec) > 0 -> FileState.PARTIAL
        else -> FileState.NONE
    }

    fun startDownload(spec: ModelSpec, allowMobile: Boolean) {
        if (busy || !spec.usable) return
        cancelled = false
        discarding = false
        // Set before the coroutine starts, so the notification service never sees a stale Idle.
        _state.value = ModelState.Downloading(spec, partialBytes(spec), spec.sizeBytes)
        job = scope.launch { runGuarded(spec) { download(spec, allowMobile) } }
    }

    fun startImport(resolver: ContentResolver, uri: Uri, spec: ModelSpec) {
        if (busy || !spec.usable) return
        cancelled = false
        job = scope.launch { runGuarded(spec) { import(resolver, uri, spec) } }
    }

    /**
     * Idea 175: moves the model into [target], or takes the one already there. [works] loads it once before
     * the copy in the app is removed.
     */
    fun moveToFolder(spec: ModelSpec, target: File, works: (File) -> Boolean) =
        relocate(spec, fileFor(spec), File(target, spec.file), works) {
            prefs.edit().putString("folder", target.absolutePath).commit()
        }

    /** Back into the app's storage; the copy in the folder is removed. */
    fun moveToApp(spec: ModelSpec, works: (File) -> Boolean) {
        val source = folderFile(spec) ?: return
        relocate(spec, source, internalFile(spec), works) {}
    }

    private fun relocate(spec: ModelSpec, source: File, dest: File, works: (File) -> Boolean, done: () -> Unit) {
        if (busy || !spec.usable) return
        cancelled = false
        discarding = false
        _state.value = ModelState.Downloading(spec, 0, spec.sizeBytes, importing = true)
        job = scope.launch {
            runGuarded(spec) {
                val result = ModelFolder.move(
                    source, dest, spec, dir, { cancelled },
                    progress = { _state.value = ModelState.Downloading(spec, it, spec.sizeBytes, importing = true) },
                    verifying = { _state.value = ModelState.Verifying(spec) },
                    works = works
                )
                if (result == ModelFolder.Result.OK) done()
                when (result) {
                    ModelFolder.Result.OK, ModelFolder.Result.CANCELLED -> _state.value = ModelState.Idle
                    ModelFolder.Result.MISSING -> fail(spec, ManagerError.FOLDER_MISSING, "")
                    ModelFolder.Result.NO_SPACE -> fail(spec, ManagerError.NO_SPACE, "not enough space")
                    ModelFolder.Result.CANNOT_WRITE -> fail(spec, ManagerError.FOLDER_WRITE, "")
                    ModelFolder.Result.BAD_COPY -> fail(spec, ManagerError.HASH_MISMATCH_KEPT, "")
                    ModelFolder.Result.NOT_LOADABLE -> fail(spec, ManagerError.NOT_LOADABLE, "")
                }
            }
        }
    }

    /** Stops a running download. The partial file is kept, so the next start resumes it. */
    fun pause() {
        cancelled = true
    }

    /** Stops a running download or import and throws the partial file away. */
    fun discard(spec: ModelSpec) {
        if (busy && !isCurrent(spec)) return
        discarding = true
        cancelled = true
        if (!busy) {
            partFor(spec).delete()
            _state.value = ModelState.Idle
            bump()
        }
    }

    /** Removes the model and any partial file. The caller unloads the model first. */
    fun delete(spec: ModelSpec) {
        // Deleting one model must not stop the download of another.
        val current = isCurrent(spec)
        if (current) {
            discarding = true
            cancelled = true
        }
        ModelFiles.deleteWithMarker(fileFor(spec), dir)
        ModelFiles.deleteWithMarker(internalFile(spec), dir)
        partFor(spec).delete()
        if (current) _state.value = ModelState.Idle
        bump()
    }

    /** True when the state shown now belongs to [spec]. */
    private fun isCurrent(spec: ModelSpec): Boolean = when (val s = _state.value) {
        is ModelState.Downloading -> s.spec == spec
        is ModelState.Paused -> s.spec == spec
        is ModelState.Verifying -> s.spec == spec
        is ModelState.Failed -> s.spec == spec
        ModelState.Idle -> false
    }

    fun clearError() {
        if (_state.value is ModelState.Failed) _state.value = ModelState.Idle
    }

    // ------------------------------------------------------------------ work

    private inline fun runGuarded(spec: ModelSpec, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) { // nothing here may crash the app
            _state.value = ModelState.Failed(spec, ManagerError.NETWORK, e.message ?: e.javaClass.simpleName)
        } finally {
            bump()
        }
    }

    private suspend fun download(spec: ModelSpec, allowMobile: Boolean) {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (cm.activeNetwork == null) return fail(spec, ManagerError.OFFLINE, "no active network")
        if (!allowMobile && cm.isActiveNetworkMetered) return fail(spec, ManagerError.NEED_WIFI, "metered network")

        val part = partFor(spec)
        val received = AtomicLong(part.length())
        val result = coroutineScope {
            val meter = DownloadMeter(received.get(), System.nanoTime() / 1_000_000)
            // Once a second, also when nothing arrives, so a stalled network shows as zero.
            val ticker = launch(Dispatchers.Default) {
                while (isActive) {
                    delay(1000)
                    val done = received.get()
                    val speed = meter.sample(done, System.nanoTime() / 1_000_000)
                    _state.value = ModelState.Downloading(
                        spec, done, spec.sizeBytes, speed = speed, eta = meter.etaSeconds(spec.sizeBytes - done)
                    )
                }
            }
            try {
                downloader.download(spec.url, part, spec.sizeBytes, { cancelled }) { done, _ -> received.set(done) }
            } finally {
                ticker.cancelAndJoin()
            }
        }
        when (result) {
            DownloadResult.Done -> finish(spec, part)
            DownloadResult.Cancelled ->
                if (discarding) {
                    part.delete()
                    _state.value = ModelState.Idle
                } else {
                    _state.value = ModelState.Paused(spec, part.length(), spec.sizeBytes)
                }
            is DownloadResult.Failed -> fail(spec, result.kind.toManager(), result.detail)
        }
    }

    private fun import(resolver: ContentResolver, uri: Uri, spec: ModelSpec) {
        val part = partFor(spec)
        part.delete()
        if (dir.usableSpace < spec.sizeBytes + SPACE_MARGIN) return fail(spec, ManagerError.NO_SPACE, "not enough space")
        val input = resolver.openInputStream(uri) ?: return fail(spec, ManagerError.IMPORT_FAILED, "cannot open the file")
        _state.value = ModelState.Downloading(spec, 0, spec.sizeBytes, importing = true)
        var copied = 0L
        input.use { src ->
            part.outputStream().use { out ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    if (cancelled) break
                    val n = src.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    copied += n
                    if (copied > spec.sizeBytes) break
                    _state.value = ModelState.Downloading(spec, copied, spec.sizeBytes, importing = true)
                }
            }
        }
        when {
            cancelled -> { part.delete(); _state.value = ModelState.Idle }
            copied != spec.sizeBytes -> { part.delete(); fail(spec, ManagerError.BAD_SIZE, "file is $copied bytes, expected ${spec.sizeBytes}") }
            else -> finish(spec, part)
        }
    }

    /** The bytes are all there: move the file into place and check its SHA-256. A bad file is deleted. */
    private fun finish(spec: ModelSpec, part: File) {
        _state.value = ModelState.Verifying(spec)
        val dest = internalFile(spec)
        ModelFiles.deleteWithMarker(dest, dir)
        if (!part.renameTo(dest)) return fail(spec, ManagerError.IMPORT_FAILED, "cannot move the file into place")
        when (ModelFiles.verify(dest, spec, dir) { cancelled }) {
            FileCheck.OK -> _state.value = ModelState.Idle
            null -> _state.value = ModelState.Idle // cancelled while hashing; checked again at the first load
            FileCheck.HASH_MISMATCH -> { ModelFiles.deleteWithMarker(dest, dir); fail(spec, ManagerError.HASH_MISMATCH, "SHA-256 does not match") }
            FileCheck.SIZE_MISMATCH -> { ModelFiles.deleteWithMarker(dest, dir); fail(spec, ManagerError.BAD_SIZE, "size does not match") }
            FileCheck.MISSING -> fail(spec, ManagerError.IMPORT_FAILED, "file disappeared")
        }
    }

    private fun fail(spec: ModelSpec, error: ManagerError, detail: String) {
        _state.value = ModelState.Failed(spec, error, detail)
    }

    private fun bump() {
        _filesVersion.value = _filesVersion.value + 1
    }

    private fun DownloadError.toManager() = when (this) {
        DownloadError.NO_SPACE -> ManagerError.NO_SPACE
        DownloadError.NETWORK -> ManagerError.NETWORK
        DownloadError.HTTP -> ManagerError.HTTP
        DownloadError.BAD_SIZE -> ManagerError.BAD_SIZE
    }

    private companion object {
        const val SPACE_MARGIN = 50L * 1024 * 1024
    }
}
