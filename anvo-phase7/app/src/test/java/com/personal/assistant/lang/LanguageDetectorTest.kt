package com.personal.assistant.lang

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageDetectorTest {
    @Test fun arabicText() = assertEquals("ar", LanguageDetector.detect("مرحباً بك", "en"))
    @Test fun englishText() = assertEquals("en", LanguageDetector.detect("hello there", "ar"))
    @Test fun arabicWithDiacritics() = assertEquals("ar", LanguageDetector.detect("اِضْبِطْ مُنَبِّهاً", "en"))
    @Test fun mostlyArabicWithOneEnglishWord() = assertEquals("ar", LanguageDetector.detect("أرسل رسالة إلى hi", "en"))
    @Test fun mostlyEnglishWithArabicName() = assertEquals("en", LanguageDetector.detect("send a message to أحمد", "ar"))
    @Test fun digitsOnlyUseFallback() = assertEquals("ar", LanguageDetector.detect("12345 !!", "ar"))
    @Test fun emptyUsesFallback() = assertEquals("en", LanguageDetector.detect("", "en"))
    @Test fun tieUsesFallback() = assertEquals("ar", LanguageDetector.detect("ab مر", "ar"))
    @Test fun easternDigitsAreNotLetters() = assertEquals("en", LanguageDetector.detect("٣٤٥ ok", "ar"))
}
