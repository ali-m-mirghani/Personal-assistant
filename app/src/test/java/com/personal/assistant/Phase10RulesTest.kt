package com.personal.assistant

import com.personal.assistant.actions.AppShortcut
import com.personal.assistant.actions.InstalledApp
import com.personal.assistant.ai.DefaultRuleRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Phase10RulesTest {
    private val apps = listOf(
        InstalledApp("YouTube", "com.google.android.youtube"), InstalledApp("Spotify", "com.spotify.music")
    )

    private fun opened(text: String) = AppShortcut.match(text) { apps }?.args?.get("app_name")

    @Test fun exactNamesOpenTheApp() {
        assertEquals("YouTube", opened("يوتيوب"))
        assertEquals("Spotify", opened("play spotify"))
        assertNull(opened("play despacito"))
        assertNull(opened("مرحبا"))
    }

    @Test fun timedRemindersBecomeTimersOrAlarms() {
        val a = DefaultRuleRouter.match("remind me in 10 minutes to call mom")!!
        assertEquals("set_timer", a.name)
        assertEquals(600, a.args["seconds"])
        assertEquals("call mom", a.args["label"])
        val b = DefaultRuleRouter.match("ذكرني أن أذاكر بعد ساعة")!!
        assertEquals("set_timer", b.name)
        assertEquals("أذاكر", b.args["label"])
        assertNull(DefaultRuleRouter.match("ذكرني أن أتصل بأمي"))
    }
}
