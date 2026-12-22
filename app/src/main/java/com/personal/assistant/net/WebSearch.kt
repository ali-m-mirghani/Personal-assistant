package com.personal.assistant.net

import com.personal.assistant.data.MiniJson
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset

/** The web search services Anvo can use. Free allowances differ and change; see each service's page. */
enum class SearchProvider(val title: String, val keyId: String) {
    TAVILY("Tavily", Keys.SEARCH_KEY),
    EXA("Exa", Keys.EXA_KEY),
    BRAVE("Brave", Keys.BRAVE_KEY),
    SERPER("Serper", Keys.SERPER_KEY),
}

data class SearchHit(val title: String, val snippet: String, val url: String)

/** [failed] lists the services that were tried first and did not answer. */
data class SearchResult(val hits: List<SearchHit>, val provider: SearchProvider, val failed: List<SearchProvider>)

/**
 * Searches with the first service that answers. Order: the user's choice, then the others that have a key.
 * A service that reported an empty balance or a rate limit is remembered and tried last until it recovers.
 */
class WebSearch(
    private val transport: Transport,
    private val keyOf: (SearchProvider) -> String,
    private val setting: (String) -> String = { "" },
    private val save: (String, String) -> Unit = { _, _ -> },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun order(): List<SearchProvider> {
        val chosen = SearchProvider.entries.firstOrNull { it.name == setting(Keys.SEARCH_PROVIDER) }
        val ready = SearchProvider.entries.filter { keyOf(it).isNotBlank() }
        val first = ready.filter { it == chosen }
        if (first.isNotEmpty() && setting(Keys.SEARCH_NO_FALLBACK) == "1") return first
        val all = first + ready.filter { it != chosen }
        return all.sortedBy { if (coolUntil(it) > clock()) 1 else 0 } // stable: keeps the order otherwise
    }

    private fun coolUntil(p: SearchProvider) = setting(COOL + p.name).toLongOrNull() ?: 0

    /** Null when no service has a key. Throws the last failure when none answered. */
    fun search(query: String): SearchResult? {
        val failed = mutableListOf<SearchProvider>()
        var last: Exception? = null
        for (p in order()) {
            try {
                val hits = ask(p, keyOf(p).trim(), query)
                save(COOL + p.name, "")
                return SearchResult(hits, p, failed)
            } catch (e: HttpStatusException) {
                val wait = when (e.code) {
                    402, 432, 433 -> nextMonth() - clock() // the balance is used up
                    429 -> 10 * 60_000L
                    else -> 0L
                }
                if (wait > 0) save(COOL + p.name, (clock() + wait).toString())
                last = e
            } catch (e: IOException) {
                last = e
            } catch (e: RuntimeException) {
                last = e
            }
            failed += p
        }
        last?.let { throw it }
        return null
    }

    /** Free balances are monthly: try again from the first of the next month. */
    private fun nextMonth(): Long = Instant.ofEpochMilli(clock()).atZone(ZoneOffset.UTC).toLocalDate()
        .withDayOfMonth(1).plusMonths(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun map(v: Any?) = v as? Map<*, *> ?: emptyMap<Any?, Any?>()
    private fun list(v: Any?) = v as? List<*> ?: emptyList<Any?>()

    private fun call(method: String, url: String, headers: Map<String, String>, body: String?): Map<*, *> {
        val reply = transport.send(method, url, headers, body)
        if (reply.code !in 200..299) throw HttpStatusException(reply.code)
        return map(MiniJson.parse(reply.text))
    }

    private fun hits(items: Any?, url: String, snippet: (Map<*, *>) -> Any?): List<SearchHit> = list(items).map { map(it) }
        .map { SearchHit(it["title"] as? String ?: "", (snippet(it) as? String).orEmpty(), it[url] as? String ?: "") }

    private fun ask(p: SearchProvider, key: String, query: String): List<SearchHit> = when (p) {
        SearchProvider.TAVILY -> hits(
            call("POST", "https://api.tavily.com/search", mapOf("Authorization" to "Bearer $key"),
                MiniJson.stringify(mapOf("query" to query, "max_results" to 5L)))["results"], "url"
        ) { it["content"] }
        SearchProvider.EXA -> hits(
            call("POST", "https://api.exa.ai/search", mapOf("x-api-key" to key),
                MiniJson.stringify(mapOf("query" to query, "numResults" to 5L, "contents" to mapOf("highlights" to true))))["results"],
            "url"
        ) { list(it["highlights"]).firstOrNull() }
        SearchProvider.BRAVE -> hits(
            map(call("GET", "https://api.search.brave.com/res/v1/web/search?count=5&q=" + encode(query),
                mapOf("X-Subscription-Token" to key, "Accept" to "application/json"), null)["web"])["results"], "url"
        ) { it["description"] }
        SearchProvider.SERPER -> hits(
            call("POST", "https://google.serper.dev/search", mapOf("X-API-KEY" to key),
                MiniJson.stringify(mapOf("q" to query, "num" to 5L)))["organic"], "link"
        ) { it["snippet"] }.take(5)
    }

    private companion object {
        const val COOL = "cool_"
    }
}
