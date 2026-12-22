package com.personal.assistant

import com.personal.assistant.net.HttpReply
import com.personal.assistant.net.Keys
import com.personal.assistant.net.SearchProvider
import com.personal.assistant.net.Transport
import com.personal.assistant.net.WebSearch
import org.junit.Assert.assertEquals
import org.junit.Test

class WebSearchTest {
    private val saved = HashMap<String, String>()
    private val asked = mutableListOf<String>()

    private val transport = object : Transport {
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpReply {
            asked += url.substringAfter("//").substringBefore('/')
            return if ("tavily" in url) HttpReply(432, "")
            else HttpReply(200, "{\"results\":[{\"title\":\"t\",\"url\":\"u\",\"highlights\":[\"h\"]}]}")
        }
    }

    private fun search() = WebSearch(
        transport,
        { if (it == SearchProvider.TAVILY || it == SearchProvider.EXA) "k" else "" },
        { saved[it].orEmpty() }, { k, v -> saved[k] = v }, { 1_000_000L },
    )

    @Test fun anEmptyBalanceSwitchesAndIsRemembered() {
        val first = search().search("x")!!
        assertEquals(SearchProvider.EXA, first.provider)
        assertEquals(listOf(SearchProvider.TAVILY), first.failed)
        asked.clear()
        search().search("x")
        assertEquals(listOf("api.exa.ai"), asked)
    }

    @Test fun theChosenServiceAloneWhenFallbackIsOff() {
        saved[Keys.SEARCH_PROVIDER] = "TAVILY"
        saved[Keys.SEARCH_NO_FALLBACK] = "1"
        assertEquals(listOf(SearchProvider.TAVILY), search().order())
    }
}
