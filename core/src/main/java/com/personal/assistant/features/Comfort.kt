package com.personal.assistant.features

import com.personal.assistant.actions.DeviceCommand
import com.personal.assistant.lang.TextNormalizer

/** Spoken answers to a card (idea 124). Only a whole, exact answer counts. */
object VoiceConfirm {
    private fun set(vararg words: String) = words.map { TextNormalizer.normalize(it) }.toSet()
    private val yes = set("نعم", "ايوه", "ايوا", "تأكيد", "أكد", "yes", "confirm")
    private val no = set("لا", "الغ", "إلغاء", "الغاء", "cancel", "no")

    /** True to confirm, false to cancel, null when [text] is something else. */
    fun answer(text: String): Boolean? {
        val key = TextNormalizer.normalize(text.trim().trimEnd('.', '!', '؟', '?', '،', ',', '。'))
        return when (key) {
            in yes -> true
            in no -> false
            else -> null
        }
    }

    /** A list of what may be said yes to: calls, messages, deleting and anything new need a tap. */
    fun allows(command: DeviceCommand): Boolean = when (command) {
        is DeviceCommand.SetAlarm, is DeviceCommand.SetTimer, is DeviceCommand.OpenApp,
        is DeviceCommand.OpenSettingsPanel, is DeviceCommand.Navigate, is DeviceCommand.CreateEvent -> true
        is DeviceCommand.Dial -> false
    }

    fun allows(tool: String): Boolean = tool in setOf("schedule_task", "remember_fact", "run_routine")
}

/** Quiet hours (idea 104), by whole hours; the end hour is not included and may be on the next day. */
object QuietHours {
    fun contains(hour: Int, from: Int, to: Int): Boolean =
        if (from <= to) hour >= from && hour < to else hour >= from || hour < to
}

/** Break reminder (idea 104): messages less than [GAP] apart make one sitting. */
class BreakTracker {
    private var start = 0L
    private var last = 0L

    /** Call for each message sent; true once per [minutes] of one sitting. */
    fun activity(now: Long, minutes: Int): Boolean {
        if (start == 0L || now - last > GAP) start = now
        last = now
        if (now - start < minutes * 60_000L) return false
        start = now
        return true
    }

    private companion object {
        const val GAP = 5 * 60_000L
    }
}

/** Hides expense amounts in what is shown (idea 105). The stored text is not changed. */
object Amounts {
    private const val N = "[0-9٠-٩]+(?:[.,٫][0-9٠-٩]+)?"
    private val patterns = listOf(
        // a row of the list, and the card that deletes the last expense
        Regex("(?m)(?<=^|^• )$N(?= — )"),
        Regex("(?<=(?:صرفت اليوم|صرفت هذا الشهر|صرفت هذا الأسبوع|صرفت في الشهر|Spent today|Spent this month|Spent this week|Spent in the month): )$N"),
        Regex("(?<=(?:سجّلت|صرفت|دفعت|Recorded|spent) {1,3})$N(?=[^\\n0-9]{0,12}? (?:على|علي|في|on) )", RegexOption.IGNORE_CASE)
    )

    // Money lines of the budget and the ledger, and the commands that record them: every number goes.
    private val moneyLine = Regex(
        "(?m)^(?:▸ |(?:سلّ?فت|[أا]قرضت|استلفت|تسلفت|اقترضت|سدّ?دت|ميزانيتي|ميزانية|حد |i lent|i borrowed|i paid)).*$|" +
            "^(?:\\S+(?: \\S+)? (?:سدد|paid me back|budget)|my budget is|monthly budget) [0-9٠-٩].*$", RegexOption.IGNORE_CASE
    )
    private val any = Regex(N)

    fun hide(text: String): String = moneyLine.replace(patterns.fold(text) { t, p -> p.replace(t, "•••") }) {
        any.replace(it.value, "•••")
    }
}

/** The first bytes of a TrueType or OpenType file. */
object FontFiles {
    const val MAX_BYTES = 8 * 1024 * 1024

    fun looksLikeFont(head: ByteArray): Boolean {
        if (head.size < 4) return false
        val tag = String(head, 0, 4, Charsets.ISO_8859_1)
        return tag == "OTTO" || tag == "true" || tag == "ttcf" || tag == "\u0000\u0001\u0000\u0000"
    }
}
