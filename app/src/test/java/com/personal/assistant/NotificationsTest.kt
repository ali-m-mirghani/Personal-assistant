package com.personal.assistant

import com.personal.assistant.notify.NotificationFormatter
import com.personal.assistant.notify.NotificationItem
import com.personal.assistant.notify.NotificationRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationsTest {
    @Test fun onlyExplicitRequestsMatch() {
        assertTrue(NotificationRules.matches("اقرأ الإشعارات"))
        assertTrue(NotificationRules.matches("Read my notifications."))
        assertTrue(!NotificationRules.matches("افتح الإشعارات"))
    }

    @Test fun newestFirstWithoutEmptyOrRepeated() {
        val items = listOf(
            NotificationItem("A", "old", "x", 1), NotificationItem("B", "new", "", 3),
            NotificationItem("C", "", "", 4), NotificationItem("B", "new", "", 2)
        )
        assertEquals(listOf("B — new", "A — old: x"), NotificationFormatter.lines(items))
    }
}
