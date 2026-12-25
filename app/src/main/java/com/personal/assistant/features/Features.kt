package com.personal.assistant.features

import com.personal.assistant.lang.Marks
import com.personal.assistant.data.SafeFile
import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.lang.TextNormalizer
import com.personal.assistant.tasks.Digests
import com.personal.assistant.tasks.ReminderLog
import com.personal.assistant.tasks.TaskStore
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.YearMonth
import java.time.ZonedDateTime

/** One entry per line in the app's private storage. */
class Lines(private val file: File, private val max: Int = 500) {
    fun all(): List<String> = try {
        if (file.exists()) file.readLines(Charsets.UTF_8).filter { it.isNotBlank() } else emptyList()
    } catch (e: IOException) {
        emptyList()
    }

    fun add(line: String): Boolean = all().let { it.size < max && save(it + line.replace(Regex("[\r\n]+"), " ")) }

    /** Takes back the last line equal to [line]. */
    fun removeLast(line: String): Boolean {
        val lines = all().toMutableList()
        val i = lines.lastIndexOf(line.replace(Regex("[\r\n]+"), " "))
        if (i < 0) return false
        lines.removeAt(i)
        return save(lines)
    }

    fun save(lines: List<String>): Boolean = try {
        SafeFile.write(file, lines.joinToString("") { "$it\n" })
        true
    } catch (e: IOException) {
        false
    }
}

sealed interface Outcome {
    /** [personal]: holds contacts' data, so it is not saved, spoken or exported. */
    data class Say(val text: String, val personal: Boolean = false) : Outcome
    /** Needs a card: [detail] is what the card shows, [call] is what runs on confirm. */
    data class Ask(val call: ToolCall, val detail: String) : Outcome
}

/**
 * Offline features behind fixed phrases: phone controls, day, lists, tools and routines.
 * Every pattern matches the whole message, so anything else still reaches the rules and the model.
 */
