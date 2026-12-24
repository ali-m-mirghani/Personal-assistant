package com.personal.assistant

import com.personal.assistant.actions.DeviceCommand
import com.personal.assistant.features.Amounts
import com.personal.assistant.features.BreakTracker
import com.personal.assistant.features.FontFiles
import com.personal.assistant.features.QuietHours
import com.personal.assistant.features.VoiceConfirm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComfortTest {
    @Test fun voiceAnswers() {
        assertEquals(true, VoiceConfirm.answer("نعم."))
        assertEquals(false, VoiceConfirm.answer("Cancel"))
        assertNull(VoiceConfirm.answer("نعم أرسلها"))
        assertFalse(VoiceConfirm.allows(DeviceCommand.Dial("249", null, true)))
        assertTrue(VoiceConfirm.allows(DeviceCommand.SetTimer(60, "t")))
        assertFalse(VoiceConfirm.allows("delete_item"))
        assertFalse(VoiceConfirm.allows("send_whatsapp_message"))
    }

    @Test fun quietHoursMayCrossMidnight() {
        assertTrue(QuietHours.contains(23, 22, 7))
        assertTrue(QuietHours.contains(6, 22, 7))
        assertFalse(QuietHours.contains(7, 22, 7))
        assertFalse(QuietHours.contains(12, 9, 9))
    }

    @Test fun breakAfterOneSitting() {
        val t = BreakTracker()
        val minute = 60_000L
        var now = 1_000_000L
        assertFalse(t.activity(now, 10))
        repeat(2) { now += 4 * minute; assertFalse(t.activity(now, 10)) }
        now += 4 * minute
        assertTrue(t.activity(now, 10))
        now += 20 * minute
        assertFalse(t.activity(now, 10))
    }

    @Test fun amountsAreHidden() {
        assertEquals("صرفت اليوم: •••\n• ••• — قهوة", Amounts.hide("صرفت اليوم: 50\n• 50 — قهوة"))
        assertEquals("سجّلت ••• على قهوة.", Amounts.hide("سجّلت 50.5 على قهوة."))
        assertEquals("i spent ••• on coffee", Amounts.hide("i spent 50 on coffee"))
        assertEquals("••• — coffee", Amounts.hide("50 — coffee"))
        assertEquals("اضبط منبه الساعة 7", Amounts.hide("اضبط منبه الساعة 7"))
    }

    @Test fun fontHeader() {
        assertTrue(FontFiles.looksLikeFont(byteArrayOf(0, 1, 0, 0)))
        assertTrue(FontFiles.looksLikeFont("OTTO".toByteArray()))
        assertFalse(FontFiles.looksLikeFont("PK\u0003\u0004".toByteArray()))
    }
}
