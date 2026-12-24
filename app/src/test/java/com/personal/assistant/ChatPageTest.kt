package com.personal.assistant

import com.personal.assistant.features.ChatPage
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatPageTest {
    @Test fun aShortChatIsShownWhole() {
        assertEquals(7, ChatPage.shown(7, 1))
        assertEquals(6, ChatPage.row(7, 1, 6))
    }

    @Test fun aLongChatGrowsByPagesToItsStart() {
        assertEquals(100, ChatPage.shown(250, 1))
        assertEquals(100, ChatPage.row(250, 1, 99))
        assertEquals(200, ChatPage.shown(250, 2))
        assertEquals(250, ChatPage.shown(250, 3))
        assertEquals(249, ChatPage.row(250, 3, 249))
    }
}
