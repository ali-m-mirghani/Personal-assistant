package com.personal.assistant.actions

import org.junit.Assert.assertEquals
import org.junit.Test

class WhatsAppLinksTest {
    @Test fun plainText() = assertEquals("https://wa.me/201012345678?text=hello", WhatsAppLinks.chatUrl("201012345678", "hello"))
    @Test fun spacesEncoded() = assertEquals("good%20evening", WhatsAppLinks.encode("good evening"))
    @Test fun arabicUtf8() = assertEquals("%D9%85%D8%B3%D8%A7%D8%A1%20%D8%A7%D9%84%D8%AE%D9%8A%D8%B1", WhatsAppLinks.encode("مساء الخير"))
    @Test fun reservedCharactersEncoded() = assertEquals("a%26b%3Dc%3Fd%23e%2Bf%2Fg%25", WhatsAppLinks.encode("a&b=c?d#e+f/g%"))
    @Test fun safeCharactersKept() = assertEquals("a-b_c.d!e~f*g'h(i)", WhatsAppLinks.encode("a-b_c.d!e~f*g'h(i)"))
    @Test fun newlineEncoded() = assertEquals("a%0Ab", WhatsAppLinks.encode("a\nb"))
    @Test fun emojiEncoded() = assertEquals("%F0%9F%99%82", WhatsAppLinks.encode("🙂"))
    @Test fun emptyTextHasNoQuery() = assertEquals("https://wa.me/201012345678", WhatsAppLinks.chatUrl("201012345678", ""))
    @Test fun packageOrder() {
        assertEquals(listOf("com.whatsapp", "com.whatsapp.w4b"), WhatsAppLinks.packagesFor(false))
        assertEquals(listOf("com.whatsapp.w4b", "com.whatsapp"), WhatsAppLinks.packagesFor(true))
    }
}
