package com.personal.assistant.features

import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.lang.TextNormalizer
import java.io.File
import java.time.Instant
import java.time.ZonedDateTime

/**
 * Budget (idea 38) and debt ledger (idea 55).
 * expenses.txt: millis, amount, what[, category]. budget.txt: category ("total" for the month), limit.
 * debts.txt: millis, kind, person, amount. Every shown line that holds an amount starts with "▸ ", so it can be hidden.
 */
class Money(directory: File, private val clock: () -> ZonedDateTime, private val share: ((String, String) -> Boolean)?) {
    private val expenses = Lines(File(directory, "expenses.txt"), max = 5000)
    private val budget = Lines(File(directory, "budget.txt"), max = 30)
    private val debts = Lines(File(directory, "debts.txt"), max = 5000)

    private var undo: (() -> Unit)? = null
    fun takeUndo(): (() -> Unit)? = undo.also { undo = null }

    private enum class Category(val ar: String, val en: String, val words: String) {
        FOOD("طعام", "food", "طعام أكل غداء عشاء فطور قهوة شاي مطعم بقالة خبز لحم خضار food lunch dinner breakfast coffee tea groceries restaurant"),
        TRANSPORT("مواصلات", "transport", "مواصلات تاكسي أجرة بنزين وقود باص ترحال transport taxi fuel petrol bus uber"),
        BILLS("فواتير", "bills", "فواتير فاتورة كهرباء ماء إنترنت نت رصيد إيجار bills bill electricity water internet rent phone"),
        SHOPPING("تسوق", "shopping", "تسوق ملابس حذاء هدية shopping clothes shoes gift"),
        HEALTH("صحة", "health", "صحة دواء طبيب صيدلية علاج مستشفى health medicine doctor pharmacy"),
        OTHER("أخرى", "other", "أخرى other")
    }

    private val categoryWords by lazy { Category.values().associateWith { c -> c.words.split(' ').map { n(it) }.toSet() } }

    private fun n(text: String) = TextNormalizer.normalize(text)

    /** A word as typed, or without its article or a joined preposition. */
    private fun forms(word: String) = listOf(word, word.removePrefix("ال"), word.removePrefix("لل"), word.removePrefix("بال"))

    private fun known(name: String): Category? {
        val words = n(name).split(' ').flatMap { forms(it) }
        return Category.values().firstOrNull { c -> words.any { it in categoryWords.getValue(c) } }
    }

    /** The stored form: the code of a known category, else the user's own word. */
    private fun code(name: String) = known(name)?.name ?: n(name).removePrefix("ال")

    private fun title(code: String, ar: Boolean) =
        Category.values().firstOrNull { it.name == code }?.let { if (ar) it.ar else it.en } ?: code

    private data class Spent(val at: Long, val amount: Double, val what: String, val category: String)
    private data class Debt(val at: Long, val kind: String, val person: String, val amount: Double)

    /** Lines written before categories existed get one from their words. */
    private fun spentRows() = expenses.all().mapNotNull { line ->
        val p = line.split('\t')
        val what = p.getOrElse(2) { "" }
        Spent(
            p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null,
            p.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null,
            what, p.getOrNull(3) ?: known(what)?.name ?: Category.OTHER.name
        )
    }

    private fun thisMonth(): List<Spent> {
        val now = clock()
        return spentRows().filter {
            val d = Instant.ofEpochMilli(it.at).atZone(now.zone)
            d.year == now.year && d.month == now.month
        }
    }

    private fun limits(): Map<String, Double> = budget.all().mapNotNull { line ->
        val p = line.split('\t')
        p.getOrNull(1)?.toDoubleOrNull()?.let { p[0] to it }
    }.toMap()

    private fun money(v: Double) = number(Math.round(v * 100) / 100.0)

