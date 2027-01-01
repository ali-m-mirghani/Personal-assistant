package com.personal.assistant

import com.personal.assistant.net.Keys
import com.personal.assistant.net.Pairing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingTest {
    private val key = "ab".repeat(24)
    private val pin = "cd".repeat(32)
    private val pairing = Pairing("https://192.168.1.5:8766/v1", key, pin)

    @Test fun readsItsOwnCode() = assertEquals(pairing, Pairing.parse(" " + pairing.code() + "\n"))

    @Test fun carriesTheControlKeyOnlyWhenThereIsOne() {
        val controlled = pairing.copy(control = "ef".repeat(24))
        assertEquals(controlled, Pairing.parse(controlled.code()))
        assertNull(Pairing.parse(pairing.code() + "&c=short"))
    }

    @Test fun refusesAnythingElse() = listOf(
        "",
        pairing.copy(url = "https://8.8.8.8:8766/v1").code(),
        pairing.copy(url = "https://evil.example.com:8766/v1").code(),
        pairing.copy(url = "http://192.168.1.5:8766/v1").code(),
        pairing.copy(url = "https://192.168.1.5:8766/v1/x").code(),
        pairing.copy(key = "short").code(),
        pairing.copy(pin = "zz".repeat(32)).code(),
        pairing.code() + "&more=1",
    ).forEach { assertNull(it, Pairing.parse(it)) }

    @Test fun thePinBindsOnlyThatAddress() {
        val map = hashMapOf<String, String>()
        pairing.saveTo(object : Keys {
            override fun get(id: String) = map[id].orEmpty()
            override fun set(id: String, value: String) { map[id] = value }
        })
        val saved = map.getValue(Keys.PC_PIN)
        assertEquals(pin, Pairing.pinFor(saved, pairing.url + "/chat/completions"))
        assertNull(Pairing.pinFor(saved, "https://pc.tail1.ts.net/v1/chat/completions"))
        assertNull(Pairing.pinFor(saved, "https://192.168.1.5:8766/v10/chat/completions"))
        assertNull(Pairing.pinFor("", "https://a/b"))
    }
}
