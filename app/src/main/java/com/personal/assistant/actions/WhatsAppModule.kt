package com.personal.assistant.actions

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Opens WhatsApp with the message already typed. It never sends: the user presses Send inside
 * WhatsApp. No accessibility services, no click injection (section 9 of SPEC.md).
 */
class WhatsAppModule(context: Context) : WhatsAppLauncher {
    private val app = context.applicationContext

    override fun openWhatsAppChat(international: String, text: String, business: Boolean): LaunchResult {
        val uri = Uri.parse(WhatsAppLinks.chatUrl(international, text))
        for (pkg in WhatsAppLinks.packagesFor(business)) {
            if (start(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))) return LaunchResult.OPENED_APP
        }
        return if (start(Intent(Intent.ACTION_VIEW, uri))) LaunchResult.OPENED_BROWSER else LaunchResult.FAILED
    }

    /** Opens WhatsApp's own contact chooser with the text ready (no number needed). */
    override fun shareTextToWhatsApp(text: String, business: Boolean): LaunchResult {
        for (pkg in WhatsAppLinks.packagesFor(business)) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(pkg)
            if (start(send)) return LaunchResult.OPENED_APP
        }
        return LaunchResult.FAILED
    }

    private fun start(intent: Intent): Boolean = try {
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: RuntimeException) { // includes SecurityException
        false
    }
}
