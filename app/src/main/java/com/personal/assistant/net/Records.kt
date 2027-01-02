package com.personal.assistant.net

import com.personal.assistant.features.Lines
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Idea 23: what Anvo sent, created or changed. No message bodies; secrets are masked. */
class ActionLog(directory: File, private val clock: () -> Long = System::currentTimeMillis) {
    enum class Outcome(val ar: String, val en: String) {
        DONE("تم", "done"), OPENED("فُتح", "opened"), FAILED("فشل", "failed"), CANCELLED("أُلغي", "cancelled")
    }

    private val file = Lines(File(directory, "actions.txt"), max = MAX)

    fun add(action: String, outcome: Outcome, online: Boolean) {
        val clean = PrivacyFilter.scan(action.take(120)).let { if (it.secret) it.masked else action.take(120) }
        val line = "${clock()}\t${outcome.name}\t${if (online) 1 else 0}\t${clean.replace(Regex("[\t\r\n]+"), " ")}"
        file.save((file.all() + line).takeLast(MAX))
    }

    fun clear() = file.save(emptyList())

    /** Newest first. */
    fun show(arabic: Boolean, limit: Int = 30): String = file.all().asReversed().mapNotNull { line ->
        val p = line.split('\t')
        val outcome = Outcome.entries.firstOrNull { it.name == p.getOrNull(1) }
        val at = p[0].toLongOrNull()
        if (p.size != 4 || outcome == null || at == null) return@mapNotNull null
        val time = TIME.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
        val source = if (p[2] == "1") (if (arabic) "الإنترنت" else "online") else (if (arabic) "محلي" else "local")
        "• $time — ${p[3]} — ${if (arabic) outcome.ar else outcome.en} ($source)"
    }.take(limit).joinToString("\n")

    private companion object {
        const val MAX = 300
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")
    }
}

/** Idea 69: how often each online service was asked this month, counted on the phone. */
class Quota(directory: File, private val clock: () -> Long = System::currentTimeMillis) {
    private data class Row(val month: String, val host: String, val count: Int, val limited: Int, val left: String)

    private val file = Lines(File(directory, "quota.txt"), max = 100)

    private fun month() = Instant.ofEpochMilli(clock()).atZone(ZoneId.of("UTC")).toString().take(7)

    private fun rows() = file.all().mapNotNull { l ->
        val p = l.split('\t')
        if (p.size != 5) null else Row(p[0], p[1], p[2].toIntOrNull() ?: 0, p[3].toIntOrNull() ?: 0, p[4])
    }.filter { it.month == month() }

    /** [left] is the service's own count of remaining requests, when it says. */
    @Synchronized fun count(host: String, code: Int, left: String?) {
        val rows = rows()
        val old = rows.firstOrNull { it.host == host } ?: Row(month(), host, 0, 0, "")
        val new = old.copy(
            count = old.count + 1, limited = old.limited + if (code == 402 || code == 429) 1 else 0,
            left = left?.filter { it.isDigit() }?.take(12).orEmpty().ifEmpty { old.left }
        )
        file.save((rows.filter { it.host != host } + new).map { "${it.month}\t${it.host}\t${it.count}\t${it.limited}\t${it.left}" })
    }

    fun show(arabic: Boolean): String = rows().sortedByDescending { it.count }.joinToString("\n") {
        "• ${it.host}: ${it.count} " + (if (arabic) "طلب" else "requests") +
            (if (it.limited > 0) (if (arabic) "، رُفض للحد ${it.limited}" else ", ${it.limited} over the limit") else "") +
            (if (it.left.isNotEmpty()) (if (arabic) "، المتبقي ${it.left}" else ", ${it.left} left") else "")
    }
}

class CountingTransport(private val inner: Transport, private val quota: Quota) : Transport {
    override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpReply {
        val reply = inner.send(method, url, headers, body)
        val host = url.substringAfter("://").substringBefore('/').substringBefore('?')
        quota.count(host, reply.code, reply.headers["x-ratelimit-remaining-requests"] ?: reply.headers["x-ratelimit-remaining"])
        return reply
    }

    override fun stream(url: String, headers: Map<String, String>, body: String, line: (String) -> Boolean): Int {
        val code = inner.stream(url, headers, body, line)
        quota.count(url.substringAfter("://").substringBefore('/').substringBefore('?'), code, null)
        return code
    }
}
