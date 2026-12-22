package com.personal.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MiniJsonTest {
    @Test fun parsesObjectsArraysAndScalars() {
        val v = MiniJson.parse(""" {"a": 1, "b": [true, false, null, 2.5, "x"], "c": {"d": -7}} """) as Map<*, *>
        assertEquals(1L, v["a"])
        assertEquals(listOf(true, false, null, 2.5, "x"), v["b"])
        assertEquals(-7L, (v["c"] as Map<*, *>)["d"])
        assertEquals(listOf("a", "b", "c"), v.keys.toList()) // insertion order kept
    }

    @Test fun integerLiteralIsLongAndExponentIsDouble() {
        assertEquals(5L, MiniJson.parse("5"))
        assertEquals(5.0, MiniJson.parse("5.0"))
        assertEquals(1500.0, MiniJson.parse("1.5e3"))
        assertEquals(1107409472L, MiniJson.parse("1107409472"))
    }

    @Test fun stringEscapesAndArabicText() {
        assertEquals("a\"b\\c/d\n\t", MiniJson.parse("\"a\\\"b\\\\c\\/d\\n\\t\""))
        assertEquals("A", MiniJson.parse("\"\\u0041\""))
        assertEquals("مؤقت ٥ دقائق", MiniJson.parse("\"مؤقت ٥ دقائق\""))
        assertEquals("😀", MiniJson.parse("\"\\ud83d\\ude00\""))
    }

    @Test fun rejectsBrokenInput() {
        listOf("", "{", "{\"a\":}", "[1,]", "{\"a\":1} x", "'a'", "01", "1.", "\"abc", "{\"a\" 1}", "nul", "\"\\x\"", "[1 2]")
            .forEach { bad ->
                try {
                    MiniJson.parse(bad)
                    fail("should reject: $bad")
                } catch (e: MiniJsonException) {
                    // expected
                }
            }
        assertNull(MiniJson.parseOrNull("{oops"))
    }

    @Test fun rejectsRawControlCharacterInString() {
        assertNull(MiniJson.parseOrNull("\"a\nb\""))
    }

    @Test fun deepNestingIsRejectedNotCrashed() {
        assertNull(MiniJson.parseOrNull("[".repeat(500) + "]".repeat(500)))
    }

    @Test fun stringifyMatchesPythonDumpsWithoutAsciiEscaping() {
        val o = linkedMapOf("tool" to "set_alarm", "args" to linkedMapOf("hour" to 21, "label" to "منبه", "days" to listOf(6)))
        assertEquals("""{"tool": "set_alarm", "args": {"hour": 21, "label": "منبه", "days": [6]}}""", MiniJson.stringify(o))
        assertEquals("\"a\\\"b\\n\\u0001\"", MiniJson.stringify("a\"b\n\u0001"))
    }

    @Test fun stringifyThenParseRoundTrips() {
        val o = linkedMapOf("k" to listOf(1, "two", null, true), "s" to "line\nbreak \"q\" \\ مرحبا")
        val back = MiniJson.parse(MiniJson.stringify(o)) as Map<*, *>
        assertEquals("line\nbreak \"q\" \\ مرحبا", back["s"])
        assertEquals(listOf(1L, "two", null, true), back["k"])
        assertTrue(back.containsKey("k"))
    }
}
