package com.personal.assistant

import com.personal.assistant.net.HttpReply
import com.personal.assistant.net.Keys
import com.personal.assistant.net.Remote
import com.personal.assistant.net.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteTest {
    private val sent = mutableListOf<String>()
    private val map = hashMapOf(Keys.ONLINE to "1", Keys.PC_URL to "https://pc.tail1.ts.net/v1", Keys.PC_CONTROL to "abc")
    private val keys = object : Keys {
        override fun get(id: String) = map[id].orEmpty()
        override fun set(id: String, value: String) { map[id] = value }
    }
    private val remote = Remote(object : Transport {
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpReply {
            sent.add(url + " " + headers["Authorization"])
            return HttpReply(200, """{"id":"1","question":"q","exact":"e","approve":true}""")
        }
    }, keys)

    @Test fun asksWithTheControlKey() {
        assertTrue(remote.ask("open chrome").mayApprove)
        assertEquals("https://pc.tail1.ts.net/v1/remote/ask Bearer abc", sent.single())
    }

    @Test fun neverSendsTheKeyElsewhere() {
        map[Keys.PC_URL] = "https://example.com/v1"
        assertTrue(runCatching { remote.ask("x") }.exceptionOrNull() is Remote.Refused)
        assertTrue(sent.isEmpty())
    }
}
