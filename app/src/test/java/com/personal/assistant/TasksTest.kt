package com.personal.assistant

import com.personal.assistant.tasks.Task
import com.personal.assistant.tasks.TaskCommand
import com.personal.assistant.tasks.TaskRules
import com.personal.assistant.tasks.TaskScheduler
import com.personal.assistant.tasks.TaskStore
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.notify.NotificationCommand
import com.personal.assistant.notify.NotificationRules
import com.personal.assistant.ui.LocalActions
import com.personal.assistant.ui.MessageBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.time.ZonedDateTime

class TasksTest {
    // Tuesday
    private val now = ZonedDateTime.parse("2026-12-22T10:00:00+02:00")

    private class Fake : TaskScheduler {
        val scheduled = ArrayList<Task>()
        override fun schedule(task: Task) { scheduled.add(task) }
        override fun cancel(task: Task) { scheduled.remove(task) }
        override fun canNotify() = true
        override fun openNotificationSettings() = Unit
    }

    private fun temp() = File.createTempFile("task", ".txt").apply { deleteOnExit() }

    private fun add(text: String) = TaskRules.parse(text, now) as TaskCommand.Add

    @Test fun datedReminders() {
        assertEquals("2026-12-23T17:00+02:00", add("ذكّرني غداً الساعة 5 مساءً أن أتصل بأمي").at.toString())
        assertEquals("أتصل بأمي", add("ذكرني أن أتصل بأمي غدا الساعة 5 مساء").title)
        assertEquals("call mom", add("remind me tomorrow at 5 pm to call mom").title)
        assertEquals("2026-12-25T09:00+02:00", add("remind me to pay on friday at 9 am").at.toString())
        assertNull(TaskRules.parse("remind me in 10 minutes to call mom", now))
        assertNull(TaskRules.parse("ذكرني أن أتصل بأمي", now))
    }

    @Test fun nothingIsScheduledBeforeConfirmation() {
        val fake = Fake()
        val actions = LocalActions(null, null, tasks = TaskStore(temp()), scheduler = fake, clock = { now })
        val step = actions.plan("remind me tomorrow at 5 pm to call mom") as LocalActions.Step.Confirm
        assertEquals(0, fake.scheduled.size)
        actions.run(step.card.call)
        assertEquals("call mom", fake.scheduled.single().title)
    }

    @Test fun factsAreSavedAndAnswered() {
        val actions = LocalActions(PersonalMemory(temp()), null, notes = PersonalMemory(temp()))
        actions.plan("remember that my plate is 1234")
        assertEquals(
            LocalActions.Step.Answer(MessageBody.FactAnswer("my plate", "1234")),
            actions.plan("what is my plate?")
        )
        assertNull(actions.plan("what is the capital of Japan?"))
    }

    @Test fun notificationPhrases() {
        assertEquals(NotificationCommand.Read("whatsapp"), NotificationRules.parse("read whatsapp notifications"))
        assertEquals(NotificationCommand.Reply("أحمد", "أنا قادم"), NotificationRules.parse("رد على أحمد: أنا قادم"))
        assertEquals(NotificationCommand.Clear, NotificationRules.parse("امسح الإشعارات"))
    }
}
