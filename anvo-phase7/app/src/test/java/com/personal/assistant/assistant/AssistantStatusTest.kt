package com.personal.assistant.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantStatusTest {
    private val pkg = "com.personal.assistant"

    @Test fun componentOfOurPackage() =
        assertTrue(AssistantStatus.isOurs("com.personal.assistant/com.personal.assistant.assistant.CustomVoiceInteractionService", pkg))
    @Test fun bareOurPackage() = assertTrue(AssistantStatus.isOurs("com.personal.assistant", pkg))
    @Test fun otherAssistant() = assertFalse(AssistantStatus.isOurs("com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService", pkg))
    @Test fun similarPackageIsNotOurs() = assertFalse(AssistantStatus.isOurs("com.personal.assistant.other/Foo", pkg))
    @Test fun nullAndEmpty() {
        assertFalse(AssistantStatus.isOurs(null, pkg))
        assertFalse(AssistantStatus.isOurs("", pkg))
        assertFalse(AssistantStatus.isOurs("  ", pkg))
    }
    @Test fun surroundingSpacesTolerated() = assertTrue(AssistantStatus.isOurs("  com.personal.assistant/X ", pkg))
}
