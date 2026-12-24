package com.personal.assistant

import com.personal.assistant.features.Places
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

class PlacesTest {
    @Test fun parsesAndStores() {
        assertEquals(Places.Command.Add("البيت", "اسق الزرع"), Places.parse("ذكرني حين أصل البيت: اسق الزرع"))
        assertNull(Places.parse("ذكرني غدا الساعة 5 بالدواء"))
        val places = Places(Files.createTempDirectory("pl").toFile())
        assertNull(places.add("البيت", "x"))
        places.savePlace("البيت", 1.0, 2.0)
        val r = places.add("البيت", "x")!!
        places.remove(setOf(r.id))
        assertEquals(0, places.reminders().size)
    }
}
