package com.personal.assistant.assistant

import android.service.voice.VoiceInteractionService

/**
 * Registers Anvo as a digital assistant. The system binds it once the user picks Anvo as the
 * default assistant. It does no work itself: the session opens the chat screen.
 */
class CustomVoiceInteractionService : VoiceInteractionService()