    private val amount = "(\\d+(?:\\.\\d+)?)(?:\\s+(?:جنيه|ريال|دولار|دينار|درهم|dollars|pounds))?"
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val spent = listOf(
        rx("^(?:صرفت|دفعت)\\s+$amount\\s+(?:على|علي|في)\\s+(.+?)(?:\\s+(?:تصنيف|فئة)\\s+(.+))?$"),
        rx("^i spent\\s+$amount\\s+on\\s+(.+?)(?:\\s+category\\s+(.+))?$")
    )
    private val setTotal = rx("^(?:ميزانيتي|ميزانية الشهر|my budget is|monthly budget)\\s+$amount$")
    private val setOne = listOf(rx("^(?:ميزانية|حد)\\s+(.+?)\\s+$amount$"), rx("^(?!my )(.+?)\\s+budget\\s+$amount$"))
    private val showBudget = setOf("الميزانية", "ميزانيتي", "رسم المصاريف", "budget", "my budget", "expense chart")
    private val exportAsk = setOf("صدر المصاريف", "تصدير المصاريف", "export expenses", "export my expenses")

    // Debts. Each pattern yields a person and an amount.
    private class Shape(val kind: String, val regex: Regex, val personFirst: Boolean = true)
    private val shapes by lazy {
        listOf(
            Shape("lent", rx("^(?:سلفت|اقرضت|أقرضت)\\s+$amount\\s+(?:ل|إلى |الى )\\s*(.+)$"), personFirst = false),
            Shape("lent", rx("^(?:سلفت|اقرضت|أقرضت)\\s+(.+?)\\s+$amount$")),
            Shape("lent", rx("^i lent\\s+(.+?)\\s+$amount$")),
            Shape("borrowed", rx("^(?:استلفت|تسلفت|اقترضت)\\s+من\\s+(.+?)\\s+$amount$")),
            Shape("borrowed", rx("^(?:استلفت|تسلفت|اقترضت)\\s+$amount\\s+من\\s+(.+)$"), personFirst = false),
            Shape("borrowed", rx("^i borrowed\\s+$amount\\s+from\\s+(.+)$"), personFirst = false),
            Shape("got", rx("^(?!سدد )(.+?)\\s+(?:سدد|رد لي|رجع لي)\\s+$amount$")),
            Shape("got", rx("^سدد\\s+(.+?)\\s+$amount$")),
            Shape("got", rx("^(.+?)\\s+paid me back\\s+$amount$")),
            Shape("paid", rx("^(?:سددت|رددت|رجعت)\\s+(?:ل|إلى |الى )\\s*(.+?)\\s+$amount$")),
            Shape("paid", rx("^i paid\\s+(.+?)\\s+back\\s+$amount$")),
        )
    }
    private val ledgerAsk = setOf(
        "كم لي وكم علي", "كم لي", "كم علي", "دفتر الديون", "الديون", "ديوني", "my debts", "who owes what", "debts"
    )
    private val dropDebt = setOf("احذف آخر دين", "delete last debt")
    private val remindDebt = listOf(
        rx("^ذكرني\\s+(?:بدين|بسداد دين)\\s+(.+?)\\s+(?:بعد\\s+(?:(\\d{1,3})\\s+)?(يوم|يومين|ايام|أيام|اسبوع|أسبوع|اسبوعين|أسبوعين|شهر)|(غدا|غداً|بكرة))$"),
        rx("^remind me about\\s+(.+?)(?:'s|’s)? debt\\s+(?:in\\s+(\\d{1,3}|a)\\s+(days?|weeks?|month)|(tomorrow))$")
    )

    private val phrases by lazy {
        listOf(showBudget, exportAsk, ledgerAsk, dropDebt).map { set -> set.map { n(it) }.toSet() }
    }

