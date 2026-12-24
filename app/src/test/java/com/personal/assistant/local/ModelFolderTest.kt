package com.personal.assistant.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ModelFolderTest {
    private val root = Files.createTempDirectory("folder").toFile()
    private val app = File(root, "app").apply { mkdirs() }
    private val shared = File(root, "shared/Anvo")
    private val source = File(app, "m.gguf")
    private val dest = File(shared, "m.gguf")
    private val spec = ModelSpec(
        Tier.M, "m", "tools_chat", "json_gbnf", "m.gguf", "https://a.example/m.gguf", 5,
        ModelFiles.sha256("model".byteInputStream())!!, "", 2048, ""
    )

    private fun run(works: Boolean = true) = ModelFolder.move(source, dest, spec, app, works = { works })

    @Test fun movesAndKeepsOneCopy() {
        source.writeText("model")
        assertEquals(ModelFolder.Result.OK, run())
        assertFalse(source.exists())
        assertEquals("model", dest.readText())
        assertTrue(ModelFiles.isVerified(dest, spec, app))
        assertEquals(listOf("m.gguf"), shared.list()!!.toList())
    }

    @Test fun theOriginalStaysWhenTheCopyDoesNotWork() {
        source.writeText("model")
        assertEquals(ModelFolder.Result.NOT_LOADABLE, run(works = false))
        assertTrue(source.exists())
        assertFalse(dest.exists())
    }

    @Test fun aDamagedOriginalIsNotMoved() {
        source.writeText("wrong")
        assertEquals(ModelFolder.Result.BAD_COPY, run())
        assertTrue(source.exists())
        assertFalse(dest.exists())
    }

    @Test fun afterAReinstallTheSavedFileIsFound() {
        shared.mkdirs()
        dest.writeText("model")
        assertEquals(ModelFolder.Result.OK, run())
        assertTrue(dest.exists())
    }

    @Test fun anEmptyFolderIsSaid() {
        assertEquals(ModelFolder.Result.MISSING, run())
    }

    @Test fun cancelLeavesTheOriginal() {
        source.writeText("model")
        assertEquals(ModelFolder.Result.CANCELLED, ModelFolder.move(source, dest, spec, app, cancelled = { true }))
        assertTrue(source.exists())
        assertFalse(dest.exists())
    }

    @Test fun pickedFoldersBecomePaths() {
        val files = "com.android.externalstorage.documents"
        assertEquals("/s/0/Documents/Anvo", ModelFolder.path(files, "primary:Documents/Anvo", "/s/0"))
        assertEquals("/s/0/Documents/Anvo", ModelFolder.path(files, "home:Anvo", "/s/0"))
        assertEquals("/storage/1A2B-3C4D/m", ModelFolder.path(files, "1A2B-3C4D:m", "/s/0"))
        assertNull(ModelFolder.path(files, "primary:a/../..", "/s/0"))
        assertNull(ModelFolder.path("com.android.providers.downloads.documents", "downloads", "/s/0"))
    }
}
