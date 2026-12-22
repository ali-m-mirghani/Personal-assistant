package com.personal.assistant

import com.personal.assistant.net.Feed
import com.personal.assistant.net.HttpReply
import com.personal.assistant.net.Online
import com.personal.assistant.net.OnlineRequest
import com.personal.assistant.net.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineTest {
    private class Fake(private val answer: String) : Transport {
        val urls = ArrayList<String>()
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpReply {
            urls.add(url)
            return HttpReply(200, answer)
        }
    }

    private fun online(t: Transport, on: Boolean = true, key: String = "k") =
        Online(t, { on }, { key }, { null }, { emptyList() })

    @Test fun nothingIsSentWhenOnlineModeIsOff() {
        val fake = Fake("{}")
        val online = online(fake, on = false)
        assertTrue(online.run(online.parse("weather in Cairo")!!).contains("off"))
        assertTrue(fake.urls.isEmpty())
    }

    @Test fun offlineCommandsStayOffline() {
        val online = online(Fake(""))
        for (text in listOf("ابحث عن أحمد", "حول 5 ميل إلى كيلومتر", "اتصل بأمي", "set a timer for 5 minutes", "ما مواعيدي اليوم")) {
            assertNull(text, online.parse(text))
        }
    }

    @Test fun phrases() {
        val online = online(Fake(""))
        assertEquals(OnlineRequest.Search("أسعار الذهب", true), online.parse("ابحث في النت عن أسعار الذهب"))
        assertEquals(OnlineRequest.Weather("الخرطوم", true), online.parse("الطقس في الخرطوم اليوم"))
        assertEquals(OnlineRequest.Weather("", false), online.parse("weather"))
        assertEquals(OnlineRequest.Money(100.0, "USD", "SDG", true), online.parse("حول ١٠٠ دولار إلى جنيه سوداني"))
        assertEquals(OnlineRequest.Money(1.0, "USD", "EGP", true), online.parse("سعر الدولار مقابل الجنيه المصري"))
    }

    @Test fun answersAreRead() {
        val money = Fake("""{"date":"2026-12-22","base":"USD","quote":"EUR","rate":0.5}""")
        assertTrue(online(money).run(OnlineRequest.Money(10.0, "USD", "EUR", false)).startsWith("10 USD = 5 EUR"))
        assertEquals("https://api.frankfurter.dev/v2/rate/USD/EUR", money.urls.single())
        val search = Fake("""{"results":[{"title":"T","url":"https://a.example","content":"C"}]}""")
        assertEquals("T\nC\nhttps://a.example", online(search).run(OnlineRequest.Search("x", false)))
        assertTrue(online(search, key = "").run(OnlineRequest.Search("x", false)).contains("Tavily"))
        assertEquals(
            listOf("A & B" to "https://x.example/1"),
            Feed.items("<rss><item><title><![CDATA[A & B]]></title><link>https://x.example/1</link></item></rss>")
        )
    }
}
