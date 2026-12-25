package com.personal.assistant

import com.personal.assistant.net.HttpReply
import com.personal.assistant.net.Keys
import com.personal.assistant.net.Mcp
import com.personal.assistant.net.Plan
import com.personal.assistant.net.Services
import com.personal.assistant.net.Transport
import com.personal.assistant.net.Watches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class ServicesTest {
    private class Fake(var answer: (String) -> HttpReply = { HttpReply(200, "{}") }) : Transport {
        val sent = ArrayList<Triple<String, String, String>>()
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpReply {
            sent.add(Triple(method, url, body.orEmpty()))
            return answer(body.orEmpty())
        }
    }

    private class Memory(vararg pairs: Pair<String, String>) : Keys {
        val map = hashMapOf(*pairs)
        override fun get(id: String) = map[id].orEmpty()
        override fun set(id: String, value: String) { map[id] = value }
    }

    private fun services(fake: Fake, keys: Keys) =
        Services(fake, keys, Watches(Files.createTempDirectory("w").toFile()))

    private fun full() = Memory(
        Keys.ONLINE to "1", Keys.CLOUD to "1", Keys.CLOUD_KEY to "k", Keys.TELEGRAM_TOKEN to "t", Keys.TELEGRAM_CHAT to "5",
        Keys.HA_URL to "https://ha.example", Keys.HA_TOKEN to "h", Keys.GITHUB_TOKEN to "g", Keys.GITHUB_REPO to "a/b",
        Keys.NOTION_TOKEN to "n", Keys.NOTION_PAGE to "p", Keys.MCP_URL to "https://m.example/mcp",
        Keys.GOOGLE_URL to "https://script.example/exec", Keys.GOOGLE_SECRET to "s"
    )

    @Test fun writesWaitForTheCardAndSendNothingBefore() {
        val fake = Fake()
        val services = services(fake, full())
        for (text in listOf(
            "أرسل تلغرام: مرحبا", "create issue: bug", "add to notion: x", "turn off home light.hall",
            "mcp echo {\"a\":1}", "send email to a@b.com: hi | there", "add to google calendar: x | 2026-12-23 15:00",
            "watch https://a.example price"
        )) assertTrue(text, services.plan(text) is Plan.Ask)
        assertTrue(fake.sent.isEmpty())
    }

    @Test fun nothingWhenOffline() {
        val fake = Fake()
        val keys = full().also { it.set(Keys.ONLINE, "") }
        val services = services(fake, keys)
        for (text in listOf("github issues", "بريدي", "ask cloud: hi", "أرسل تلغرام: مرحبا")) {
            assertTrue(text, services.plan(text) is Plan.Say)
        }
        assertTrue(fake.sent.isEmpty())
    }

    @Test fun ordinaryCommandsAreLeftAlone() {
        val services = services(Fake(), full())
        for (text in listOf("اتصل بأمي", "شغل المصباح", "turn off the flashlight", "ترجمة", "watch a movie", "ابحث عن أحمد")) {
            assertNull(text, services.plan(text))
        }
    }

    @Test fun confirmedTelegramIsSent() {
        val fake = Fake()
        val services = services(fake, full())
        val ask = services.plan("send telegram: hello") as Plan.Ask
        assertEquals(com.personal.assistant.lang.Marks.done, services.execute(ask.call))
        assertEquals("https://api.telegram.org/bott/sendMessage", fake.sent.single().second)
    }

    @Test fun cloudNeedsItsOwnConsent() {
        val keys = full().also { it.set(Keys.CLOUD, "") }
        assertTrue(services(Fake(), keys).plan("ask cloud: hi") is Plan.Say)
        val fake = Fake { HttpReply(200, """{"choices":[{"message":{"content":"yo"}}]}""") }
        assertEquals("yo", (services(fake, full()).plan("ترجم إلى الإنجليزية: مرحبا") as Plan.Fetch).run())
    }

    @Test fun mcpSpeaksStatelessThenFallsBack() {
        val modern = Fake { HttpReply(200, "event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"tools\":[{\"name\":\"echo\",\"description\":\"d\"}]}}\n") }
        assertEquals("• echo — d", Mcp(modern, "https://m.example", "").tools())
        assertEquals(1, modern.sent.size)
        val old = Fake { body ->
            when {
                "_meta" in body -> HttpReply(400, "no session")
                "\"initialize\"" in body -> HttpReply(200, """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-11-25"}}""", mapOf("mcp-session-id" to "9"))
                else -> HttpReply(200, """{"jsonrpc":"2.0","id":1,"result":{"content":[{"type":"text","text":"ok"}]}}""")
            }
        }
        assertEquals("ok", Mcp(old, "https://m.example", "").run("echo", emptyMap<String, Any>()))
        assertEquals(4, old.sent.size)
    }

    @Test fun watchesReportOnlyChanges() {
        var page = "<p>price 10</p>"
        val fake = Fake { HttpReply(200, page) }
        val watches = Watches(Files.createTempDirectory("w").toFile())
        watches.add("https://a.example", "price", Watches.fingerprint(page, "price"))
        assertTrue(watches.check(fake).isEmpty())
        page = "<p>price 12</p>"
        assertEquals(1, watches.check(fake).size)
        assertTrue(watches.check(fake).isEmpty())
    }
}
