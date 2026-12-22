package com.personal.assistant

import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.ai.ToolRouter
import com.personal.assistant.ai.ToolValidation
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.notify.NotificationItem
import com.personal.assistant.notify.NotificationSource
import com.personal.assistant.ui.LocalActions
import com.personal.assistant.ui.MessageBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LocalActionsTest {
    private class Fake : NotificationSource {
        var reads = 0
        override fun hasAccess() = true
        override fun current(): List<NotificationItem> {
            reads++
            return listOf(NotificationItem("App", "Title", "Text", 1))
        }
        override fun openAccessSettings() = Unit
    }

    private val file = File.createTempFile("memory", ".txt").apply { deleteOnExit() }
    private val memory = PersonalMemory(file)

    @Test fun notificationsAreNotReadBeforeConfirmation() {
        val source = Fake()
        val actions = LocalActions(memory, source)
        val step = actions.plan("read notifications") as LocalActions.Step.Confirm
        assertEquals(0, source.reads)
        assertTrue(actions.run(step.card.call) is MessageBody.NotificationList)
        assertEquals(1, source.reads)
    }

    @Test fun nothingIsForgottenBeforeConfirmation() {
        memory.remember("mom", "Fatima")
        val actions = LocalActions(memory, null)
        val step = actions.plan("forget mom") as LocalActions.Step.Confirm
        assertEquals("mom: Fatima", step.card.detail)
        assertEquals("Fatima", memory.nameOf("mom"))
        assertEquals(MessageBody.Forgotten("mom", true), actions.run(step.card.call))
        assertEquals(null, memory.nameOf("mom"))
    }

    @Test fun unknownNameNeedsNoCard() {
        val step = LocalActions(memory, null).plan("forget dad")
        assertEquals(LocalActions.Step.Answer(MessageBody.Forgotten("dad", false)), step)
    }

    @Test fun modelCannotCallLocalActions() {
        for (schema in LocalToolSchemas.all) {
            assertTrue(ToolRouter().validate(ToolCall(schema.name, emptyMap())) is ToolValidation.Invalid)
        }
    }
}
