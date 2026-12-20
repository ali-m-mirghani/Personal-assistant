package com.personal.assistant.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import com.personal.assistant.AssistActivity

/**
 * Runs when the user long-presses the power or home button. It opens [AssistActivity], which shows
 * the same chat screen as the launcher icon, and then hides the (empty) session window.
 */
class CustomVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val intent = Intent(context, AssistActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        try {
            startAssistantActivity(intent)
        } catch (e: Exception) {
            // Some devices refuse the assistant task. A plain start still opens the screen.
            try {
                context.startActivity(intent)
            } catch (e2: Exception) {
                // Nothing more to try; the launcher icon still works.
            }
        }
        hide()
    }
}
