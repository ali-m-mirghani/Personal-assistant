package com.personal.assistant.features

import java.util.Locale

fun westernDigits(text: String): String = text.map { c ->
    when (c) {
        in '٠'..'٩' -> '0' + (c - '٠')
        in '۰'..'۹' -> '0' + (c - '۰')
        '٫' -> '.'
        '٪' -> '%'
        else -> c
    }
}.joinToString("")

fun number(value: Double): String =
    String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.').let { if (it == "-0") "0" else it }

/** + - × ÷, brackets and "a% of b". Null for anything else. */
object Calculator {
    private val percent = Regex("^(\\d+(?:\\.\\d+)?)\\s*%\\s*(?:من|of)\\s*(\\d+(?:\\.\\d+)?)$")

    fun evaluate(expression: String): Double? {
        val e = expression.trim()
        percent.matchEntire(e)?.let { return it.groupValues[1].toDouble() * it.groupValues[2].toDouble() / 100 }
        val s = e.replace('×', '*').replace('x', '*').replace('÷', '/').replace(" ", "")
        if (s.length > 100 || !s.any { it in "+-*/" } || !s.all { it.isDigit() || it in "+-*/.()" }) return null
        val parser = Parser(s)
        val value = parser.sum() ?: return null
        return value.takeIf { parser.i == s.length && !it.isNaN() && !it.isInfinite() }
    }

    private class Parser(val s: String) {
        var i = 0
        var depth = 0
        fun sum(): Double? {
            var value = product() ?: return null
            while (i < s.length && s[i] in "+-") {
                val op = s[i++]
                val next = product() ?: return null
                value = if (op == '+') value + next else value - next
            }
            return value
        }

        private fun product(): Double? {
            var value = factor() ?: return null
            while (i < s.length && s[i] in "*/") {
                val op = s[i++]
                val next = factor() ?: return null
                value = if (op == '*') value * next else value / next
            }
            return value
        }

        private fun factor(): Double? {
            if (i >= s.length || ++depth > 40) return null
            if (s[i] == '-') { i++; return factor()?.let { -it } }
            if (s[i] == '(') {
                i++
                val value = sum() ?: return null
                if (i >= s.length || s[i] != ')') return null
                i++
                return value
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return s.substring(start, i).toDoubleOrNull()
        }
    }
}

object Units {
    private class U(val kind: String, val factor: Double, vararg val names: String)

    private val table = listOf(
        U("len", 1.0, "m", "meter", "meters", "متر", "أمتار"),
        U("len", 1000.0, "km", "kilometer", "kilometers", "كيلومتر", "كيلو متر", "كم"),
        U("len", 0.01, "cm", "centimeter", "centimeters", "سم", "سنتيمتر"),
        U("len", 1609.344, "mile", "miles", "ميل", "أميال"),
        U("len", 0.3048, "ft", "foot", "feet", "قدم"),
        U("len", 0.0254, "inch", "inches", "انش", "إنش", "بوصة"),
        U("mass", 1.0, "kg", "kilogram", "kilograms", "كيلو", "كغ", "كيلوغرام", "كيلوجرام"),
        U("mass", 0.001, "g", "gram", "grams", "غرام", "جرام"),
        U("mass", 0.45359237, "lb", "lbs", "pound", "pounds", "رطل", "باوند"),
        U("mass", 0.028349523, "oz", "ounce", "ounces", "أونصة", "اونصة"),
        U("vol", 1.0, "l", "liter", "liters", "لتر"),
        U("vol", 0.001, "ml", "مل", "ملليلتر"),
        U("vol", 3.785411784, "gallon", "gallons", "غالون", "جالون"),
        U("temp", 0.0, "c", "celsius", "مئوية", "سيليزي"),
        U("temp", 1.0, "f", "fahrenheit", "فهرنهايت"),
    )

    private fun find(name: String) = table.firstOrNull { name.trim().lowercase() in it.names }

    fun convert(value: Double, from: String, to: String): Double? {
        val a = find(from) ?: return null
        val b = find(to) ?: return null
        if (a.kind != b.kind) return null
        if (a.kind != "temp") return value * a.factor / b.factor
        val celsius = if (a.factor == 0.0) value else (value - 32) * 5 / 9
        return if (b.factor == 0.0) celsius else celsius * 9 / 5 + 32
    }
}
