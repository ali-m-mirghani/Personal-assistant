package com.personal.assistant.actions

/** What the user's phone should do, fully resolved and validated. Pure data: no Android types. */
enum class DeviceKind { CALL, ALARM, TIMER, APP, PANEL, NAVIGATE, EVENT }

sealed interface DeviceCommand {
    val kind: DeviceKind

    /** [international] has no "+" or "00". [direct] means ACTION_CALL (needs CALL_PHONE), else ACTION_DIAL. */
    data class Dial(val international: String, val name: String?, val direct: Boolean) : DeviceCommand {
        override val kind: DeviceKind get() = DeviceKind.CALL
    }

    /** [days] use the java.util.Calendar numbering: 1 = Sunday ... 7 = Saturday. Empty means one time. */
    data class SetAlarm(val hour: Int, val minute: Int, val label: String, val days: List<Int>) : DeviceCommand {
        override val kind: DeviceKind get() = DeviceKind.ALARM
    }

    data class SetTimer(val seconds: Int, val label: String) : DeviceCommand {
        override val kind: DeviceKind get() = DeviceKind.TIMER
    }

    data class OpenApp(val packageName: String, val label: String) : DeviceCommand {
        override val kind: DeviceKind get() = DeviceKind.APP
    }

    /** [panel] is one of "wifi", "internet", "volume". */
    data class OpenSettingsPanel(val panel: String) : DeviceCommand {
        override val kind: DeviceKind get() = DeviceKind.PANEL
    }

    data class Navigate(val destination: String) : DeviceCommand {
        override val kind: DeviceKind get() = DeviceKind.NAVIGATE
    }

    /** Times are epoch milliseconds. */
    data class CreateEvent(
        val title: String,
        val startMillis: Long,
        val endMillis: Long,
        val location: String?
    ) : DeviceCommand {
        override val kind: DeviceKind get() = DeviceKind.EVENT
    }
}

enum class FailureReason { NO_APP, NO_HANDLER, PERMISSION_DENIED, UNKNOWN }

sealed interface ActionResult {
    /** [fallback] is true when the first choice was unavailable and another way was used. */
    data class Success(val fallback: Boolean = false) : ActionResult
    data class Failure(val reason: FailureReason) : ActionResult
}

/** The only door to the phone's own apps. Tests and the ViewModel depend on this, not on Android. */
interface ActionExecutor {
    fun hasCallPermission(): Boolean
    fun execute(command: DeviceCommand): ActionResult
}
