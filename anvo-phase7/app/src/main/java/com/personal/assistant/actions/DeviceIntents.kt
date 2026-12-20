package com.personal.assistant.actions

/**
 * One way to start an Activity, as plain data. [DeviceActions] turns it into a real Intent;
 * tests read the data directly. Extras are Int, Long, Boolean, String or List of Int.
 */
data class IntentSpec(
    val action: String,
    val data: String? = null,
    val extras: Map<String, Any> = emptyMap(),
    val pkg: String? = null
)

/** The official intent recipes (section 5, phase 5 of SPEC.md). No accessibility, no click injection. */
object DeviceIntents {
    const val ACTION_DIAL = "android.intent.action.DIAL"
    const val ACTION_CALL = "android.intent.action.CALL"
    const val ACTION_VIEW = "android.intent.action.VIEW"
    const val ACTION_INSERT = "android.intent.action.INSERT"
    const val ACTION_SET_ALARM = "android.intent.action.SET_ALARM"
    const val ACTION_SET_TIMER = "android.intent.action.SET_TIMER"

    const val EXTRA_ALARM_HOUR = "android.intent.extra.alarm.HOUR"
    const val EXTRA_ALARM_MINUTES = "android.intent.extra.alarm.MINUTES"
    const val EXTRA_ALARM_MESSAGE = "android.intent.extra.alarm.MESSAGE"
    const val EXTRA_ALARM_DAYS = "android.intent.extra.alarm.DAYS"
    const val EXTRA_ALARM_SKIP_UI = "android.intent.extra.alarm.SKIP_UI"
    const val EXTRA_ALARM_LENGTH = "android.intent.extra.alarm.LENGTH"

    const val PANEL_WIFI = "android.settings.panel.action.WIFI"
    const val PANEL_INTERNET = "android.settings.panel.action.INTERNET_CONNECTIVITY"
    const val PANEL_VOLUME = "android.settings.panel.action.VOLUME"
    const val SETTINGS_WIFI = "android.settings.WIFI_SETTINGS"
    const val SETTINGS_WIRELESS = "android.settings.WIRELESS_SETTINGS"
    const val SETTINGS_SOUND = "android.settings.SOUND_SETTINGS"

    const val CALENDAR_EVENTS_URI = "content://com.android.calendar/events"
    const val EXTRA_EVENT_TITLE = "title"
    const val EXTRA_EVENT_BEGIN = "beginTime"
    const val EXTRA_EVENT_END = "endTime"
    const val EXTRA_EVENT_LOCATION = "eventLocation"

    const val MAPS_PACKAGE = "com.google.android.apps.maps"

    /** Settings.Panel exists from Android 10 (API 29). */
    const val PANEL_MIN_SDK = 29

    fun dial(international: String): IntentSpec = IntentSpec(ACTION_DIAL, "tel:+$international")

    fun call(international: String): IntentSpec = IntentSpec(ACTION_CALL, "tel:+$international")

    fun alarm(c: DeviceCommand.SetAlarm): IntentSpec {
        val extras = LinkedHashMap<String, Any>()
        extras[EXTRA_ALARM_HOUR] = c.hour
        extras[EXTRA_ALARM_MINUTES] = c.minute
        extras[EXTRA_ALARM_MESSAGE] = c.label
        extras[EXTRA_ALARM_SKIP_UI] = true
        if (c.days.isNotEmpty()) extras[EXTRA_ALARM_DAYS] = c.days
        return IntentSpec(ACTION_SET_ALARM, null, extras)
    }

    fun timer(c: DeviceCommand.SetTimer): IntentSpec = IntentSpec(
        ACTION_SET_TIMER,
        null,
        mapOf(
            EXTRA_ALARM_LENGTH to c.seconds,
            EXTRA_ALARM_MESSAGE to c.label,
            EXTRA_ALARM_SKIP_UI to true
        )
    )

    /** Intents to try in order. Before API 29 only the older full settings screens exist. */
    fun settingsPanel(panel: String, sdk: Int): List<IntentSpec> {
        val older = when (panel) {
            "wifi" -> SETTINGS_WIFI
            "internet" -> SETTINGS_WIRELESS
            "volume" -> SETTINGS_SOUND
            else -> return emptyList()
        }
        if (sdk < PANEL_MIN_SDK) return listOf(IntentSpec(older))
        val modern = when (panel) {
            "wifi" -> PANEL_WIFI
            "internet" -> PANEL_INTERNET
            else -> PANEL_VOLUME
        }
        return listOf(IntentSpec(modern), IntentSpec(older))
    }

    /** google.navigation:q=<place> in the Maps app, then the same address as a geo link for any maps app. */
    fun navigate(destination: String): List<IntentSpec> {
        val q = WhatsAppLinks.encode(destination)
        return listOf(
            IntentSpec(ACTION_VIEW, "google.navigation:q=$q", pkg = MAPS_PACKAGE),
            IntentSpec(ACTION_VIEW, "google.navigation:q=$q"),
            IntentSpec(ACTION_VIEW, "geo:0,0?q=$q")
        )
    }

    fun event(c: DeviceCommand.CreateEvent): IntentSpec {
        val extras = LinkedHashMap<String, Any>()
        extras[EXTRA_EVENT_TITLE] = c.title
        extras[EXTRA_EVENT_BEGIN] = c.startMillis
        extras[EXTRA_EVENT_END] = c.endMillis
        val place = c.location
        if (!place.isNullOrBlank()) extras[EXTRA_EVENT_LOCATION] = place
        return IntentSpec(ACTION_INSERT, CALENDAR_EVENTS_URI, extras)
    }
}
