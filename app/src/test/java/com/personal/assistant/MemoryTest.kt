package com.personal.assistant

import com.personal.assistant.memory.MemoryCommand
import com.personal.assistant.memory.MemoryRules
import com.personal.assistant.memory.PersonalMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MemoryTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun parsesBothLanguages() {
        assertEquals(MemoryCommand.Remember("أمي", "فاطمة علي"), MemoryRules.parse("تذكر أن أمي هي فاطمة علي"))
        assertEquals(MemoryCommand.Remember("my boss", "John"), MemoryRules.parse("remember that my boss is John."))
        assertEquals(MemoryCommand.Forget("أمي"), MemoryRules.parse("انسى أمي"))
        assertEquals(MemoryCommand.ListAll, MemoryRules.parse("ماذا تتذكر؟"))
    }

    @Test fun ordinaryCommandsAreNotTaken() {
        assertNull(MemoryRules.parse("ذكرني أن أتصل بأمي"))
        assertNull(MemoryRules.parse("remember to call mom"))
        assertNull(MemoryRules.parse("اتصل بأمي"))
    }

    @Test fun resolvesPrefixedFormsAndForgets() {
        val memory = PersonalMemory(tmp.newFile("memory.txt"))
        memory.remember("أمي", "فاطمة")
        memory.remember("mom", "Fatima")
        assertEquals("فاطمة", memory.resolve("بأمي"))
        assertEquals("فاطمة", memory.resolve("لامي"))
        assertEquals("Fatima", memory.resolve("my mom"))
        assertNull(memory.resolve("أحمد"))
        assertEquals(true, memory.forget("أمي"))
        assertNull(memory.resolve("أمي"))
    }
}
