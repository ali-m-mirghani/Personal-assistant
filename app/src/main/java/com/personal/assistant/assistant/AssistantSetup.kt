package com.personal.assistant.assistant

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/** Checks and requests the default assistant role, with settings screens as fallbacks. */
object AssistantSetup {

    fun isDefault(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                return rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
            }
        }
        return try {
            val resolver = context.contentResolver
            AssistantStatus.isOurs(Settings.Secure.getString(resolver, "assistant"), context.packageName) ||
                AssistantStatus.isOurs(Settings.Secure.getString(resolver, "voice_interaction_service"), context.packageName)
        } catch (e: Exception) {
            false
        }
    }

    /** The system dialog asking to make Anvo the assistant, or null where Android offers none. */
    fun roleRequestIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val rm = context.getSystemService(RoleManager::class.java) ?: return null
        if (!rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) || rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)) return null
        return try {
            rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
        } catch (e: Exception) {
            null
        }
    }

    /** Opens the assistant settings, falling back to wider screens. False if none could open. */
    fun openSettings(context: Context): Boolean {
        val screens = listOf(
            Settings.ACTION_VOICE_INPUT_SETTINGS,
            Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
            Settings.ACTION_SETTINGS
        )
        for (action in screens) {
            try {
                context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: ActivityNotFoundException) {
                // try the next screen
            } catch (e: SecurityException) {
                // try the next screen
            }
        }
        return false
    }
}
