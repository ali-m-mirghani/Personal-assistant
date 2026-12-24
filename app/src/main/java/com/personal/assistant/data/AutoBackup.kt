package com.personal.assistant.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.personal.assistant.persona.personaStore
import java.io.File
import java.security.KeyStore
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Idea 53: a weekly encrypted copy into a folder the user picked, made when the app is opened.
 * The password is kept encrypted by a Keystore key. The settings file is tied to this phone, so it is not in Backup.FILES.
 */
object AutoBackup {
    private const val FILE = "autobackup.txt"
    private const val ALIAS = "anvo_autobackup"
    private const val KEEP = 4

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun un64(text: String) = Base64.decode(text, Base64.NO_WRAP)

    /** The folder the weekly copies go to, or null when they are off. */
    fun folder(context: Context): String? =
        runCatching { File(context.filesDir, FILE).readLines().first() }.getOrNull()

    fun enabled(context: Context) = File(context.filesDir, FILE).exists()

    /** Epoch day of the last written copy, or null when there is none yet. */
    fun lastDay(context: Context): Long? =
        runCatching { File(context.filesDir, FILE).readLines()[3].toLong() }.getOrNull()?.takeIf { it > 0 }

    fun enable(context: Context, folder: Uri, password: String): Boolean = runCatching {
        context.contentResolver.takePersistableUriPermission(
            folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val secret = cipher.doFinal(password.toByteArray())
        // Lines: folder, iv, password, last day, then the copies made.
        SafeFile.write(File(context.filesDir, FILE), listOf(folder.toString(), b64(cipher.iv), b64(secret), "0").joinToString("\n"))
    }.isSuccess

    fun disable(context: Context) {
        SafeFile.delete(File(context.filesDir, FILE))
    }

    /** Null when off, true when nothing was due or the copy was written. */
    @Synchronized
    fun runIfDue(context: Context, today: Long = LocalDate.now().toEpochDay()): Boolean? {
        val file = File(context.filesDir, FILE)
        if (!file.exists()) return null
        return runCatching {
            val lines = file.readLines()
            if (!BackupSchedule.due(lines[3].toLong(), today)) return true
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, un64(lines[1])))
            val password = String(cipher.doFinal(un64(lines[2]))).toCharArray()
            val data = Backup.create(context.filesDir, password, personaStore(context).export())
            val tree = Uri.parse(lines[0])
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val resolver = context.contentResolver
            val made = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", "anvo-auto-${LocalDate.ofEpochDay(today)}.anvo")!!
            resolver.openOutputStream(made, "wt")!!.use { it.write(data) }
            val copies = lines.drop(4) + made.toString()
            copies.dropLast(KEEP).forEach { runCatching { DocumentsContract.deleteDocument(resolver, Uri.parse(it)) } }
            SafeFile.write(file, (lines.take(3) + today.toString() + copies.takeLast(KEEP)).joinToString("\n"))
        }.isSuccess
    }
}
