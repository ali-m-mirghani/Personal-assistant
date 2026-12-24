package com.personal.assistant.net

import com.personal.assistant.data.MiniJson
import java.io.IOException

/** "Check for update" (idea 30): the latest GitHub release, asked only when the user taps. */
object Updates {
    data class Release(val version: String, val url: String, val notes: String)

    sealed interface Result {
        data class Newer(val release: Release) : Result
        object Current : Result
        /** No release yet, or a private repository: GitHub answers 404 to both. */
        object NoRelease : Result
        object Failed : Result
    }

    private val REPO = Regex("[A-Za-z0-9_.\\-]+/[A-Za-z0-9_.\\-]+")

    fun usable(repo: String) = REPO.matches(repo)

    private fun numbers(version: String): List<Int>? {
        val parts = version.trim().removePrefix("v").substringBefore('-').split('.')
        return parts.map { it.toIntOrNull() ?: return null }
    }

    /** Compares by numbers, so 0.10.0 is after 0.9.0. False when either is not a version. */
    fun isNewer(latest: String, current: String): Boolean {
        val a = numbers(latest) ?: return false
        val b = numbers(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun parse(json: String): Release? {
        val map = MiniJson.parseOrNull(json) as? Map<*, *> ?: return null
        val tag = map["tag_name"] as? String ?: return null
        val url = (map["html_url"] as? String)?.takeIf { it.startsWith("https://github.com/") } ?: return null
        if (numbers(tag) == null) return null
        return Release(tag.removePrefix("v"), url, (map["body"] as? String).orEmpty().take(1500))
    }

    /** Blocking: call off the main thread. */
    fun check(transport: Transport, repo: String, current: String): Result {
        if (!usable(repo)) return Result.Failed
        return try {
            val reply = transport.send(
                "GET", "https://api.github.com/repos/$repo/releases/latest",
                mapOf("Accept" to "application/vnd.github+json")
            )
            val release = if (reply.code == 200) parse(reply.text) else null
            when {
                reply.code == 404 -> Result.NoRelease
                release == null -> Result.Failed
                isNewer(release.version, current) -> Result.Newer(release)
                else -> Result.Current
            }
        } catch (e: IOException) {
            Result.Failed
        }
    }
}
