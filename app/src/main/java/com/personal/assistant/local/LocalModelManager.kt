package com.personal.assistant.local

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

enum class ManagerError { OFFLINE, NEED_WIFI, NO_SPACE, NETWORK, HTTP, BAD_SIZE, HASH_MISMATCH, IMPORT_FAILED }

sealed interface ModelState {
    object Idle : ModelState
    data class Downloading(val spec: ModelSpec, val done: Long, val total: Long, val importing: Boolean = false) : ModelState
    data class Verifying(val spec: ModelSpec) : ModelState
    data class Failed(val spec: ModelSpec, val error: ManagerError, val detail: String) : ModelState
}

enum class FileState { NONE, PARTIAL, UNVERIFIED, READY }

/**
 * Where the model file lives and how it gets there: a one-time download from the settings screen (Wi-Fi only
 * unless the user allows mobile data), resumed after any interruption, or an import of a GGUF file the user
 * picked. Every file is checked against the SHA-256 of models.json before it counts as ready; a file that
 * fails is deleted. The model lives in filesDir/models, never in the APK or the repository.
 *
 * The work runs in the app's own scope, so it survives the screen being recreated; if the process is killed
 * the partial file stays and the next tap continues from it.
 */
class LocalModelManager(
    context: Context,
    private val downloader: ModelDownloader = ModelDownloader(),
) {
    private val app = context.applicationContext
    private val dir = File(app.filesDir, "models").also { it.mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<ModelState>(ModelState.Idle)
    val state: StateFlow<ModelState> = _state.asStateFlow()

    /** Changes whenever a model file appears or disappears, so the screen can ask [fileState] again. */
    private val _filesVersion = MutableStateFlow(0)
    val filesVersion: StateFlow<Int> = _filesVersion.asStateFlow()

    @Volatile private var cancelled = false
    @Volatile private var job: Job? = null

    val busy: Boolean get() = job?.isActive == true

    fun fileFor(spec: ModelSpec) = File(dir, spec.file)
    private fun partFor(spec: ModelSpec) = File(dir, spec.file + ".part")

    fun hasFile(spec: ModelSpec): Boolean = fileFor(spec).isFile
    fun isReady(spec: ModelSpec): Boolean = ModelFiles.isVerified(fileFor(spec), spec)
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
        job = scope.launch { runGuarded(spec) { download(spec, allowMobile) } }
    }

    fun startImport(resolver: ContentResolver, uri: Uri, spec: ModelSpec) {
        if (busy || !spec.usable) return
        cancelled = false
        job = scope.launch { runGuarded(spec) { import(resolver, uri, spec) } }
    }

    /** Stops a running download or import. The partial download is kept, so the next start resumes it. */
    fun cancel() {
        cancelled = true
    }

    /** Removes the model and any partial file. The caller unloads the model first. */
    fun delete(spec: ModelSpec) {
        cancelled = true
        ModelFiles.deleteWithMarker(fileFor(spec))
        partFor(spec).delete()
        _state.value = ModelState.Idle
        bump()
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

    private fun download(spec: ModelSpec, allowMobile: Boolean) {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (cm.activeNetwork == null) return fail(spec, ManagerError.OFFLINE, "no active network")
        if (!allowMobile && cm.isActiveNetworkMetered) return fail(spec, ManagerError.NEED_WIFI, "metered network")

        val part = partFor(spec)
        _state.value = ModelState.Downloading(spec, part.length(), spec.sizeBytes)
        val result = downloader.download(spec.url, part, spec.sizeBytes, { cancelled }) { done, total ->
            _state.value = ModelState.Downloading(spec, done, total)
        }
        when (result) {
            DownloadResult.Done -> finish(spec, part)
            DownloadResult.Cancelled -> _state.value = ModelState.Idle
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
        val dest = fileFor(spec)
        ModelFiles.deleteWithMarker(dest)
        if (!part.renameTo(dest)) return fail(spec, ManagerError.IMPORT_FAILED, "cannot move the file into place")
        when (ModelFiles.verify(dest, spec) { cancelled }) {
            FileCheck.OK -> _state.value = ModelState.Idle
            null -> _state.value = ModelState.Idle // cancelled while hashing; checked again at the first load
            FileCheck.HASH_MISMATCH -> { ModelFiles.deleteWithMarker(dest); fail(spec, ManagerError.HASH_MISMATCH, "SHA-256 does not match") }
            FileCheck.SIZE_MISMATCH -> { ModelFiles.deleteWithMarker(dest); fail(spec, ManagerError.BAD_SIZE, "size does not match") }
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