    /** [t] has western digits and single spaces. Null when it is not about money. */
    fun plan(t: String, ar: Boolean, private: Boolean): Outcome? {
        val s = t.replace(Regex("[\u064B-\u0652]"), "")
        val key = n(s)
        val (budgetPhrases, exportPhrases, ledgerPhrases, dropPhrases) = phrases
        fun say(a: String, e: String) = Outcome.Say(if (ar) a else e)
        fun refused() = say("المحادثة خاصة، لم أحفظ شيئاً.", "This chat is private, nothing was saved.")

        spent.firstNotNullOfOrNull { it.matchEntire(t) }?.let { m ->
            if (private) return refused()
            val value = m.groupValues[1]
            val what = m.groupValues[2]
            return record(value, what, m.groupValues[3], ar)
        }
        if (key in budgetPhrases) return Outcome.Say(chart(ar), personal = true)
        setTotal.matchEntire(s)?.let { return if (private) refused() else limit("total", it.groupValues[1].toDouble(), ar) }
        setOne.firstNotNullOfOrNull { it.matchEntire(s) }?.let {
            return if (private) refused() else limit(code(it.groupValues[1]), it.groupValues[2].toDouble(), ar)
        }
        if (key in exportPhrases) {
            if (spentRows().isEmpty()) return say("لا مصاريف مسجلة.", "No expenses recorded.")
            return Outcome.Ask(
                ToolCall(LocalToolSchemas.EXPORT_EXPENSES, emptyMap()),
                if (ar) "ملف CSV بكل المصاريف (${spentRows().size})، تختار أنت أين يذهب."
                else "A CSV file of all expenses (${spentRows().size}); you choose where it goes."
            )
        }

        for (shape in shapes) {
            val m = shape.regex.matchEntire(s) ?: continue
            val a = m.groupValues[1]
            val b = m.groupValues[2]
            if (private) return refused()
            return debt(shape.kind, if (shape.personFirst) a else b, (if (shape.personFirst) b else a).toDouble(), ar)
        }
        if (key in ledgerPhrases) return Outcome.Say(ledger(ar), personal = true)
        if (key in dropPhrases) {
            val last = debtRows().lastOrNull() ?: return say("لا ديون مسجلة.", "No debts recorded.")
            return Outcome.Ask(
                ToolCall("delete_item", mapOf("kind" to "debt")),
                "▸ ${last.person} — ${label(last.kind, ar)} ${money(last.amount)}"
            )
        }
        remindDebt.firstNotNullOfOrNull { it.matchEntire(s) }?.let { return reminder(it.groupValues, ar) }
        return null
    }

    private fun record(
        value: String, what: String, category: String, ar: Boolean, at: Long = clock().toInstant().toEpochMilli()
    ): Outcome {
        val code = if (category.isBlank()) known(what)?.name ?: Category.OTHER.name else code(category)
        val line = "$at\t$value\t$what\t$code"
        if (!expenses.add(line)) return Outcome.Say(if (ar) "تعذّر الحفظ." else "Could not save it.")
        undo = { expenses.removeLast(line) }
        val head = if (ar) "سجّلت $value على $what." else "Recorded $value on $what."
        val month = thisMonth()
        val alerts = limits().mapNotNull { (key, max) ->
            if (key != "total" && key != code) return@mapNotNull null
            val used = month.filter { key == "total" || it.category == key }.sumOf { it.amount }
            if (max <= 0 || used < max * 0.8) return@mapNotNull null
            val name = if (key == "total") (if (ar) "ميزانية الشهر" else "the monthly budget")
            else (if (ar) "حد ${title(key, ar)}" else "the ${title(key, ar)} limit")
            val state = if (used > max) (if (ar) "تجاوزت" else "Over") else (if (ar) "اقتربت من" else "Close to")
            "▸ $state $name: ${money(used)} / ${money(max)}"
        }
        return Outcome.Say((listOf(head) + alerts).joinToString("\n"))
    }

