package com.personal.assistant.files

import com.personal.assistant.lang.TextNormalizer
import java.time.LocalDate

/**
 * A business card or a receipt out of the text of a picture (idea 58). Only guesses: the user reviews and
 * edits every field before anything is saved, and a field that is not clearly there stays empty.
 */
object CardScan {
    enum class Kind { CARD, RECEIPT }

    data class Contact(
        val name: String = "", val phone: String = "", val secondPhone: String = "", val email: String = "",
        val company: String = "", val title: String = "", val website: String = "", val address: String = ""
    ) {
        val savable get() = name.isNotBlank() || phone.isNotBlank() || email.isNotBlank()
    }

    /** [date] is yyyy-MM-dd or empty. */
    data class Receipt(val amount: String = "", val what: String = "", val date: String = "")

    private val cardAsks = listOf(
        "أضف البطاقة إلى جهات الاتصال", "أضف البطاقة لجهات الاتصال", "احفظ البطاقة", "بطاقة إلى جهة اتصال",
        "add card to contacts", "add the card to contacts", "save the card", "card to contact"
    ).map(TextNormalizer::normalize).toSet()
    private val receiptAsks = listOf(
        "سجل الإيصال", "سجل الفاتورة", "إيصال إلى مصروف", "سجل الإيصال كمصروف",
        "record receipt", "record the receipt", "save the receipt", "receipt to expense"
    ).map(TextNormalizer::normalize).toSet()

    fun command(text: String): Kind? {
        val key = TextNormalizer.normalize(text.trim().trimEnd('.', '!', '؟', '?'))
        return when (key) {
            in cardAsks -> Kind.CARD
            in receiptAsks -> Kind.RECEIPT
            else -> null
        }
    }

    /** Arabic and Persian digits and separators as western ones. */
    private fun western(s: String) = buildString {
        for (c in s) append(
            when (c) {
                in '٠'..'٩' -> '0' + (c - '٠')
                in '۰'..'۹' -> '0' + (c - '۰')
                '٫' -> '.'
                '٬' -> ','
                '\u200E', '\u200F' -> ' '
                else -> c
            }
        )
    }

    private fun lines(input: List<String>) = input.map { western(it).trim() }.filter { it.isNotEmpty() }

    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val email = rx("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}")
    private val website = rx("(?:https?://|www\\.)\\S+|\\b[a-z0-9-]+\\.(?:com|net|org|io|sd|sa|eg|ae)\\b\\S*")
    private val phone = Regex("\\+?\\(?\\d[\\d ()\\-.]{5,}\\d")
    private val fax = rx("\\bfax\\b|فاكس")
    private val titleWords = rx(
        "\\b(manager|director|engineer|consultant|developer|designer|accountant|officer|founder|president|" +
            "specialist|supervisor|sales|ceo|cto)\\b|مدير|مهندس|استشاري|محاسب|مؤسس|رئيس|مشرف|أخصائي|مندوب|مطور|مصمم"
    )
    private val companyWords = rx(
        "\\b(ltd|llc|inc|co\\.|company|group|corp|trading|solutions|services|enterprises?)\\b|شركة|مؤسسة|مجموعة|مكتب|للتجارة|للحلول"
    )
    private val addressWords = rx("\\b(street|st\\.|road|rd\\.|avenue|building|floor|p\\.?o\\.? box)\\b|شارع|عمارة|الطابق|مبنى|ص\\.ب|حي ")
    private val labels = rx("^(?:tel|phone|mobile|mob|email|e-mail|web|website|address|هاتف|جوال|موبايل|بريد|الموقع|العنوان)\\s*[:：-]\\s*")

    fun contact(input: List<String>): Contact {
        val all = lines(input)
        val mail = all.firstNotNullOfOrNull { email.find(it)?.value }.orEmpty()
        val site = all.firstNotNullOfOrNull { website.find(email.replace(it, " "))?.value }.orEmpty()
        val phones = all.filterNot { fax.containsMatchIn(it) }
            .flatMap { line -> phone.findAll(line).map { it.value.trim() }.toList() }
            .filter { it.count(Char::isDigit) in 7..15 }
            .map { p -> (if (p.startsWith("+")) "+" else "") + p.filter(Char::isDigit) }
            .distinct()
        val address = all.firstOrNull { addressWords.containsMatchIn(it) }?.let { labels.replace(it, "") }.orEmpty()
        val plain = all.map { labels.replace(it, "") }.filter { l ->
            l != address && !email.containsMatchIn(l) && !website.containsMatchIn(l) && l.none(Char::isDigit)
        }
        val company = plain.firstOrNull { companyWords.containsMatchIn(it) }.orEmpty()
        val title = plain.firstOrNull { it != company && titleWords.containsMatchIn(it) }.orEmpty()
        val name = plain.firstOrNull { l ->
            val words = l.split(' ').filter { it.isNotBlank() }
            l != company && l != title && words.size in 2..5 && l.all { it.isLetter() || it in " .'-/" }
        }.orEmpty()
        return Contact(name, phones.getOrElse(0) { "" }, phones.getOrElse(1) { "" }, mail, company, title, site, address)
    }

    private val strongTotal = rx("grand total|amount due|total due|الإجمالي الكلي|المبلغ المستحق|الصافي|المطلوب سداده")
    private val total = rx("\\btotal\\b|الإجمالي|الاجمالي|المجموع|إجمالي|اجمالي")
    private val notTotal = rx("sub ?-?total|المجموع الفرعي|الإجمالي الفرعي|ضريبة|\\bvat\\b|\\btax\\b|discount|خصم|total items|عدد")
    private val figure = Regex("\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?")

    private fun number(s: String): Double? =
        if (Regex("\\d+,\\d{1,2}").matches(s)) s.replace(',', '.').toDoubleOrNull() else s.replace(",", "").toDoubleOrNull()

    private fun plainNumber(v: Double) = java.math.BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()

    private val isoDate = Regex("\\b(20\\d{2})[-/.](\\d{1,2})[-/.](\\d{1,2})\\b")
    private val dayDate = Regex("\\b(\\d{1,2})[-/.](\\d{1,2})[-/.](20\\d{2})\\b")

    private fun date(all: List<String>): String {
        for (line in all) {
            val found = isoDate.find(line)?.destructured?.let { (y, m, d) -> Triple(y, m, d) }
                ?: dayDate.find(line)?.destructured?.let { (d, m, y) -> Triple(y, m, d) }
                ?: continue
            val (y, m, d) = found
            runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull()?.let { return it.toString() }
        }
        return ""
    }

    /** The figure after the word for the total, on its line or the next one. Never the largest figure. */
    private fun totalOn(all: List<String>, word: Regex): Double? {
        for (i in all.indices.reversed()) {
            val line = all[i]
            if (!word.containsMatchIn(line) || notTotal.containsMatchIn(line)) continue
            val here = figure.findAll(line).lastOrNull()?.value
                ?: all.getOrNull(i + 1)?.let { next -> figure.findAll(next).lastOrNull()?.value }
            number(here ?: continue)?.takeIf { it > 0 }?.let { return it }
        }
        return null
    }

    fun receipt(input: List<String>): Receipt {
        val all = lines(input)
        val amount = totalOn(all, strongTotal) ?: totalOn(all, total)
        val merchant = all.firstOrNull { l -> l.count(Char::isLetter) >= 3 && !total.containsMatchIn(l) && isoDate.find(l) == null && dayDate.find(l) == null }.orEmpty()
        return Receipt(amount?.let(::plainNumber).orEmpty(), merchant.take(60), date(all))
    }
}
