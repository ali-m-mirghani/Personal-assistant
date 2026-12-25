package com.personal.assistant

import com.personal.assistant.features.AnvoTongue
import org.junit.Assert.assertEquals
import org.junit.Test

class AnvoTongueTest {
    init { com.personal.assistant.features.Extras.read = { true } }

    @Test fun whatIsWrittenReadsBack() {
        for (text in listOf("مرحباً يا أنفو، الساعة 5!\nإلى اللقاء", "hello anvo, see you at 5"))
            assertEquals(text, AnvoTongue.decode(AnvoTongue.encode(text)))
        assertEquals("مرحبا", AnvoTongue.reply("فك لسان أنفو: " + AnvoTongue.encode("مرحبا")))
    }
}
