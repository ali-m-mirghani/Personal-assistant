package com.personal.assistant

import com.personal.assistant.ai.CloudQuestion
import com.personal.assistant.net.HttpReply
import com.personal.assistant.net.Keys
import com.personal.assistant.net.Plan
import com.personal.assistant.net.Services
import com.personal.assistant.net.Transport
import com.personal.assistant.net.Watches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class CloudReviewTest {
    private val sent = ArrayList<String>()
    private val transport = object : Transport {
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpReply {
            sent.add(body.orEmpty())
            return HttpReply(200, """{"choices":[{"message":{"content":"Write to [email 1]."}}]}""")
        }
    }
    private val keys = object : Keys {
        val map = hashMapOf(Keys.ONLINE to "1", Keys.CLOUD to "1", Keys.CLOUD_KEY to "k")
        override fun get(id: String) = map[id].orEmpty()
        override fun set(id: String, value: String) { map[id] = value }
    }
    private val services = Services(transport, keys, Watches(Files.createTempDirectory("w").toFile()))

    @Test fun sendsOnlyWhatWasShownAndRestoresTheReply() {
        val draft = services.draft("how do I write to a@b.com politely", false).first!!
        assertEquals("how do I write to [email 1] politely", draft.scan.masked)
        assertTrue(sent.isEmpty())
        val plan = services.send(draft, draft.scan.masked).second as Plan.Fetch
        assertEquals("Write to a@b.com.", plan.run())
        assertFalse("a@b.com" in sent.single())
    }

    @Test fun somethingPrivateTypedOnTheCardIsShownAgain() {
        val draft = services.draft("what is a good greeting", false).first!!
        val (again, plan) = services.send(draft, "what is a good greeting for x@y.com")
        assertNull(plan)
        assertEquals("what is a good greeting for [email 1]", again!!.scan.masked)
        assertTrue(sent.isEmpty())
    }

    @Test fun aSecretIsNeverOffered() {
        val (draft, refused) = services.draft("is my password: hunter22 strong", false)
        assertNull(draft)
        assertNotNull(refused)
    }

    @Test fun whichMessagesAreQuestions() {
        listOf("ما هو المطر الحمضي", "كيف تعمل الطائرة؟", "why is the sky blue", "اشرح لي الجاذبية")
            .forEach { assertTrue(it, CloudQuestion.matches(it)) }
        listOf("كيف حالك", "how are you", "كم الساعة الآن", "what is in my notes", "ما هي مهامي اليوم", "انا تعبان اليوم", "h r u")
            .forEach { assertFalse(it, CloudQuestion.matches(it)) }
    }
}
