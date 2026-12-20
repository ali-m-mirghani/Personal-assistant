package com.personal.assistant.actions

enum class LaunchResult { OPENED_APP, OPENED_BROWSER, FAILED }

/** The only door to WhatsApp. Tests and the ViewModel depend on this interface, not on Android. */
interface WhatsAppLauncher {
    fun openWhatsAppChat(international: String, text: String, business: Boolean): LaunchResult
    fun shareTextToWhatsApp(text: String, business: Boolean): LaunchResult
}