    private fun limit(key: String, value: Double, ar: Boolean): Outcome {
        val before = budget.all()
        val rest = before.filterNot { it.substringBefore('\t') == key }
        if (!budget.save(if (value > 0) rest + "$key\t${money(value)}" else rest)) {
            return Outcome.Say(if (ar) "تعذّر الحفظ." else "Could not save it.")
        }
        undo = { budget.save(before) }
        val name = if (key == "total") (if (ar) "الشهر" else "the month") else title(key, ar)
        return Outcome.Say(
            if (value <= 0) (if (ar) "حذفت حد $name." else "Removed the limit for $name.")
            else "▸ " + (if (ar) "حد $name: ${money(value)}" else "Limit for $name: ${money(value)}")
        )
    }

    private fun chart(ar: Boolean): String {
        val month = thisMonth()
        val limits = limits()
        val sum = month.sumOf { it.amount }
        val by = month.groupBy { it.category }.mapValues { e -> e.value.sumOf { it.amount } }
        val out = arrayListOf(if (ar) "مصاريف هذا الشهر" else "This month’s expenses")
        out.add("▸ " + (if (ar) "المجموع " else "Total ") + money(sum) + (limits["total"]?.let { " / ${money(it)}" } ?: ""))
        val top = by.values.maxOrNull() ?: 0.0
        (by.keys + limits.keys - "total").sortedByDescending { by[it] ?: 0.0 }.forEach { key ->
            val used = by[key] ?: 0.0
            val bar = if (used > 0 && top > 0) "▮".repeat(Math.round(used / top * 8).toInt().coerceAtLeast(1)) + " " else ""
            val tail = limits[key]?.let { " / ${money(it)}" + if (used > it) (if (ar) " (تجاوزت الحد)" else " (over the limit)") else "" } ?: ""
            out.add("▸ ${title(key, ar)} $bar${money(used)}$tail")
        }
        return out.joinToString("\n")
    }

    private fun debtRows() = debts.all().mapNotNull { line ->
        val p = line.split('\t')
        if (p.size < 4) return@mapNotNull null
        Debt(p[0].toLongOrNull() ?: return@mapNotNull null, p[1], p[2], p[3].toDoubleOrNull() ?: return@mapNotNull null)
    }

    /** Above zero: they owe the user. */
    private fun balances(): Map<String, Pair<String, Double>> = debtRows().groupBy { n(it.person) }.mapValues { (_, rows) ->
        rows.first().person to Math.round(rows.sumOf {
            if (it.kind == "lent" || it.kind == "paid") it.amount else -it.amount
        } * 100) / 100.0
    }

    private fun label(kind: String, ar: Boolean) = when (kind) {
        "lent" -> if (ar) "سلّفته" else "you lent"
        "borrowed" -> if (ar) "استلفت منه" else "you borrowed"
        "got" -> if (ar) "سدد لك" else "paid you back"
        else -> if (ar) "سددت له" else "you paid back"
    }

    private fun standing(person: String, balance: Double, ar: Boolean) = "▸ " + when {
        balance > 0 -> if (ar) "لك عند $person: ${money(balance)}" else "$person owes you: ${money(balance)}"
        balance < 0 -> if (ar) "عليك لـ $person: ${money(-balance)}" else "You owe $person: ${money(-balance)}"
        else -> if (ar) "الحساب مع $person مسدد." else "Settled with $person."
    }

    private fun debt(kind: String, name: String, value: Double, ar: Boolean): Outcome {
        val person = name.trim().replace('\t', ' ')
        val balance = balances()[n(person)]?.second ?: 0.0
        if ((kind == "got" && balance <= 0) || (kind == "paid" && balance >= 0)) {
            return Outcome.Say(if (ar) "لا دين مسجل بهذا الاتجاه مع $person، فلم أسجل شيئاً."
            else "No such debt with $person, so nothing was recorded.", personal = true)
        }
        if (value <= 0) return Outcome.Say(if (ar) "المبلغ يجب أن يكون أكبر من صفر." else "The amount must be above zero.")
        val line = "${clock().toInstant().toEpochMilli()}\t$kind\t$person\t${money(value)}"
        if (!debts.add(line)) return Outcome.Say(if (ar) "تعذّر الحفظ." else "Could not save it.")
        undo = { debts.removeLast(line) }
        val now = balances().getValue(n(person))
        val hint = if (now.second == 0.0) "" else if (ar) "\nللتذكير: ذكرني بدين $person بعد أسبوع"
        else "\nTo be reminded: remind me about $person’s debt in a week"
        return Outcome.Say(standing(person, now.second, ar) + hint, personal = true)
    }

