package com.personal.assistant.net

/**
 * Whether an address is one of the user's own: the home network or their Tailscale network. A public service
 * written in the computer field would get text without masking or review, so it is refused.
 *
 * The address is only read as text: the platform's network classes belong to Http alone (SafetyTest).
 */
object OwnAddress {
    // https, a plain host, an optional port, then nothing or a path. A user name before the host
    // or a backslash does not match, so the host checked here is the host that is reached.
    private val shape = Regex("""https://([a-z0-9.-]+)(:\d{1,5})?([/?#]\S*)?""", RegexOption.IGNORE_CASE)

    fun accepts(url: String): Boolean {
        val host = shape.matchEntire(url.trim())?.groupValues?.get(1)?.lowercase() ?: return false
        if (host == "localhost" || host.endsWith(".ts.net") || host.endsWith(".local")) return true
        val p = host.split('.').map { it.toIntOrNull() ?: return false }
        if (p.size != 4 || p.any { it !in 0..255 }) return false
        return p[0] == 10 || p[0] == 127 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31) ||
            (p[0] == 100 && p[1] in 64..127)
    }
}
