package com.personal.assistant

import com.personal.assistant.files.Document
import com.personal.assistant.files.FileDesk
import com.personal.assistant.net.HttpReply
import com.personal.assistant.net.Online
import com.personal.assistant.net.OnlineRequest
import com.personal.assistant.net.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyResearchTest {
    init { com.personal.assistant.features.Extras.read = { true } }

    private val reply = """{"message":{"items":[{"title":["A <i>Solar</i> Inverter"],"DOI":"10.1/x",
        "author":[{"family":"Ali"}],"issued":{"date-parts":[[2024,1]]},"container-title":["J"]},{"title":[]}]}}"""
    private val online = Online(object : Transport {
        override fun send(method: String, url: String, headers: Map<String, String>, body: String?) = HttpReply(200, reply)
    }, { true }, { "" }, { null }, { emptyList() })

    @Test fun papersComeFromTheRecords() {
        val request = online.parse("ابحث عن أوراق علمية عن solar inverter") as OnlineRequest.Papers
        assertEquals("solar inverter", request.query)
        val text = online.run(request)
        assertTrue(text, text.contains("1. A Solar Inverter\nAli · 2024 · J\nhttps://doi.org/10.1/x"))
        assertTrue(!text.contains("2. "))
    }

    @Test fun memeSearchGivesLinks() {
        val text = online.run(online.parse("find a meme about exams")!!)
        assertTrue(text, text.contains("https://knowyourmeme.com/search?q=exams"))
    }

    @Test fun studyPhrasesAskTheCloudAboutTheFile() {
        val file = (Document.read("a.txt", "المقاومة تحد التيار".toByteArray()) as Document.Read.Ok).document
        for (phrase in listOf("ذاكر لي الملف", "اختبرني من الملف عن المقاومة", "بطاقات من الملف", "أسئلة المناقشة من الملف"))
            assertTrue(phrase, FileDesk.plan(file, phrase) is FileDesk.Reply.Cloud)
    }
}
