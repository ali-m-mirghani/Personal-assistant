package com.personal.assistant.net

/**
 * What the computer shows (as a QR code and as text) for the phone to reach it at home: its address,
 * the key for its model, and the fingerprint of the certificate it made for itself.
 */
data class Pairing(val url: String, val key: String, val pin: String, val control: String = "") {

    fun code(): String = "anvo://pair?u=$url&k=$key&f=$pin" + if (control.isEmpty()) "" else "&c=$control"

    /** The fields of "My computer", as if typed, plus the certificate this address must present. */
    fun saveTo(keys: Keys) {
        keys.set(Keys.PC_URL, url)
        keys.set(Keys.PC_KEY, key)
        keys.set(Keys.PC_PIN, "$url $pin")
        keys.set(Keys.PC_CONTROL, control)
    }

    companion object {
        // Strict on purpose: a code can come from any web page or picture.
        private val shape = Regex("""anvo://pair\?u=(https://[0-9.]+:\d{1,5}/v1)&k=([0-9a-f]{48})&f=([0-9a-f]{64})(?:&c=([0-9a-f]{48}))?""")

        /** Null for anything that is not a code of ours with an address in the home network. */
        fun parse(code: String): Pairing? {
            val (url, key, pin, control) = shape.matchEntire(code.trim())?.destructured ?: return null
            return if (OwnAddress.accepts(url)) Pairing(url, key, pin, control) else null
        }

        /** The certificate fingerprint [target] must present, or null when the usual rules apply to it. */
        fun pinFor(saved: String, target: String): String? {
            val base = saved.substringBefore(' ', "")
            return if (base.isNotEmpty() && target.startsWith("$base/")) saved.substringAfter(' ') else null
        }
    }
}
