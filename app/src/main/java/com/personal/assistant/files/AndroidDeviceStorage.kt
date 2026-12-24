package com.personal.assistant.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME
import android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID
import android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE
import android.provider.DocumentsContract.Document.MIME_TYPE_DIR
import android.provider.Settings
import com.personal.assistant.R
import com.personal.assistant.data.AutoBackup
import java.io.File

private const val FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
private const val ALL = "all"

/** Chosen folders through DocumentsContract; all files through MANAGE_EXTERNAL_STORAGE on Android 11 and later. */
class AndroidDeviceStorage(context: Context) : DeviceStorage {
    private val app = context.applicationContext
    val access = FileAccess(app.filesDir)

    fun allSupported() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun allGranted() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    private fun allActive(state: FileAccess.State) = state.all && allGranted()

    fun held(folder: FileAccess.Folder) = app.contentResolver.persistedUriPermissions.any {
        it.uri.toString() == folder.uri && it.isReadPermission && it.isWritePermission
    }

    private fun active(state: FileAccess.State) = if (state.folders) state.chosen.filter(::held) else emptyList()

    /** Android's own page for this permission; the only place it can be given or taken back. */
    fun openAllFilesSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val own = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${app.packageName}"))
        runCatching { context.startActivity(own) }
            .recoverCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }

    fun addFolder(uri: Uri): Boolean = runCatching {
        app.contentResolver.takePersistableUriPermission(uri, FLAGS)
        val root = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        val name = app.contentResolver.query(root, arrayOf(COLUMN_DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: DocumentsContract.getTreeDocumentId(uri)
        val state = access.load()
        access.save(state.copy(folders = true, chosen = state.chosen.filter { it.uri != uri.toString() } +
            FileAccess.Folder(uri.toString(), name)))
    }.isSuccess

    /** The weekly backup may use the same folder; its permission then stays. */
    private fun release(uri: String) {
        if (AutoBackup.folder(app) == uri) return
        runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(uri), FLAGS) }
    }

    fun removeFolder(folder: FileAccess.Folder) {
        val state = access.load()
        access.save(state.copy(chosen = state.chosen - folder))
        release(folder.uri)
    }

    /**
     * Both switches off and every folder forgotten. There is no index to remove. Every permission Android still
     * holds is given back, including one of a folder a restored backup no longer lists.
     */
    fun stopAll() {
        access.save(FileAccess.State())
        app.contentResolver.persistedUriPermissions.forEach { release(it.uri.toString()) }
    }

    override fun places(): List<DeviceFiles.Place> {
        val state = access.load()
        val folders = active(state).map { DeviceFiles.Place(it.uri, it.name) }
        return if (allActive(state)) folders + DeviceFiles.Place(ALL, app.getString(R.string.files_shared_storage), true) else folders
    }

    @Suppress("DEPRECATION")
    private fun shared(): File = Environment.getExternalStorageDirectory()

    override fun search(query: String, cancelled: () -> Boolean): DeviceFiles.Found {
        val state = access.load()
        val all = if (allActive(state)) DeviceFiles.search(shared(), query, cancelled) else null
        val hits = ArrayList<DeviceFiles.Hit>(all?.hits.orEmpty())
        var visited = 0
        var cut = all?.cut == true
        // All files covers the shared storage only: a folder on an SD card or in a cloud app is still walked.
        for (folder in active(state).filterNot { all != null && inShared(it) }) {
            val tree = Uri.parse(folder.uri)
            val queue = ArrayDeque(listOf(Triple(DocumentsContract.getTreeDocumentId(tree), folder.name, 0)))
            while (queue.isNotEmpty()) {
                val (id, where, depth) = queue.removeFirst()
                if (cancelled()) return DeviceFiles.Found(hits, true)
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
                // A folder that vanished or a provider that fails must not lose the other results.
                val read = runCatching {
                    app.contentResolver.query(children, arrayOf(COLUMN_DOCUMENT_ID, COLUMN_DISPLAY_NAME, COLUMN_MIME_TYPE), null, null, null)?.use { c ->
                        while (c.moveToNext()) {
                            if (cancelled() || visited++ >= DeviceFiles.MAX_VISITED) { cut = true; break }
                            val child = c.getString(0) ?: continue
                            val name = c.getString(1) ?: continue
                            if (name.startsWith(".")) continue
                            if (c.getString(2) == MIME_TYPE_DIR) {
                                if (depth + 1 >= DeviceFiles.MAX_DEPTH) cut = true
                                else queue.add(Triple(child, "$where/$name", depth + 1))
                            } else if (DeviceFiles.matches(name, query)) {
                                if (hits.size >= DeviceFiles.MAX_HITS) return DeviceFiles.Found(hits, true)
                                hits.add(DeviceFiles.Hit(name, where, DocumentsContract.buildDocumentUriUsingTree(tree, child).toString()))
                            }
                        }
                    } != null
                }.getOrDefault(false)
                if (!read) cut = true
                if (visited >= DeviceFiles.MAX_VISITED) return DeviceFiles.Found(hits, true)
            }
        }
        return DeviceFiles.Found(hits, cut)
    }

    private fun inShared(folder: FileAccess.Folder): Boolean = runCatching {
        val uri = Uri.parse(folder.uri)
        uri.authority == "com.android.externalstorage.documents" &&
            DocumentsContract.getTreeDocumentId(uri).startsWith("primary:")
    }.getOrDefault(false)

    override fun create(place: String, path: String, name: String, content: ByteArray): String? {
        val safe = DeviceFiles.fileName(name) ?: return null
        val target = places().firstOrNull { it.id == place } ?: return null
        return runCatching {
            if (target.allFiles) {
                DeviceFiles.inside(shared(), path)?.let { DeviceFiles.createIn(it, safe, content) }
            } else {
                val tree = Uri.parse(target.id)
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                // The provider gives a new name when this one is taken, so nothing is overwritten.
                val made = DocumentsContract.createDocument(app.contentResolver, parent, DeviceFiles.mime(safe), safe)
                    ?: return@runCatching null
                app.contentResolver.openOutputStream(made, "wt")?.use { it.write(content) }
                    ?: return@runCatching null
                app.contentResolver.query(made, arrayOf(COLUMN_DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: safe
            }
        }.getOrNull()
    }

    override fun allowed(hit: DeviceFiles.Hit): Boolean {
        val state = access.load()
        if (hit.uri.startsWith("file:")) return allActive(state)
        return active(state).any { hit.uri.startsWith(it.uri + "/document/") }
    }
}
