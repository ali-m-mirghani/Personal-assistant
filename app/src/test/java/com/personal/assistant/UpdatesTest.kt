package com.personal.assistant

import com.personal.assistant.net.HttpReply
import com.personal.assistant.net.Transport
import com.personal.assistant.net.Updates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    private fun replying(code: Int, text: String) = object : Transport {
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?) = HttpReply(code, text)
    }

    private val release = """{"tag_name":"v0.25.0","html_url":"https://github.com/a/b/releases/tag/v0.25.0","body":"notes"}"""

    @Test fun versionsCompareByNumber() {
        assertTrue(Updates.isNewer("0.10.0", "0.9.0"))
        assertTrue(Updates.isNewer("v1.0", "0.24.0"))
        assertFalse(Updates.isNewer("0.24.0", "0.24.0"))
        assertFalse(Updates.isNewer("latest", "0.24.0"))
    }

    @Test fun check() {
        val newer = Updates.check(replying(200, release), "a/b", "0.24.0") as Updates.Result.Newer
        assertEquals("0.25.0", newer.release.version)
        assertEquals(Updates.Result.Current, Updates.check(replying(200, release), "a/b", "0.25.0"))
        assertEquals(Updates.Result.NoRelease, Updates.check(replying(404, ""), "a/b", "0.24.0"))
        assertEquals(Updates.Result.Failed, Updates.check(replying(200, release), "", "0.24.0"))
        assertNull(Updates.parse(release.replace("https://github.com/", "https://example.com/")))
    }
}
