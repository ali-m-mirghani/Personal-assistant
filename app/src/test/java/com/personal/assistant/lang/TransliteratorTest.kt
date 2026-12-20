package com.personal.assistant.lang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TransliteratorTest {
    private fun sk(s: String) = Transliterator.skeleton(s)

    @Test fun ahmedBothScripts() = assertEquals(sk("Ahmed"), sk("أحمد"))
    @Test fun ahmadSpelling() = assertEquals(sk("Ahmad"), sk("أحمد"))
    @Test fun mohamedBothScripts() = assertEquals(sk("Mohamed"), sk("محمد"))
    @Test fun omarBothScripts() = assertEquals(sk("Omar"), sk("عمر"))
    @Test fun aliBothScripts() = assertEquals(sk("Ali"), sk("علي"))
    @Test fun mahmoudBothScripts() = assertEquals(sk("Mahmoud"), sk("محمود"))
    @Test fun youssefBothScripts() = assertEquals(sk("Youssef"), sk("يوسف"))
    @Test fun fatmaBothScripts() = assertEquals(sk("Fatma"), sk("فاطمة"))
    @Test fun abdullahBothScripts() = assertEquals(sk("Abdullah"), sk("عبدالله"))
    @Test fun khaledBothScripts() = assertEquals(sk("Khaled"), sk("خالد"))
    @Test fun sherifBothScripts() = assertEquals(sk("Sherif"), sk("شريف"))
    @Test fun differentNamesDiffer() {
        assertNotEquals(sk("Ahmed"), sk("Omar"))
        assertNotEquals(sk("أحمد"), sk("عمر"))
    }
    @Test fun multiWordName() = assertEquals(sk("Ahmed Ali"), sk("أحمد علي"))
    @Test fun toLatinIsRough() = assertEquals("ahmd", Transliterator.toLatin("أحمد"))
    @Test fun laylaBothScripts() = assertEquals(sk("Layla"), sk("ليلى"))
    @Test fun laylaIsNotAli() = assertNotEquals(sk("Layla"), sk("علي"))
    @Test fun hassanBothScripts() = assertEquals(sk("Hassan"), sk("حسن"))
    @Test fun mohammedDoubleM() = assertEquals(sk("Mohammed"), sk("محمد"))
    @Test fun emptyInput() = assertEquals(emptyList<String>(), sk(""))
}
