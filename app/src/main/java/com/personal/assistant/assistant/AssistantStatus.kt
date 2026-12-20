package com.personal.assistant.assistant

/** Pure part, unit-tested: does a Settings.Secure component string name our package? */
object AssistantStatus {
    /** The setting holds "package/class" (or an empty value). */
    fun isOurs(setting: String?, packageName: String): Boolean =
        !setting.isNullOrBlank() && setting.trim().substringBefore('/') == packageName
}
