package com.personal.assistant

import com.personal.assistant.files.KeyLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyLockTest {
    @Test fun onlyTheSameKeyOpens() {
        val key = "a".repeat(80)
        val locked = KeyLock.lock(key, "سر\nsecond line")
        assertEquals("سر\nsecond line", KeyLock.open(key, locked))
        assertNull(KeyLock.open(key + "b", locked))
        assertNull(KeyLock.open(key, locked.dropLast(6)))
    }
}
