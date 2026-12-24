package com.personal.assistant.actions

import com.personal.assistant.ai.ToolCall
import com.personal.assistant.contacts.ContactDecision
import com.personal.assistant.contacts.ContactMatcher
import com.personal.assistant.contacts.ContactSource
import java.time.ZoneId

sealed interface DeviceOutcome {
    /** Sensitive command: show the preview card first. Nothing happens until the user confirms. */
    data class Confirm(val command: DeviceCommand) : DeviceOutcome

    /** Command that needs no confirmation (open an app, a settings panel, navigation). */
    data class Run(val command: DeviceCommand) : DeviceOutcome

    data class ChooseCall(val options: List<ContactChoice>, val onlyTransliterated: Boolean, val query: String = "") : DeviceOutcome
    data class ContactNotFound(val query: String) : DeviceOutcome
    data class AppNotFound(val name: String) : DeviceOutcome
    object NeedContactsPermission : DeviceOutcome
    object InvalidNumber : DeviceOutcome
    object InvalidTime : DeviceOutcome
}

/**
 * From a validated tool call to a [DeviceCommand] and the decision: ask first or run now (section 6 of SPEC.md).
 * Pure Kotlin. The ToolRouter has already checked types and ranges, so this class only resolves
 * contacts, apps and times. It never starts an Activity: that is [ActionExecutor]'s job.
 */
class DeviceFlow(
    private val settings: FlowSettings,
    private val contacts: ContactSource,
    private val apps: InstalledAppsSource,
    private val directCall: () -> Boolean = { false },
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val chosen: (String) -> String? = { null }
) {

    fun handles(toolName: String): Boolean = toolName in TOOLS

    /** May read the contacts or the app list, so call it off the main thread. Null if the tool is not a device tool. */
    fun plan(call: ToolCall): DeviceOutcome? = when (call.name) {
        "make_call" -> planCall(call)
        "set_alarm" -> planAlarm(call)
        "set_timer" -> planTimer(call)
        "open_app" -> planOpenApp(call)
        "open_settings_panel" -> DeviceOutcome.Run(DeviceCommand.OpenSettingsPanel(call.args["panel"] as? String ?: "wifi"))
        "navigate_to" -> DeviceOutcome.Run(DeviceCommand.Navigate(call.args["destination"] as? String ?: ""))
        "create_calendar_event" -> planEvent(call)
        else -> null
    }

    /** The user picked one of several contacts for a call. The preview still follows. */
    fun dialFor(choice: ContactChoice): DeviceCommand.Dial =
        DeviceCommand.Dial(choice.international, choice.name, directCall())

    private fun planCall(call: ToolCall): DeviceOutcome {
        val cc = settings.countryCode
        val raw = call.args["phone_number"] as? String
        val query = (call.args["recipient_query"] as? String)?.trim().orEmpty()

        if (raw != null) {
            val intl = PhoneNumbers.toInternational(raw, cc) ?: return DeviceOutcome.InvalidNumber
            return DeviceOutcome.Confirm(DeviceCommand.Dial(intl, query.ifBlank { null }, directCall()))
        }

        if (!contacts.hasPermission()) return DeviceOutcome.NeedContactsPermission
        val all = contacts.loadAll()
        for (q in queryVariants(query)) {
            chosen(q)?.let { number ->
                all.firstOrNull { PhoneNumbers.toInternational(it.number, cc) == number }?.let {
                    return DeviceOutcome.Confirm(DeviceCommand.Dial(number, it.displayName, directCall()))
                }
            }
            when (val decision = ContactMatcher.decide(ContactMatcher.match(all, q))) {
                ContactDecision.NotFound -> continue
                is ContactDecision.Single -> {
                    val e = decision.match.entry
                    val intl = PhoneNumbers.toInternational(e.number, cc) ?: return DeviceOutcome.InvalidNumber
                    return DeviceOutcome.Confirm(DeviceCommand.Dial(intl, e.displayName, directCall()))
                }
                is ContactDecision.Choose -> {
                    val options = decision.matches.mapNotNull { m ->
                        PhoneNumbers.toInternational(m.entry.number, cc)
                            ?.let { ContactChoice(m.entry.displayName, it, m.entry.label) }
                    }
                    if (options.isEmpty()) return DeviceOutcome.InvalidNumber
                    return DeviceOutcome.ChooseCall(options, decision.onlyTransliterated, q)
                }
            }
        }
        return DeviceOutcome.ContactNotFound(query)
    }

    /**
     * The whole spoken name first. If it is not found and its first word starts with the Arabic
     * preposition "ب" or "ل" ("اتصل بأحمد", "اعملي مكالمة لأحمد"), the same name without that letter. A real name that starts
     * with ب ("بسام") is therefore found by the first try.
     */
    private fun queryVariants(query: String): List<String> {
        val words = query.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf(query)
        val first = words[0]
        if (first.length > MIN_PREFIXED_WORD && (first.startsWith("ب") || first.startsWith("ل"))) {
            val stripped = (listOf(first.substring(1)) + words.drop(1)).joinToString(" ")
            return listOf(words.joinToString(" "), stripped)
        }
        return listOf(words.joinToString(" "))
    }

    private fun planAlarm(call: ToolCall): DeviceOutcome {
        val hour = call.args["hour"] as? Int ?: return DeviceOutcome.InvalidTime
        val minute = call.args["minute"] as? Int ?: return DeviceOutcome.InvalidTime
        val label = call.args["label"] as? String ?: ""
        val days = (call.args["days"] as? List<*>)?.filterIsInstance<Int>().orEmpty()
        return DeviceOutcome.Confirm(DeviceCommand.SetAlarm(hour, minute, label, days.distinct().sorted()))
    }

    private fun planTimer(call: ToolCall): DeviceOutcome {
        val seconds = call.args["seconds"] as? Int ?: return DeviceOutcome.InvalidTime
        val label = call.args["label"] as? String ?: ""
        return DeviceOutcome.Confirm(DeviceCommand.SetTimer(seconds, label))
    }

    private fun planOpenApp(call: ToolCall): DeviceOutcome {
        val name = call.args["app_name"] as? String ?: ""
        val app = AppMatcher.resolve(name, apps.launchableApps()) ?: return DeviceOutcome.AppNotFound(name)
        return DeviceOutcome.Run(DeviceCommand.OpenApp(app.packageName, app.label))
    }

    private fun planEvent(call: ToolCall): DeviceOutcome {
        val title = call.args["title"] as? String ?: ""
        val start = (call.args["start_iso"] as? String)?.let { IsoTime.parse(it, zone) } ?: return DeviceOutcome.InvalidTime
        val end = (call.args["end_iso"] as? String)?.let { IsoTime.parse(it, zone) } ?: return DeviceOutcome.InvalidTime
        if (end <= start) return DeviceOutcome.InvalidTime
        val place = (call.args["location"] as? String)?.ifBlank { null }
        return DeviceOutcome.Confirm(DeviceCommand.CreateEvent(title, start, end, place))
    }

    private companion object {
        const val MIN_PREFIXED_WORD = 2
        val TOOLS = setOf(
            "make_call", "set_alarm", "set_timer", "open_app",
            "open_settings_panel", "navigate_to", "create_calendar_event"
        )
    }
}
