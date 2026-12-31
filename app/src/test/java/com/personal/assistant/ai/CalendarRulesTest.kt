package com.personal.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZonedDateTime

class CalendarRulesTest {
    private val now = ZonedDateTime.parse("2026-12-20T10:00:00+02:00") // a Sunday

    private fun check(text: String, title: String, start: String, end: String, place: String? = null) {
        val a = CalendarRules.match(text, now)?.args ?: throw AssertionError("not read: $text")
        assertEquals(text, listOf(title, "2026-12-$start:00", "2026-12-$end:00", place),
            listOf(a["title"], a["start_iso"], a["end_iso"], a["location"]))
    }

    @Test fun english() {
        check("Add a meeting with the manager tomorrow from 3 pm to 4 pm", "meeting with the manager", "21T15:00", "21T16:00")
        check("Create an event dentist appointment on Monday from 10 to 11 am", "dentist appointment", "21T10:00", "21T11:00")
        check("Schedule lunch with Sara on Friday from 1 pm to 2 pm at Nile Cafe", "lunch with Sara", "25T13:00", "25T14:00", "Nile Cafe")
        check("schedule lunch on Friday from 1 to 2 pm", "lunch", "25T13:00", "25T14:00")
        check("book a meeting tomorrow at 9:30 am", "meeting", "21T09:30", "21T10:30")
        check("add standup tomorrow from 11 to 1 pm", "standup", "21T11:00", "21T13:00")
    }

    @Test fun arabic() {
        check("أضف اجتماعاً مع المدير غداً من الساعة 3 إلى 4 عصراً", "اجتماع مع المدير", "21T15:00", "21T16:00")
        check("ضيف موعد دكتور الأسنان يوم الاثنين من 10 إلى 11 صباحاً", "موعد دكتور الأسنان", "21T10:00", "21T11:00")
    }

    @Test fun unclearSentencesAreLeftAlone() {
        for (s in listOf(
            "add a meeting tomorrow", "add a meeting from 3 pm to 4 pm", "add a meeting tomorrow at 3",
            "schedule dinner on Sunday at 8 pm", "add milk to the list", "set an alarm for 6 am",
            "what is a meeting", "create a file tomorrow", "add a meeting tomorrow from 5 pm to 4 pm",
        )) assertNull(s, CalendarRules.match(s, now))
    }

    @Test fun questionTopics() {
        assertEquals("rain", QuestionTopic.of("What is rain?"))
        assertEquals("ابن سينا", QuestionTopic.of("من هو ابن سينا؟"))
        assertEquals("المطر", QuestionTopic.of("ما هو المطر"))
        for (s in listOf("what is my password", "who is calling me", "ما هو رقم أحمد", "ما هي مواعيدي", "what is 15 times 12",
            "call mom", "how are you", "what is the time", "ما هو اسمي"))
            assertNull(s, QuestionTopic.of(s))
    }
}
