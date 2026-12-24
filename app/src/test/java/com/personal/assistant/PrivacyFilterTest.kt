package com.personal.assistant

import com.personal.assistant.net.PrivacyFilter
import com.personal.assistant.net.PrivacyFilter.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyFilterTest {
    @Test fun secretsAreFound() {
        for (text in listOf(
            "كلمة السر: abc123", "رمز التحقق ٤٥٨٨٢١", "my password is hunter2", "OTP 993311", "card 4111 1111 1111 1111",
            "الرقم القومي 29001011234567", "passport number A1234567", "use sk-" + "abcdefgh12345678",
            "https://a.example/x?token=abcdef", "EG38 0019 0005 0000 0000 2631 8000 2"
        )) assertTrue(text, PrivacyFilter.scan(text).secret)
    }

    @Test fun ordinaryTextPasses() {
        for (text in listOf(
            "ما عاصمة اليابان", "weather tomorrow in Cairo", "meeting on 2026-12-24 at 15:00", "what is a password manager",
            "كم سعر 100 دولار", "ما أعراض السكري", "iphone 15 pro max 256"
        )) assertTrue(text + " -> " + PrivacyFilter.scan(text).masked, PrivacyFilter.scan(text).clean)
    }

    @Test fun personalDetailsAreReplacedAndPutBack() {
        val scan = PrivacyFilter.scan("write to Sara Ali at sara@example.com or +20 100 123 4567", listOf("Sara Ali"))
        assertEquals("write to [person 1] at [email 1] or [phone 1]", scan.masked)
        assertEquals("Sara Ali: sara@example.com", scan.restore("[person 1]: [email 1]"))
    }

    @Test fun arabicNamesKeepTheirPrefix() {
        val scan = PrivacyFilter.scan("أرسل هدية لأحمد و احمد", listOf("أحمد"), arabic = true)
        assertFalse(scan.masked, scan.masked.contains("حمد"))
        assertTrue(Kind.NAME in scan.kinds)
    }

    @Test fun arabicDigitsAndPlaces() {
        assertTrue(Kind.PHONE in PrivacyFilter.scan("رقمي ٠١٠٠١٢٣٤٥٦٧").kinds)
        assertTrue(Kind.PLACE in PrivacyFilter.scan("I am at 30.04442, 31.23571").kinds)
        assertTrue(Kind.ADDRESS in PrivacyFilter.scan("أسكن في شارع التحرير رقم 12").kinds)
    }

    @Test fun ownHealthIsHidden() {
        val scan = PrivacyFilter.scan("عندي مرض السكري. ما أفضل الفاكهة؟", arabic = true)
        assertTrue(scan.masked, Kind.PRIVATE in scan.kinds && !scan.masked.contains("السكري"))
    }

    @Test fun secretValuesAreNeverPutBack() {
        val scan = PrivacyFilter.scan("password: abc123")
        assertFalse(scan.restore(scan.masked).contains("abc123"))
    }
}
