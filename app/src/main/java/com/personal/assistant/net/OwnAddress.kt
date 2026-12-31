package com.personal.assistant.net

import java.net.URI

/**
 * Whether an address is one of the user's own: the home network or their Tailscale network. A public service
 * written in the computer field would get text without masking or review, so it is refused.
 */
object OwnAddress {
    fun accepts(url: String): Boolean {
        val uri = try { URI(url.trim()) } catch (e: java.net.URISyntaxException) { return false }
        if (!"https".equals(uri.scheme, ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        if (host == "localhost" || host.endsWith(".ts.net") || host.endsWith(".local")) return true
        val p = host.split('.').map { it.toIntOrNull() ?: return false }
        if (p.size != 4 || p.any { it !in 0..255 }) return false
        return p[0] == 10 || p[0] == 127 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31) ||
            (p[0] == 100 && p[1] in 64..127)
    }
}
