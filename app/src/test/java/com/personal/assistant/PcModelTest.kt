package com.personal.assistant

import com.personal.assistant.net.HttpReply
import com.personal.assistant.net.Keys
import com.personal.assistant.net.OwnAddress
import com.personal.assistant.net.Services
import com.personal.assistant.net.Transport
import com.personal.assistant.net.Watches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.nio.file.Files

class PcModelTest {
    private val sent = ArrayList<Pair<String, String>>()
    private var down = false
    private var bearer = ""
    private val transport = object : Transport {
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpReply {
            if (down) throw IOException("off")
            sent.add(url to body.orEmpty())
            bearer = headers["Authorization"].orEmpty()
            return HttpReply(200, """{"choices":[{"message":{"content":"hello"}}]}""")
        }
    }
    private val keys = object : Keys {
        val map = hashMapOf(Keys.ONLINE to "1", Keys.PC_URL to "https://pc.tail1.ts.net/v1")
        override fun get(id: String) = map[id].orEmpty()
        override fun set(id: String, value: String) { map[id] = value }
    }
    private val services = Services(transport, keys, Watches(Files.createTempDirectory("w").toFile()))

    @Test fun goesToTheComputerAsWritten() {
        assertEquals("hello", services.askPc("mail a@b.com", emptyList(), false))
        assertEquals("https://pc.tail1.ts.net/v1/chat/completions", sent.single().first)
        assertTrue("a@b.com" in sent.single().second)
    }

    @Test fun sendsTheComputersKeyWhenThereIsOne() {
        services.askPc("hi", emptyList(), false)
        assertEquals("Bearer local", bearer)
        keys.set(Keys.PC_KEY, " abc123 ")
        services.askPc("hi", emptyList(), false)
        assertEquals("Bearer abc123", bearer)
    }

    @Test fun givesTheAnswerAsItIsWritten() {
        var lines = listOf(
            """data: {"choices":[{"delta":{"role":"assistant","content":null}}]}""", "",
            """data: {"choices":[{"delta":{"content":"hel"}}]}""", """data: {"choices":[{"delta":{"content":"lo"}}]}""", "data: [DONE]"
        )
        val streaming = object : Transport {
            override fun send(method: String, url: String, headers: Map<String, String>, body: String?) =
                HttpReply(200, lines.joinToString("\n"))
        }
        val services = Services(streaming, keys, Watches(Files.createTempDirectory("w").toFile()))
        val parts = ArrayList<String>()
        assertEquals("hello", services.askPc("hi", emptyList(), false, { parts.add(it) }))
        assertEquals(listOf("hel", "hello"), parts)
        // Broken off before the end.
        lines = lines.dropLast(1)
        assertNull(services.askPc("hi", emptyList(), false, { }))
        // A server that does not stream.
        lines = listOf("""{"choices":[{"message":{"content":"whole"}}]}""")
        assertEquals("whole", services.askPc("hi", emptyList(), false, { }))
    }

    @Test fun silentComputerAndOfflineGiveNull() {
        down = true
        assertNull(services.askPc("hi", emptyList(), false))
        down = false
        keys.set(Keys.ONLINE, "")
        assertNull(services.askPc("hi", emptyList(), false))
        assertTrue(sent.isEmpty())
    }

    @Test fun onlyOwnAddresses() {
        listOf("https://pc.tail1.ts.net/v1", "https://192.168.1.5:11434/v1", "https://100.101.2.3/v1", "https://pc.local/v1")
            .forEach { assertTrue(it, OwnAddress.accepts(it)) }
        listOf("", "https://api.groq.com/openai/v1", "http://192.168.1.5/v1", "https://8.8.8.8/v1", "https://10.evil.com/v1",
            "https://api.groq.com@192.168.1.5/v1", "https://192.168.1.5\\@evil.com/v1", "https://evil.com#@192.168.1.5")
            .forEach { assertFalse(it, OwnAddress.accepts(it)) }
    }
}