    private fun ledger(ar: Boolean): String {
        val open = balances().values.filter { it.second != 0.0 }
        if (open.isEmpty()) return if (ar) "لا ديون مفتوحة." else "No open debts."
        val mine = open.filter { it.second > 0 }.sumOf { it.second }
        val theirs = -open.filter { it.second < 0 }.sumOf { it.second }
        val head = "▸ " + if (ar) "لك: ${money(mine)} — عليك: ${money(theirs)}" else "Owed to you: ${money(mine)} — you owe: ${money(theirs)}"
        return (listOf(head) + open.sortedByDescending { it.second }.map { standing(it.first, it.second, ar) }).joinToString("\n")
    }

    /** A normal reminder of the app, behind its own card. No amount goes into the notification. */
    private fun reminder(g: List<String>, ar: Boolean): Outcome {
        val person = g[1]
        val count = g[2].toLongOrNull() ?: 1L
        val unit = g[3].lowercase()
        val now = clock()
        val day = now.toLocalDate()
        val date = when {
            g[4].isNotEmpty() -> day.plusDays(1)
            unit == "يومين" -> day.plusDays(2)
            unit in listOf("اسبوعين", "أسبوعين") -> day.plusWeeks(2)
            unit.startsWith("week") || unit in listOf("اسبوع", "أسبوع") -> day.plusWeeks(count)
            unit == "month" || unit == "شهر" -> day.plusMonths(count)
            else -> day.plusDays(count)
        }
        val at = date.atTime(10, 0).atZone(now.zone)
        val title = if (ar) "سداد الدين: $person" else "Debt: $person"
        val args = mapOf(
            "title" to title, "at" to at.toInstant().toEpochMilli().toString(), "every" to "0", "kind" to "REMINDER",
            "month_day" to "0", "prayer" to "-1", "offset" to "0"
        )
        return Outcome.Ask(ToolCall(LocalToolSchemas.SCHEDULE_SMART, args), "$title\n$date 10:00")
    }

    /** A reviewed receipt (idea 58). [on] is yyyy-MM-dd or empty; a future or unreadable day counts as now. */
    fun addReceipt(value: String, what: String, on: String, ar: Boolean): Outcome? {
        val amount = value.trim().toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() } ?: return null
        val now = clock()
        val day = runCatching { java.time.LocalDate.parse(on.trim()) }.getOrNull()?.takeIf { it < now.toLocalDate() }
        val at = day?.atTime(12, 0)?.atZone(now.zone) ?: now
        val name = what.replace(Regex("[\\t\\r\\n]+"), " ").trim().ifEmpty { if (ar) "إيصال" else "receipt" }
        return record(money(amount), name, "", ar, at.toInstant().toEpochMilli())
    }

    fun deleteLastDebt(): Boolean = debts.save(debts.all().dropLast(1))

    /** UTF-8 with a mark, so a spreadsheet reads Arabic; a cell never starts as a formula. */
    fun csv(): String {
        fun cell(v: String): String {
            val safe = if (v.isNotEmpty() && v[0] in "=+-@") "'$v" else v
            return "\"" + safe.replace("\"", "\"\"") + "\""
        }
        val zone = clock().zone
        return "\uFEFFdate,amount,category,description\r\n" + spentRows().joinToString("") {
            listOf(
                Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate().toString(), money(it.amount),
                title(it.category, false), it.what
            ).joinToString(",") { v -> cell(v) } + "\r\n"
        }
    }

    fun export(): Boolean = share?.invoke("anvo-expenses-${clock().toLocalDate()}.csv", csv()) == true
}
