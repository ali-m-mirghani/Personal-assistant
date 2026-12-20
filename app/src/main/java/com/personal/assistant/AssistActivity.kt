package com.personal.assistant

/**
 * Entry point for android.intent.action.ASSIST and VOICE_COMMAND. It is the same screen as
 * [MainActivity], reached from the assistant gesture or, on devices that do not run the voice
 * interaction session, from the system's assist intent (the fallback path).
 */
class AssistActivity : MainActivity()
