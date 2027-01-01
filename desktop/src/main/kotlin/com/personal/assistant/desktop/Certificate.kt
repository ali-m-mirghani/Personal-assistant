package com.personal.assistant.desktop

import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec

/**
 * The computer's own certificate for the home link, made on first use. No authority signs it: the phone
 * learns its fingerprint from the pairing code and accepts this certificate and no other.
 */
object Certificate {
    private const val NAME = "anvo"

    /** The key store in [file], made anew if it is missing or was made with another [password]. */
    fun store(file: File, password: CharArray): KeyStore {
        val store = KeyStore.getInstance("PKCS12")
        val loaded = file.isFile && runCatching { file.inputStream().use { store.load(it, password) } }.isSuccess
        if (loaded && store.containsAlias(NAME)) return store
        store.load(null, null)
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        store.setKeyEntry(NAME, pair.private, password, arrayOf(selfSigned(pair)))
        file.absoluteFile.parentFile.mkdirs()
        file.outputStream().use { store.store(it, password) }
        return store
    }

    fun fingerprint(store: KeyStore): String =
        MessageDigest.getInstance("SHA-256").digest(store.getCertificate(NAME).encoded).joinToString("") { "%02x".format(it) }

    // The smallest X.509 certificate, written by hand: Java has no public way to make one.
    private fun selfSigned(pair: KeyPair): X509Certificate {
        val algorithm = sequence(der(0x06, bytes(0x2a, 0x86, 0x48, 0xce, 0x3d, 0x04, 0x03, 0x02))) // ECDSA with SHA-256
        val name = sequence(der(0x31, sequence(der(0x06, bytes(0x55, 0x04, 0x03)), der(0x0c, "Anvo".toByteArray()))))
        val validity = sequence(der(0x17, "260101000000Z".toByteArray()), der(0x17, "491231235959Z".toByteArray()))
        val serial = der(0x02, BigInteger(63, SecureRandom()).add(BigInteger.ONE).toByteArray())
        val body = sequence(serial, algorithm, name, validity, name, pair.public.encoded)
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(pair.private)
            update(body)
            sign()
        }
        val whole = sequence(body, algorithm, der(0x03, bytes(0) + signature))
        return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(whole)) as X509Certificate
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun sequence(vararg parts: ByteArray) = der(0x30, parts.fold(ByteArray(0)) { all, part -> all + part })

    private fun der(tag: Int, content: ByteArray): ByteArray {
        val n = content.size
        val length = when {
            n < 128 -> bytes(n)
            n < 256 -> bytes(0x81, n)
            else -> bytes(0x82, n shr 8, n and 0xff)
        }
        return bytes(tag) + length + content
    }
}
