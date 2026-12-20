package com.personal.assistant.actions

/** Builds WhatsApp links. Pure Kotlin so it is unit-tested on the JVM. */
object WhatsAppLinks {
    const val PACKAGE_PERSONAL = "com.whatsapp"
    const val PACKAGE_BUSINESS = "com.whatsapp.w4b"

    private const val SAFE = "-_.!~*'()"

    /** Percent-encodes UTF-8 exactly like android.net.Uri.encode (letters, digits and -_.!~*'() stay). */
    fun encode(s: String): String {
        val sb = StringBuilder()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val c = (b.toInt() and 0xFF).toChar()
            if ((c in 'a'..'z') || (c in 'A'..'Z') || (c in '0'..'9') || SAFE.indexOf(c) >= 0) {
                sb.append(c)
            } else {
                sb.append('%').append("0123456789ABCDEF"[(b.toInt() shr 4) and 0xF])
                    .append("0123456789ABCDEF"[b.toInt() and 0xF])
            }
        }
        return sb.toString()
    }

    /** https://wa.me/<digits>?text=<encoded>. [international] has no "+" or "00". */
    fun chatUrl(international: String, text: String): String {
        val base = "https://wa.me/$international"
        return if (text.isEmpty()) base else "$base?text=${encode(text)}"
    }

    /** Packages to try, in order. Business first when requested. */
    fun packagesFor(business: Boolean): List<String> =
        if (business) listOf(PACKAGE_BUSINESS, PACKAGE_PERSONAL) else listOf(PACKAGE_PERSONAL, PACKAGE_BUSINESS)
}
