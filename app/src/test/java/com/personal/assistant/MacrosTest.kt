package com.personal.assistant

import com.personal.assistant.features.Macros
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.ZonedDateTime

class MacrosTest {
    private val macros = Macros(Files.createTempDirectory("m").toFile()) { ZonedDateTime.parse("2026-12-20T10:00:00+02:00") }

    @Test fun savedByNameAndRunInOrder() {
        macros.plan("create command leaving: set a timer for 10 minutes; remind me tomorrow at 5 pm to call mom")
        val run = macros.plan("Leaving") as Macros.Command.Run
        assertEquals(
            listOf("remind me tomorrow at 5 pm to call mom", "set a timer for 10 minutes"), macros.ordered(run.macro.steps)
        )
    }

    @Test fun unknownStepsAreRefused() {
        assertTrue(macros.plan("create command x: tell me a joke") is Macros.Command.Say)
        assertNull(macros.plan("x"))
    }

    @Test fun deleting() {
        macros.plan("أنشئ أمر أنا خارج: مؤقت 10 دقائق")
        assertTrue(macros.plan("أنا خارج") is Macros.Command.Run)
        macros.plan("احذف أمر أنا خارج")
        assertNull(macros.plan("أنا خارج"))
    }
}
