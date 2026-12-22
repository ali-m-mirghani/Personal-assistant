package com.personal.assistant.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class ModelFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun spec(bytes: ByteArray, sha: String = sha(bytes)) = ModelSpec(
        Tier.M, "n", "tools_chat", "json_gbnf", "m.gguf", "https://h/m.gguf", bytes.size.toLong(), sha, "l", 2048, ""
    )

    @Test fun knownSha256Vector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            ModelFiles.sha256("abc".byteInputStream())
        )
    }

    @Test fun cancelledHashReturnsNull() {
        assertNull(ModelFiles.sha256("abc".byteInputStream(), isCancelled = { true }))
    }

    @Test fun matchingFileIsVerifiedAndMarked() {
        val data = ByteArray(1_000_000) { (it * 31).toByte() }
        val f = tmp.newFile("m.gguf").also { it.writeBytes(data) }
        val s = spec(data)
        assertFalse(ModelFiles.isVerified(f, s))
        assertEquals(FileCheck.OK, ModelFiles.verify(f, s))
        assertTrue(ModelFiles.isVerified(f, s)) // later loads only compare the marker
    }

    @Test fun editedFileLosesItsMarker() {
        val data = ByteArray(1000) { it.toByte() }
        val f = tmp.newFile("m.gguf").also { it.writeBytes(data) }
        val s = spec(data)
        assertEquals(FileCheck.OK, ModelFiles.verify(f, s))
        f.writeBytes(data.copyOf().also { it[0] = 99 }) // same size, different bytes, new date
        f.setLastModified(f.lastModified() + 5_000)
        assertFalse(ModelFiles.isVerified(f, s))
        assertEquals(FileCheck.HASH_MISMATCH, ModelFiles.verify(f, s))
        assertFalse(ModelFiles.isVerified(f, s))
    }

    @Test fun wrongHashWrongSizeAndMissing() {
        val data = ByteArray(500) { 7 }
        val f = tmp.newFile("m.gguf").also { it.writeBytes(data) }
        assertEquals(FileCheck.HASH_MISMATCH, ModelFiles.verify(f, spec(data, sha = "0".repeat(64))))
        assertEquals(FileCheck.SIZE_MISMATCH, ModelFiles.verify(f, spec(ByteArray(501))))
        assertEquals(FileCheck.MISSING, ModelFiles.verify(File(tmp.root, "nope.gguf"), spec(data)))
    }

    @Test fun deleteRemovesFileAndMarker() {
        val data = ByteArray(10)
        val f = tmp.newFile("m.gguf").also { it.writeBytes(data) }
        ModelFiles.verify(f, spec(data))
        ModelFiles.deleteWithMarker(f)
        assertFalse(f.exists())
        assertFalse(File(tmp.root, "m.gguf.ok").exists())
    }
}
