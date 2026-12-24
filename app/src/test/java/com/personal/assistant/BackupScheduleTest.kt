package com.personal.assistant

import com.personal.assistant.data.BackupSchedule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupScheduleTest {
    @Test fun weekly() {
        assertTrue(BackupSchedule.due(0, 100))
        assertFalse(BackupSchedule.due(100, 106))
        assertTrue(BackupSchedule.due(100, 107))
    }
}
