package com.personal.assistant

import com.personal.assistant.features.CalendarEdit
import com.personal.assistant.features.CalendarEditor
import com.personal.assistant.features.CalendarItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarEditTest {
    private val now = ZonedDateTime.of(2026, 12, 24, 9, 0, 0, 0, ZoneId.of("UTC"))
    private fun item(id: Long, title: String, recurring: Boolean = false) =
        CalendarItem(id, title, now.plusDays(3).toInstant().toEpochMilli(), now.plusDays(3).plusHours(1).toInstant().toEpochMilli(), false, recurring)

    private fun edit(vararg items: CalendarItem) = CalendarEdit(object : CalendarEditor {
        override fun hasRead() = true
        override fun hasWrite() = true
        override fun find(fromMillis: Long, toMillis: Long) = items.toList()
        override fun delete(id: Long) = true
        override fun move(id: Long, begin: Long, end: Long) = true
    }) { now }

    @Test fun deleteAsksFirst() {
        val c = edit(item(1, "الطبيب")).plan("احذف موعد الطبيب") as CalendarEdit.Command.Ask
        assertEquals(1L, c.item.id)
        assertNull(c.begin)
    }

    @Test fun ambiguousAndRepeatingAreRefused() {
        assertTrue(edit(item(1, "team a"), item(2, "team b")).plan("delete event team") is CalendarEdit.Command.Say)
        assertTrue(edit(item(1, "gym", true)).plan("delete event gym") is CalendarEdit.Command.Say)
    }

    @Test fun otherTextIsIgnored() {
        assertNull(edit().plan("احذف ملاحظة الطبيب"))
    }
}
