package com.personal.assistant.files

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM with the attached file as the key: the key comes from the file's text, so the same file opens
 * what it locked and any change to its text locks it out. Output: ANVO1:base64(salt, iv, sealed).
 */
object KeyLock {
    private const val MARK = "ANVO1:"
    private const val SALT = 16
    private const val IV = 12
    const val MIN_KEY_CHARS = 64

    private fun cipher(mode: Int, key: String, salt: ByteArray, iv: ByteArray): Cipher {
        val secret = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(key.toCharArray(), salt, 120_000, 256)).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, iv))
        }
    }

    fun lock(key: String, text: String): String {
        val random = SecureRandom()
        val salt = ByteArray(SALT).also(random::nextBytes)
        val iv = ByteArray(IV).also(random::nextBytes)
        val sealed = cipher(Cipher.ENCRYPT_MODE, key, salt, iv).doFinal(text.toByteArray())
        return MARK + Base64.getEncoder().encodeToString(salt + iv + sealed)
    }

    /** Null when the file is not the key, or the text was damaged. */
    fun open(key: String, locked: String): String? = runCatching {
        val clean = locked.filterNot { it.isWhitespace() }
        require(clean.startsWith(MARK))
        val bytes = Base64.getDecoder().decode(clean.removePrefix(MARK))
        val salt = bytes.copyOfRange(0, SALT)
        val iv = bytes.copyOfRange(SALT, SALT + IV)
        String(cipher(Cipher.DECRYPT_MODE, key, salt, iv).doFinal(bytes.copyOfRange(SALT + IV, bytes.size)))
    }.getOrNull()
}
