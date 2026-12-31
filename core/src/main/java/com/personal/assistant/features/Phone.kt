package com.personal.assistant.features

enum class Control {
    TORCH_ON, TORCH_OFF, PLAY, PAUSE, NEXT, PREVIOUS, VOLUME_UP, VOLUME_DOWN, MUTE, UNMUTE, CAMERA,
    BLUETOOTH_SETTINGS, DND_SETTINGS
}

interface Phone {
    fun perform(control: Control): Boolean
    fun batteryPercent(): Int?
    /** Free and total internal storage in bytes. */
    fun storage(): Pair<Long, Long>?
}

data class CalendarEntry(val time: String, val title: String)

interface CalendarSource {
    fun hasAccess(): Boolean
    fun openAccessSettings()
    /** Events that start or run between the two instants. */
    fun events(fromMillis: Long, toMillis: Long): List<CalendarEntry>
}
