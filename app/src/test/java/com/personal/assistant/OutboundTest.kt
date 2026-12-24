package com.personal.assistant

import com.personal.assistant.net.ActionLog
import com.personal.assistant.net.CountingTransport
import com.personal.assistant.net.HttpReply
import com.personal.assistant.net.Keys
import com.personal.assistant.net.Plan
import com.personal.assistant.net.Quota
import com.personal.assistant.net.Services
import com.personal.assistant.net.Transport
import com.personal.assistant.net.Watches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class OutboundTest {
    private val sent = ArrayList<String>()
    private var page = "hello page"
    private var message = """{"content":"ok [email 1]"}"""
    private val transport = object : Transport {
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpReply {
            sent.add(url + " " + body.orEmpty())
            return HttpReply(200, if (method == "GET") page else """{"choices":[{"message":$message}]}""")
        }
    }
    private val keys = object : Keys {
        val map = hashMapOf(Keys.ONLINE to "1", Keys.CLOUD to "1", Keys.CLOUD_KEY to "k")
        override fun get(id: String) = map[id].orEmpty()
        override fun set(id: String, value: String) { map[id] = value }
    }
    private val dir = Files.createTempDirectory("out").toFile()
    private val services = Services(
        CountingTransport(transport, Quota(dir)), keys, Watches(dir), actions = ActionLog(dir), quota = Quota(dir)
    )

    @Test fun aSecretNeverLeaves() {
        assertTrue(services.plan("ask cloud: my password is hunter2") is Plan.Say)
        assertTrue(services.plan("ask cloud as is: my password is hunter2") is Plan.Say)
        assertTrue(sent.isEmpty())
    }

    @Test fun privateDetailsWaitForTheCardAndGoHidden() {
        val ask = services.plan("ask cloud: is a@b.com valid") as Plan.Ask
        assertTrue(sent.isEmpty())
        assertEquals("ok a@b.com", services.execute(ask.call))
        assertTrue(sent.single().contains("[email 1]"))
        assertTrue(!sent.single().contains("a@b.com"))
    }

    @Test fun thinkingComesBesideTheAnswer() {
        fun ask() = services.withThinking { (services.plan("ask cloud: hi") as Plan.Fetch).run() }
        for (field in listOf("reasoning", "reasoning_content")) {
            message = """{"content":"yes","$field":"because"}"""
            assertEquals("yes" to "because", ask())
        }
        message = """{"content":"<think>\nfirst\n</think>\n\nyes"}"""
        assertEquals("yes" to "first", ask())
        message = """{"content":"no thinking","reasoning":null}"""
        assertEquals("no thinking" to "", ask())
    }

    @Test fun thinkingShowsTheHiddenDetailsAgain() {
        message = """{"content":"ok","reasoning":"about [email 1]"}"""
        val card = services.plan("ask cloud: is a@b.com valid") as Plan.Ask
        assertEquals("ok" to "about a@b.com", services.withThinking { services.execute(card.call) })
    }

    @Test fun aLinkIsReadAndTruncationIsSaid() {
        page = "word ".repeat(4000)
        val out = (services.plan("https://a.example/p") as Plan.Fetch).run()
        assertTrue(out, out.contains("Read the first 8000"))
    }

    @Test fun modelThinkingQuotaAndLog() {
        services.plan("use model some/model-1")
        services.plan("thinking level high")
        assertEquals("some/model-1", keys.get(Keys.CLOUD_NAME))
        assertEquals("high", keys.get(Keys.CLOUD_EFFORT))
        (services.plan("ask cloud: hi") as Plan.Fetch).run()
        assertTrue(sent.single().contains("reasoning_effort"))
        assertTrue((services.plan("service usage") as Plan.Say).text.contains("api.groq.com: 1"))
        ActionLog(dir).add("telegram", ActionLog.Outcome.DONE, true)
        assertTrue((services.plan("action log") as Plan.Say).text.contains("telegram"))
        services.execute((services.plan("clear action log") as Plan.Ask).call)
        assertEquals("The log is empty.", (services.plan("action log") as Plan.Say).text)
    }
}
