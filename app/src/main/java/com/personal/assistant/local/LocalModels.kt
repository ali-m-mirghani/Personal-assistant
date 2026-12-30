package com.personal.assistant.local

import android.content.Context
import com.personal.assistant.ai.LocalBackend
import com.personal.assistant.ai.LlmMessage
import com.personal.assistant.ai.LlmRequest
import com.personal.assistant.ai.LlmResponse
import com.personal.assistant.ai.Role
import com.personal.assistant.ai.ToolSchemas
import com.personal.assistant.data.SettingsStore

/**
 * The app-wide holder of everything about the on-device model: catalog, files, engine and backend.
 * One instance per process (the model is big and must be loaded once), created on first use.
 */
class LocalModels private constructor(context: Context, val settings: SettingsStore) {
    private val app = context.applicationContext

    /** Non-empty when assets/models.json could not be read; shown on the diagnostics screen. */
    val catalogError: String
    val catalog: ModelCatalog

    init {
        var err = ""
        catalog = try {
            ModelCatalog.parse(app.assets.open("models.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
        } catch (e: Exception) {
            err = e.message ?: e.javaClass.simpleName
            ModelCatalog.EMPTY
        }
        catalogError = err
    }

    val probe = MemoryProbe(app)

    init {
        Trace.start(app.filesDir)
        probe.lastExit().let { if (it.isNotEmpty()) Trace.log("previous $it") }
    }
    val manager = LocalModelManager(app)
    val engine = LocalEngine(settings, catalog, manager, probe)
    val backend = LocalBackend(engine, profile = { settings.profile() })

    init {
        engine.primer = { backend.primer(it.assistantPrefix, it.format) }
    }

    /** The tier in use now (the user's choice, or the one detected from this phone's memory). */
    fun effectiveTier(): Tier = engine.effectiveTier()

    /** The model of the tier in use, or null for tier S or an incomplete catalog row. */
    fun specInUse(): ModelSpec? = catalog.specFor(effectiveTier())

    /** Frees the model's memory. Called when the app is trimmed or leaves the foreground. */
    fun onTrimMemory(level: Int) {
        Trace.log("trim memory level $level, generating=${engine.generating}, free ${probe.availMb()} MB")
        // Leaving the app is not a shortage of memory: an answer being written is finished first.
        if (level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && engine.generating) return
        if (MemoryGuard.shouldUnloadOnTrim(level)) engine.unload()
    }

    /** Idea 175. The model is unloaded first; the new file must load before the old one is removed. */
    suspend fun moveModel(spec: ModelSpec, folder: java.io.File?) {
        engine.unloadAndWait()
        val works = { file: java.io.File ->
            try {
                val memory = probe.snapshot()
                MemoryGuard.canLoad(memory.availMb, memory.lowMemory, spec.sizeBytes, spec.nCtx).allowed &&
                    NativeLlama.load(file.absolutePath, spec.nCtx).use { true }
            } catch (e: NativeLlamaException) {
                false
            }
        }
        if (folder == null) manager.moveToApp(spec, works) else manager.moveToFolder(spec, folder, works)
    }

    suspend fun deleteModel(spec: ModelSpec) {
        engine.unloadAndWait()
        manager.delete(spec)
    }

    /** Diagnostics: send one command straight to the model, skipping the rule router. */
    suspend fun probeModel(command: String): LlmResponse = backend.complete(
        LlmRequest("", listOf(LlmMessage(Role.USER, command)), ToolSchemas.all)
    )

    companion object {
        @Volatile private var instance: LocalModels? = null

        /** The instance if it exists already; trimming memory must not create the engine just to free it. */
        fun peek(): LocalModels? = instance

        fun get(context: Context, settings: SettingsStore): LocalModels =
            instance ?: synchronized(this) {
                instance ?: LocalModels(context, settings).also { instance = it }
            }
    }
}