class Features(
    directory: File,
    private val phone: Phone? = null,
    private val calendar: CalendarSource? = null,
    private val tasks: TaskStore? = null,
    /** Null when notifications are not accessible; otherwise one "app: count" line per app. */
    private val notificationSummary: () -> List<String>? = { null },
    private val clock: () -> ZonedDateTime = { ZonedDateTime.now() },
    private val hijriAdjust: () -> Int = { 0 },
    private val birthdays: BirthdaySource? = null,
    private val adhan: AdhanSwitch? = null,
    /** Told when the city or the method changed, so alerts move with it. */
    private val onPrayerChange: () -> Unit = {},
    /** Hands a file (name, content) to the share sheet. */
    share: ((String, String) -> Boolean)? = null
) {
    private val money = Money(directory, clock, share)
    private val shopping = Lines(File(directory, "shopping.txt"))
    private val jots = Lines(File(directory, "jots.txt"))
    private val expenses = Lines(File(directory, "expenses.txt"), max = 5000)
    private val routines = Lines(File(directory, "routines.txt"), max = 30)
    private val cityFile = Lines(File(directory, "city.txt"), max = 3)
    private val feedFile = Lines(File(directory, "feeds.txt"), max = 3)

    private val reminderLog = ReminderLog(File(directory, "reminder_log.txt"))
    private val usage = Usage(directory)
    private val missedAsk by lazy { phrases("ما فاتني", "ماذا فاتني", "سجل الدواء", "what did i miss", "medicine log") }
    private val weekAsk by lazy { phrases("مراجعة الأسبوع", "المراجعة الأسبوعية", "weekly review") }
    private val monthAsk by lazy { phrases("ملخص الشهر", "الملخص الشهري", "monthly summary") }

    /** The text of an automatic weekly or monthly summary (ideas 59 and 74). */
    fun weekly(ar: Boolean): String = Digests.weekly(reminderLog.all(), expenses.all(), clock(), ar)

    fun monthly(month: YearMonth, ar: Boolean): String =
        Digests.monthly(month, usage.counts(month), reminderLog.all(), expenses.all(), clock().zone, ar)

    private fun n(text: String) = TextNormalizer.normalize(text)

    private fun phrases(vararg p: String) = p.map { n(it) }.toSet()

    private val controls: List<Pair<Set<String>, Control>> = listOf(
        phrases("شغل المصباح", "شغل الفلاش", "افتح المصباح", "turn on the flashlight", "flashlight on", "torch on") to Control.TORCH_ON,
        phrases("اطفئ المصباح", "طفي المصباح", "اطفئ الفلاش", "turn off the flashlight", "flashlight off", "torch off") to Control.TORCH_OFF,
        phrases("شغل الموسيقى", "استأنف الموسيقى", "play music", "resume music") to Control.PLAY,
        phrases("اوقف الموسيقى", "وقف الموسيقى", "pause music", "stop music") to Control.PAUSE,
        phrases("الأغنية التالية", "next song", "next track") to Control.NEXT,
        phrases("الأغنية السابقة", "previous song", "previous track") to Control.PREVIOUS,
        phrases("ارفع الصوت", "علي الصوت", "volume up", "turn up the volume") to Control.VOLUME_UP,
        phrases("اخفض الصوت", "وطي الصوت", "volume down", "turn down the volume") to Control.VOLUME_DOWN,
        phrases("اكتم الصوت", "mute") to Control.MUTE,
        phrases("الغ الكتم", "unmute") to Control.UNMUTE,
        phrases("افتح الكاميرا", "open camera", "open the camera") to Control.CAMERA,
        phrases("إعدادات البلوتوث", "افتح البلوتوث", "bluetooth settings") to Control.BLUETOOTH_SETTINGS,
        phrases("عدم الإزعاج", "إعدادات عدم الإزعاج", "do not disturb", "do not disturb settings") to Control.DND_SETTINGS,
    )
    private val battery = phrases("كم البطارية", "البطارية", "نسبة البطارية", "battery", "battery level")
    private val storageAsk = phrases("كم المساحة", "المساحة المتبقية", "مساحة التخزين", "storage", "free space")
    private val morning = phrases("صباح الخير", "ملخص الصباح", "ملخص اليوم", "good morning", "morning summary")

    private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
    private val addShopping = listOf(rx("^(?:أضف|اضف|ضيف)\\s+(.+?)\\s+(?:إلى|الى|ل)\\s*قائمة التسوق$"), rx("^add\\s+(.+?)\\s+to\\s+(?:the |my )?shopping list$"))
    private val removeShopping = listOf(rx("^(?:احذف|امسح|شيل)\\s+(.+?)\\s+من\\s+قائمة التسوق$"), rx("^remove\\s+(.+?)\\s+from\\s+(?:the |my )?shopping list$"))
    private val showShopping = phrases("قائمة التسوق", "اعرض قائمة التسوق", "shopping list", "show shopping list", "show my shopping list")
    private val clearShopping = phrases("امسح قائمة التسوق", "احذف قائمة التسوق", "clear shopping list")
    private val addJot = rx("^(?:دو[ّ]?ن(?:\\s+ملاحظة)?|ملاحظة|take a note|note)\\s*[:\\s]\\s*(.+)$")
    private val removeJot = rx("^(?:احذف ملاحظة|delete note)\\s+(.+)$")
    private val showJots = phrases("ملاحظاتي", "اعرض ملاحظاتي", "my notes", "show my notes")
    private val clearJots = phrases("امسح ملاحظاتي", "احذف كل الملاحظات", "delete all notes")
    private val spentAsk = rx("^(?:كم صرفت|مصاريفي|how much did i spend|my expenses)(?:\\s+(اليوم|هذا الشهر|today|this month))?$")
    private val dropExpense = phrases("احذف آخر مصروف", "delete last expense")
    private val eventsAsk = rx("^(?:(?:ما|ماهي|ما هي)\\s+مواعيدي|مواعيدي|what(?:'s| is) on my calendar|my appointments)(?:\\s+(اليوم|غدا|غداً|بكرة|today|tomorrow))?$")
    private val calcAsk = rx("^(?:احسب|كم|calculate|what is|what's)\\s+(.+?)(?:\\s*=)?$")
    private val convertAsk = rx("^(?:حول|حوّل|convert)\\s+(-?\\d+(?:\\.\\d+)?)\\s*(.+?)\\s+(?:إلى|الى|to)\\s+(.+)$")
    private val setCity = rx("^(?:مدينتي|my city is)\\s+(.+)$")
    private val setMethod = rx("^(?:طريقة الحساب|prayer method)\\s+(.+)$")
    private val prayerAsk = phrases("مواقيت الصلاة", "أوقات الصلاة", "متى الصلاة", "prayer times")
    private val onePrayer = rx("^(?:متى|when is)\\s+(?:صلاة\\s+|أذان\\s+|اذان\\s+)?(الفجر|الشروق|الظهر|العصر|المغرب|العشاء|fajr|sunrise|dhuhr|asr|maghrib|isha)$")
    private val qiblaAsk = phrases("أين القبلة", "اتجاه القبلة", "القبلة", "qibla", "qibla direction")
    private val makeRoutine = rx("^(?:أنشئ روتين|انشئ روتين|create routine)\\s+(.+?)\\s*:\\s*(.+)$")
    private val runRoutine = rx("^(?:شغل روتين|شغّل روتين|روتين|run routine|routine)\\s+(.+)$")
    private val dropRoutine = rx("^(?:احذف روتين|delete routine)\\s+(.+)$")
    private val showRoutines = phrases("روتيناتي", "الروتينات", "my routines")
    private val sleepNames = phrases("وضع النوم", "sleep mode")
    private val sleepSteps = listOf(Control.PAUSE, Control.MUTE, Control.TORCH_OFF, Control.DND_SETTINGS)

    /** For the online features: the city the user saved, and their news sources. */
    fun savedCity(): City? = city()
    fun feeds(): List<String> = feedFile.all()
    fun savedMethod(): String? = city()?.let { method(it) }

    private val hijriAsk = phrases(
        "التاريخ الهجري", "كم التاريخ الهجري", "ما التاريخ الهجري", "ما هو التاريخ الهجري",
        "hijri date", "the hijri date", "what is the hijri date"
    )
    private val occasionsAsk = phrases("المناسبات", "المناسبات القادمة", "occasions", "upcoming occasions")
    private val countdown = rx(
        "^(?:(?:كم\\s+)?(?:باقي|بقي|متبقي|يوم)\\s+(?:على|علي|ل)\\s*|متى\\s+|how (?:long|many days) (?:until|till|to)\\s+|when is\\s+)" +
            "(رمضان|عيد الفطر|عيد الأضحى|عيد الاضحى|العيد|يوم عرفة|عرفة|ramadan|eid al[- ]fitr|eid al[- ]adha|eid|arafah)$"
    )
    private val birthdaysAsk = phrases("أعياد الميلاد", "أعياد الميلاد القادمة", "birthdays", "upcoming birthdays")
    private val adhanOn = phrases("فعل تنبيه الأذان", "شغل تنبيه الأذان", "enable adhan alerts", "turn on adhan alerts")
    private val adhanOff = phrases("أوقف تنبيه الأذان", "الغ تنبيه الأذان", "disable adhan alerts", "turn off adhan alerts")
    private val adhanBefore = listOf(
        rx("^تنبيه\\s+ال[أا]ذان\\s+قبل(?:ها)?\\s*(?:ب\\s*)?(\\d{1,2})\\s*(?:دقيقة|دقائق)$"),
        rx("^adhan alert\\s+(\\d{1,2})\\s+minutes?\\s+before$")
    )

    private val addFeed = rx("^(?:أضف مصدر أخبار|اضف مصدر اخبار|add news source)\\s+(https://\\S+)$")
    private val showFeeds = phrases("مصادر الأخبار", "news sources")
    private val dropFeeds = phrases("احذف مصادر الأخبار", "delete news sources")

    private var undo: (() -> Unit)? = null

    /** How to take back what the last [plan] or [run] added; handed out once. */
    fun takeUndo(): (() -> Unit)? = undo.also { undo = null }

    private fun added(store: Lines, line: String): Boolean =
        store.add(line).also { ok -> if (ok) undo = { store.removeLast(line) } }

    /** [private]: a private chat records no money. */
    fun plan(text: String, private: Boolean = false): Outcome? {
        AnvoTongue.reply(text)?.let { return Outcome.Say(it) }
        val t = westernDigits(text).trim().trimEnd('.', '!', '؟', '?').replace(Regex("\\s+"), " ")
        if (t.isEmpty() || t.length > 500) return null
        val key = n(t)
        val ar = t.any { it in '\u0600'..'\u06FF' }
        fun say(a: String, e: String) = Outcome.Say(if (ar) a else e)

        addFeed.matchEntire(text.trim())?.let {
            return if (feedFile.add(it.groupValues[1])) say("أضفت المصدر.", "Source added.")
            else say("لا يمكن إضافة أكثر من 3 مصادر.", "At most 3 sources.")
        }
        if (key in showFeeds) return list(feedFile.all(), ar)
        if (key in dropFeeds) {
            return if (feedFile.all().isEmpty()) list(emptyList(), ar)
            else Outcome.Ask(ToolCall("delete_item", mapOf("kind" to "feeds")), feedFile.all().joinToString("\n"))
        }

        controlFor(key)?.let { return Outcome.Say(control(it, ar)) }
        if (key in battery) return Outcome.Say(batteryLine(ar) ?: return null)
        if (key in storageAsk) {
            val (free, total) = phone?.storage() ?: return null
            val gb = 1024.0 * 1024 * 1024
            return say("المتاح ${number(Math.round(free / gb * 10) / 10.0)} من ${Math.round(total / gb)} غيغابايت.",
                "${number(Math.round(free / gb * 10) / 10.0)} GB free of ${Math.round(total / gb)} GB.")
        }

        // Lists, notes and expenses.
        addShopping.firstNotNullOfOrNull { it.matchEntire(t) }?.let {
            val item = it.groupValues[1]
            return if (added(shopping, item)) say("أضفت «$item» إلى قائمة التسوق.", "Added “$item” to the shopping list.") else failed(ar)
        }
        removeShopping.firstNotNullOfOrNull { it.matchEntire(t) }?.let { return ask("shopping", it.groupValues[1], shopping, ar) }
        if (key in showShopping) return list(shopping.all(), ar)
        if (key in clearShopping) return ask("shopping", "", shopping, ar)
        removeJot.matchEntire(t)?.let { return ask("note", it.groupValues[1], jots, ar) }
        if (key in showJots) return list(jots.all(), ar)
        if (key in clearJots) return ask("note", "", jots, ar)
        addJot.matchEntire(t)?.let {
            return if (added(jots, it.groupValues[1])) say("دوّنتها.", "Noted.") else failed(ar)
        }
        money.plan(t, ar, private)?.let { o -> undo = money.takeUndo() ?: undo; return o }
        spentAsk.matchEntire(t)?.let { return total(it.groupValues[1].lowercase(), ar) }
        if (key in dropExpense) {
            val last = expenses.all().lastOrNull()?.split('\t') ?: return say("لا مصاريف مسجلة.", "No expenses recorded.")
            return Outcome.Ask(ToolCall("delete_item", mapOf("kind" to "expense")), last.drop(1).joinToString(" — "))
        }

        // Calendar and morning summary.
        eventsAsk.matchEntire(t)?.let {
            val source = calendar ?: return null
            val later = it.groupValues[1].lowercase() !in listOf("", "اليوم", "today")
            return Outcome.Say(events(source, if (later) 1 else 0, ar, openSettings = true))
        }
        if (key in morning) {
            return if (notificationSummary() == null) Outcome.Say(summary(ar, withNotifications = false))
            else Outcome.Ask(
                ToolCall("morning_summary", mapOf("lang" to if (ar) "ar" else "en")),
                if (ar) "الملخص يشمل عدد إشعاراتك لكل تطبيق." else "The summary includes your notification counts per app."
            )
        }

        if (key in missedAsk) return Outcome.Say(Digests.missed(reminderLog.all(), clock(), ar), personal = true)
        if (key in weekAsk) return Outcome.Say(weekly(ar), personal = true)
        if (key in monthAsk) return Outcome.Say(monthly(YearMonth.from(clock()), ar), personal = true)

        occasions(t, key, ar)?.let { return it }
        adhanCommand(t, key, ar)?.let { return Outcome.Say(it) }

        // Tools.
        convertAsk.matchEntire(t)?.let {
            val (value, from, to) = it.destructured
            val result = Units.convert(value.toDouble(), from, to) ?: return null
            return Outcome.Say("$value $from = ${number(result)} $to")
        }
        Calculator.evaluate(calcAsk.matchEntire(t)?.groupValues?.get(1) ?: t)?.let { return Outcome.Say("= ${number(it)}") }
        prayer(t, key, ar)?.let { return Outcome.Say(it) }

        return routine(t, key, ar)
    }

    private fun occasions(t: String, key: String, ar: Boolean): Outcome? {
        val today = clock().toLocalDate()
        fun left(o: Hijri.Occasion) = Hijri.daysUntil(o, today, hijriAdjust())
        fun line(o: Hijri.Occasion) = "${if (ar) o.ar else o.en}: ${Hijri.inDays(left(o), ar)}" +
            " (${Hijri.next(o, today, hijriAdjust())})"
        fun date() = (if (ar) "اليوم " else "Today is ") + Hijri.text(today, hijriAdjust(), ar) + " ($today)."
        if (key in hijriAsk) return Outcome.Say(date())
        if (key in occasionsAsk) {
            return Outcome.Say((listOf(date()) + Hijri.Occasion.values().sortedBy { left(it) }.map { line(it) }).joinToString("\n"))
        }
        countdown.matchEntire(t)?.let { m ->
            val asked = m.groupValues[1].lowercase().replace('-', ' ').replace("الاضحى", "الأضحى")
            val occasion = when (asked) {
                "رمضان", "ramadan" -> Hijri.Occasion.RAMADAN
                "عيد الفطر", "eid al fitr" -> Hijri.Occasion.FITR
                "عيد الأضحى", "eid al adha" -> Hijri.Occasion.ADHA
                "العيد", "eid" -> listOf(Hijri.Occasion.FITR, Hijri.Occasion.ADHA).minByOrNull { left(it) }!!
                else -> Hijri.Occasion.ARAFAH
            }
            return Outcome.Say(line(occasion))
        }
        if (key !in birthdaysAsk) return null
        val source = birthdays ?: return Outcome.Say(if (ar) "أعياد الميلاد غير متاحة هنا." else "Birthdays are not available here.")
        if (!source.hasAccess()) {
            source.openAccessSettings()
            return Outcome.Say(
                if (ar) "اسمح لـ Anvo بقراءة جهات الاتصال من الأذونات، ثم أعد الطلب."
                else "Allow Anvo to read contacts under Permissions, then ask again."
            )
        }
        val next = Birthdays.upcoming(source.all(), today).take(10)
        if (next.isEmpty()) return Outcome.Say(if (ar) "لا أعياد ميلاد في جهات الاتصال." else "No birthdays in your contacts.")
        return Outcome.Say(next.joinToString("\n") { "• ${it.first.name}: ${Hijri.inDays(it.second, ar)}" }, personal = true)
    }

    private fun adhanCommand(t: String, key: String, ar: Boolean): String? {
        val minutes = adhanBefore.firstNotNullOfOrNull { it.matchEntire(t) }?.groupValues?.get(1)?.toInt()
        val on = key in adhanOn
        if (minutes == null && !on && key !in adhanOff) return null
        val alerts = adhan ?: return if (ar) "تنبيه الأذان غير متاح هنا." else "Adhan alerts are not available here."
        if (minutes != null && minutes > PrayerAlerts.MAX_BEFORE) {
            return if (ar) "أقصى مدة ${PrayerAlerts.MAX_BEFORE} دقيقة." else "At most ${PrayerAlerts.MAX_BEFORE} minutes."
        }
        val problem = if (minutes != null) alerts.before(minutes) else alerts.enable(on)
        val done = when {
            minutes == 0 -> if (ar) "أوقفت التنبيه المبكر." else "Early alert off."
            minutes != null -> if (ar) "التنبيه المبكر قبل الأذان بـ $minutes دقيقة." else "Early alert $minutes minutes before the adhan."
            on -> if (ar) "فعّلت تنبيه الأذان." else "Adhan alerts are on."
            else -> return if (ar) "أوقفت تنبيه الأذان." else "Adhan alerts are off."
        }
        val note = when (problem) {
            AdhanProblem.NONE -> ""
            AdhanProblem.NO_CITY -> if (ar) " حدد مدينتك أولاً، مثلاً: مدينتي الخرطوم" else " Set your city first, e.g. my city is Khartoum"
            AdhanProblem.NO_NOTIFICATIONS -> if (ar) " اسمح بإشعارات Anvo حتى يصلك." else " Allow Anvo notifications to receive it."
            AdhanProblem.INEXACT -> if (ar) " قد يتأخر دقائق: اسمح بالمنبهات الدقيقة من الإعدادات."
            else " It may be a few minutes late: allow exact alarms in Settings."
        }
        return done + note
    }

    private fun failed(ar: Boolean) = Outcome.Say(if (ar) "تعذّر الحفظ." else "Could not save it.")

    private fun list(items: List<String>, ar: Boolean) = Outcome.Say(
        if (items.isEmpty()) (if (ar) "القائمة فارغة." else "The list is empty.") else items.joinToString("\n") { "• $it" }
    )

    private fun matches(lines: List<String>, query: String) =
        lines.filter { query.isEmpty() || n(it).contains(n(query)) }

    private fun ask(kind: String, query: String, store: Lines, ar: Boolean): Outcome {
        val found = matches(store.all(), query)
        if (found.isEmpty()) return Outcome.Say(if (ar) "لا يوجد ما يُحذف." else "Nothing to delete.")
        val args = mapOf("kind" to kind) + if (query.isEmpty()) emptyMap() else mapOf("query" to query)
        return Outcome.Ask(ToolCall("delete_item", args), found.joinToString("\n"))
    }

    private fun total(period: String, ar: Boolean): Outcome {
        val now = clock()
        val today = period == "today" || period == "اليوم"
        val rows = expenses.all().mapNotNull { line ->
            val p = line.split('\t')
            val at = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val amount = p.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null
            val date = Instant.ofEpochMilli(at).atZone(now.zone).toLocalDate()
            val inside = if (today) date == now.toLocalDate()
            else date.year == now.year && date.month == now.month
            if (inside) amount to p.getOrElse(2) { "" } else null
        }
        val label = if (ar) (if (today) "اليوم" else "هذا الشهر") else (if (today) "today" else "this month")
        val head = (if (ar) "صرفت $label: " else "Spent $label: ") + number(rows.sumOf { it.first })
        return Outcome.Say((listOf(head) + rows.takeLast(10).map { "• ${number(it.first)} — ${it.second}" }).joinToString("\n"))
    }

    private fun events(source: CalendarSource, daysAhead: Int, ar: Boolean, openSettings: Boolean): String {
        if (!source.hasAccess()) {
            if (openSettings) source.openAccessSettings()
            return if (ar) "اسمح لـ Anvo بقراءة التقويم من الأذونات، ثم أعد الطلب."
            else "Allow Anvo to read the calendar under Permissions, then ask again."
        }
        val start = clock().toLocalDate().plusDays(daysAhead.toLong()).atStartOfDay(clock().zone)
        val items = source.events(start.toInstant().toEpochMilli(), start.plusDays(1).toInstant().toEpochMilli() - 1)
        return if (items.isEmpty()) (if (ar) "لا مواعيد." else "No events.")
        else items.joinToString("\n") { "${it.time}  ${it.title}" }
    }

    private fun batteryLine(ar: Boolean): String? =
        phone?.batteryPercent()?.let { if (ar) "البطارية $it%." else "Battery: $it%." }

    private fun summary(ar: Boolean, withNotifications: Boolean): String {
        val now = clock()
        val out = ArrayList<String>()
        out.add((if (ar) "صباح الخير. اليوم " else "Good morning. Today is ") + now.toLocalDate())
        calendar?.takeIf { it.hasAccess() }?.let {
            out.add(if (ar) "المواعيد:" else "Events:")
            out.add(events(it, 0, ar, openSettings = false))
        }
        val due = tasks?.all().orEmpty()
            .filter { Instant.ofEpochMilli(it.atMillis).atZone(now.zone).toLocalDate() == now.toLocalDate() }
        if (due.isNotEmpty()) {
            out.add(if (ar) "مهام اليوم:" else "Today’s tasks:")
            due.forEach { out.add("• ${it.title}") }
        }
        batteryLine(ar)?.let { out.add(it) }
        if (withNotifications) notificationSummary()?.takeIf { it.isNotEmpty() }?.let {
            out.add(if (ar) "الإشعارات:" else "Notifications:")
            out.addAll(it)
        }
        return out.joinToString("\n")
    }

    private fun city(): City? = cityFile.all().getOrNull(0)?.let { Prayer.find(it) }
    private fun method(city: City) = cityFile.all().getOrNull(1) ?: city.method

    private fun prayer(t: String, key: String, ar: Boolean): String? {
        setCity.matchEntire(t)?.let { m ->
            val name = m.groupValues[1]
            val found = Prayer.find(name)
                ?: return if (ar) "لا أعرف هذه المدينة. المتاح: " + Prayer.cities.joinToString("، ") { it.names.first() }
                else "Unknown city. Known: " + Prayer.cities.joinToString(", ") { it.names.last() }
            cityFile.save(listOf(found.names.first()))
            onPrayerChange()
            return if (ar) "مدينتك الآن ${found.names.first()}." else "Your city is now ${found.names.last()}."
        }
        val one = onePrayer.matchEntire(t)
        val method = setMethod.matchEntire(t)
        if (one == null && method == null && key !in prayerAsk && key !in qiblaAsk) return null
        val city = city() ?: return if (ar) "حدد مدينتك أولاً، مثلاً: مدينتي الخرطوم" else "Set your city first, e.g. my city is Khartoum"
        if (method != null) {
            val id = Prayer.methods.entries.firstOrNull { method.groupValues[1].lowercase() in it.value }?.key
                ?: return Prayer.methods.values.joinToString(if (ar) "، " else ", ") { if (ar) it.first() else it.last() }
            cityFile.save(listOf(city.names.first(), id))
            onPrayerChange()
            return if (ar) "تم تغيير طريقة الحساب." else "Calculation method changed."
        }
        val cityName = if (ar) city.names.first() else city.names.last()
        if (key in qiblaAsk) {
            val degrees = Prayer.qibla(city)
            return if (ar) "القبلة من $cityName: $degrees° من الشمال باتجاه عقارب الساعة. استعن ببوصلة الهاتف."
            else "Qibla from $cityName: $degrees° clockwise from north. Use a compass app."
        }
        val date = clock().withZoneSameInstant(java.time.ZoneId.of(city.zone)).toLocalDate()
        val times = Prayer.times(city, date, method(city))
        val arabic = listOf("الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء")
        val english = listOf("Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha")
        val names = if (ar) arabic else english
        if (one != null) {
            val asked = one.groupValues[1]
            val i = arabic.indexOf(asked).takeIf { it >= 0 } ?: english.indexOfFirst { it.equals(asked, true) }
            return "${names[i]} ($cityName): ${times[i]}"
        }
        return (listOf("$cityName — $date") + names.indices.map { "${names[it]}: ${times[it]}" }).joinToString("\n")
    }

    private fun controlFor(key: String): Control? = controls.firstOrNull { key in it.first }?.second

    private fun control(control: Control, ar: Boolean): String {
        val done = phone?.perform(control) == true
        return if (done) (if (ar) "تم." else "Done.") else (if (ar) "تعذّر تنفيذ ذلك على هذا الهاتف." else "This phone could not do that.")
    }

    private fun routineLines() = routines.all().mapNotNull { line ->
        line.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] }
    }

    private fun stepsOf(text: String) = text.split(Regex("\\s*(?:،|,|\\s+ثم\\s+|\\s+then\\s+)\\s*")).filter { it.isNotBlank() }

    private fun routine(t: String, key: String, ar: Boolean): Outcome? {
        fun say(a: String, e: String) = Outcome.Say(if (ar) a else e)
        makeRoutine.matchEntire(t)?.let { m ->
            val name = m.groupValues[1]
            val steps = stepsOf(m.groupValues[2])
            // Only phone controls may be a step: nothing that sends, deletes or calls.
            val unknown = steps.firstOrNull { controlFor(n(it)) == null }
            if (steps.isEmpty() || unknown != null) {
                return say("خطوة غير مدعومة: $unknown", "Unsupported step: $unknown")
            }
            val rest = routines.all().filterNot { n(it.substringBefore('\t')) == n(name) }
            return if (routines.save(rest + "$name\t${steps.joinToString("،")}")) say("حفظت روتين $name.", "Routine $name saved.") else failed(ar)
        }
        dropRoutine.matchEntire(t)?.let { m ->
            val found = routineLines().firstOrNull { n(it.first) == n(m.groupValues[1]) }
                ?: return say("لا يوجد روتين بهذا الاسم.", "No routine by that name.")
            return Outcome.Ask(ToolCall("delete_item", mapOf("kind" to "routine", "query" to found.first)), found.first)
        }
        if (key in showRoutines) {
            return list(routineLines().map { "${it.first}: ${it.second}" } + if (ar) "وضع النوم" else "sleep mode", ar)
        }
        if (key in sleepNames) return routineCard(key, sleepSteps.map { c -> controls.first { it.second == c }.first.let { if (ar) it.first() else it.last() } })
        val name = runRoutine.matchEntire(t)?.groupValues?.get(1) ?: return null
        val found = routineLines().firstOrNull { n(it.first) == n(name) } ?: return null
        return routineCard(found.first, stepsOf(found.second))
    }

    private fun routineCard(name: String, steps: List<String>) =
        Outcome.Ask(ToolCall("run_routine", mapOf("steps" to steps.joinToString("،"))), name + "\n" + steps.joinToString("\n") { "• $it" })

    /** Only for a call whose card the user confirmed. Null when the call is not one of these. */
    /** Saves a reviewed receipt as an expense; null when the amount is not a number above zero. */
    fun addReceipt(amount: String, what: String, on: String, ar: Boolean): Pair<String, (() -> Unit)?>? {
        val said = money.addReceipt(amount, what, on, ar) as? Outcome.Say ?: return null
        return said.text to money.takeUndo()
    }

    fun run(call: ToolCall): String? {
        fun arg(name: String) = call.args[name] as? String ?: ""
        return when (call.name) {
            "delete_item" -> {
                val kind = arg("kind")
                val query = arg("query")
                when (kind) {
                    "expense" -> expenses.save(expenses.all().dropLast(1))
                    "debt" -> money.deleteLastDebt()
                    "feeds" -> feedFile.save(emptyList())
                    "routine" -> routines.save(routines.all().filterNot { it.substringBefore('\t') == query })
                    else -> {
                        val store = if (kind == "shopping") shopping else jots
                        val all = store.all()
                        store.save(all - matches(all, query).toSet())
                    }
                }.let { if (it) Marks.done else Marks.failed }
            }
            LocalToolSchemas.EXPORT_EXPENSES -> if (money.export()) Marks.done else Marks.failed
            "run_routine" -> stepsOf(arg("steps")).joinToString("\n") { step ->
                val done = controlFor(n(step))?.let { phone?.perform(it) } == true
                (if (done) Marks.done else Marks.failed) + ": " + step
            }
            "morning_summary" -> summary(arg("lang") == "ar", withNotifications = true)
            "save_shared" -> if (added(jots, arg("text"))) Marks.done else Marks.failed
            else -> null
        }
    }
}
