package com.personal.assistant.lang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextNormalizerTest {
    @Test fun easternDigitsBecomeWestern() = assertEquals("0123456789", TextNormalizer.toWesternDigits("٠١٢٣٤٥٦٧٨٩"))
    @Test fun persianDigitsBecomeWestern() = assertEquals("0123456789", TextNormalizer.toWesternDigits("۰۱۲۳۴۵۶۷۸۹"))
    @Test fun mixedDigits() = assertEquals("+20 100 123", TextNormalizer.toWesternDigits("+٢٠ ١٠٠ ١٢٣"))
    @Test fun removesDiacritics() = assertEquals("محمد", TextNormalizer.normalize("مُحَمَّد"))
    @Test fun removesTatweel() = assertEquals("احمد", TextNormalizer.normalize("أحـــمد"))
    @Test fun unifiesHamza() {
        val expected = TextNormalizer.normalize("احمد")
        assertEquals(expected, TextNormalizer.normalize("أحمد"))
        assertEquals(expected, TextNormalizer.normalize("إحمد"))
        assertEquals(TextNormalizer.normalize("اله"), TextNormalizer.normalize("آله"))
    }
    @Test fun unifiesTehMarbuta() = assertEquals(TextNormalizer.normalize("فاطمه"), TextNormalizer.normalize("فاطمة"))
    @Test fun unifiesYa() = assertEquals(TextNormalizer.normalize("علي"), TextNormalizer.normalize("على"))
    @Test fun unifiesHamzaOnCarriers() {
        assertEquals(TextNormalizer.normalize("مومن"), TextNormalizer.normalize("مؤمن"))
        assertEquals(TextNormalizer.normalize("هبه"), TextNormalizer.normalize("هبة"))
    }
    @Test fun lowercasesLatin() = assertEquals("ahmed", TextNormalizer.normalize("AHMED"))
    @Test fun removesLatinAccents() = assertEquals("jose", TextNormalizer.normalize("José"))
    @Test fun dropsPunctuationAndCollapsesSpaces() = assertEquals("ahmed ali", TextNormalizer.normalize("  Ahmed,   Ali! "))
    @Test fun digitsInsideNamesKept() = assertEquals("mom 2", TextNormalizer.normalize("Mom ٢"))
    @Test fun emptyAndSymbols() {
        assertEquals("", TextNormalizer.normalize(""))
        assertEquals("", TextNormalizer.normalize(" ?! "))
        assertTrue(TextNormalizer.tokens("...").isEmpty())
    }
    @Test fun tokensSplit() = assertEquals(listOf("احمد", "علي"), TextNormalizer.tokens("أحمد  علي"))
}
