package com.personal.assistant.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class ContactMatcherTest {
    private var nextId = 1L
    private fun c(name: String, number: String = "010${nextId}2345678") =
        ContactEntry(nextId++, name, number)

    private fun decide(entries: List<ContactEntry>, q: String) =
        ContactMatcher.decide(ContactMatcher.match(entries, q))

    @Test fun exactSameScriptIsSingle() {
        val d = decide(listOf(c("Ahmed"), c("Omar")), "ahmed")
        assertTrue(d is ContactDecision.Single && d.match.kind == MatchKind.EXACT)
    }
    @Test fun firstNameOnlyMatchesByTokens() {
        val d = decide(listOf(c("أحمد علي"), c("عمر")), "احمد")
        assertTrue(d is ContactDecision.Single && d.match.kind == MatchKind.TOKENS)
    }
    @Test fun hamzaAndTaMarbutaIgnored() {
        val d = decide(listOf(c("فاطمة")), "فاطمه")
        assertTrue(d is ContactDecision.Single)
    }
    @Test fun diacriticsInContactIgnored() {
        val d = decide(listOf(c("مُحَمَّد")), "محمد")
        assertTrue(d is ContactDecision.Single)
    }
    @Test fun crossScriptIsNeverAutoSelected() {
        val d = decide(listOf(c("Ahmed")), "أحمد")
        assertTrue(d is ContactDecision.Choose && d.onlyTransliterated && d.matches.size == 1)
    }
    @Test fun crossScriptEnglishQueryArabicContact() {
        val d = decide(listOf(c("أحمد")), "Ahmed")
        assertTrue(d is ContactDecision.Choose && d.onlyTransliterated)
    }
    @Test fun twoSameNamesAskTheUser() {
        val d = decide(listOf(c("Ahmed Ali"), c("Ahmed Samir")), "Ahmed")
        assertTrue(d is ContactDecision.Choose && !d.onlyTransliterated && d.matches.size == 2)
    }
    @Test fun sameScriptAndCrossScriptTogetherAskTheUser() {
        val d = decide(listOf(c("أحمد علي"), c("Ahmed Samir")), "أحمد")
        assertTrue(d is ContactDecision.Choose && !d.onlyTransliterated && d.matches.size == 2)
        assertEquals(MatchKind.TOKENS, (d as ContactDecision.Choose).matches[0].kind)
    }
    @Test fun noMatch() = assertEquals(ContactDecision.NotFound, decide(listOf(c("Omar")), "Ahmed"))
    @Test fun emptyQueryNoMatch() = assertTrue(ContactMatcher.match(listOf(c("Omar")), "  ").isEmpty())
    @Test fun emptyContactsNoMatch() = assertEquals(ContactDecision.NotFound, decide(emptyList(), "Ahmed"))
    @Test fun similarButDifferentNameIsNotMatched() {
        assertEquals(ContactDecision.NotFound, decide(listOf(c("Alia")), "Ali"))
        assertEquals(ContactDecision.NotFound, decide(listOf(c("عمرو")), "عمر"))
    }
    @Test fun contactWithTwoNumbersGivesTwoChoices() {
        val a = ContactEntry(7, "Ahmed", "01011111111", "Mobile")
        val b = ContactEntry(7, "Ahmed", "01022222222", "Work")
        val d = decide(listOf(a, b), "Ahmed")
        assertTrue(d is ContactDecision.Choose && d.matches.size == 2)
    }
    @Test fun sameNumberSavedTwiceShownOnce() {
        val a = ContactEntry(7, "Ahmed", "0101 111 1111")
        val b = ContactEntry(7, "Ahmed", "01011111111")
        assertTrue(decide(listOf(a, b), "Ahmed") is ContactDecision.Single)
    }
    @Test fun exactComesBeforeTokens() {
        val m = ContactMatcher.match(listOf(c("Ahmed Ali"), c("Ahmed")), "Ahmed")
        assertEquals(listOf(MatchKind.EXACT, MatchKind.TOKENS), m.map { it.kind })
    }
    @Test fun multiWordQuery() {
        val d = decide(listOf(c("Ahmed Ali"), c("Ahmed Samir")), "Ahmed Samir")
        assertTrue(d is ContactDecision.Single && d.match.entry.displayName == "Ahmed Samir")
    }
    @Test fun selfWordsArabic() {
        for (w in listOf("نفسي", "لنفسي", "أنا", "انا", "المحفوظات")) assertTrue(w, ContactMatcher.isSelfReference(w))
    }
    @Test fun selfWordsEnglish() {
        for (w in listOf("myself", "me", "Me", "note to self", "Note To Self")) assertTrue(w, ContactMatcher.isSelfReference(w))
    }
    @Test fun otherNamesAreNotSelf() {
        for (w in listOf("Ahmed", "mom", "أحمد", "mean")) assertFalse(w, ContactMatcher.isSelfReference(w))
    }
}
