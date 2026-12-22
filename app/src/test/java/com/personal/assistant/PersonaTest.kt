package com.personal.assistant

import com.personal.assistant.data.Backup
import com.personal.assistant.persona.KeyWrapper
import com.personal.assistant.persona.Msg
import com.personal.assistant.persona.Person
import com.personal.assistant.persona.PersonaStore
import com.personal.assistant.persona.Sealer
import com.personal.assistant.persona.Style
import com.personal.assistant.persona.WhatsAppExport
import com.personal.assistant.persona.mergeMessages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.ZoneOffset

/** All chats here are made up. */
class PersonaTest {
    private fun at(y: Int, mo: Int, d: Int, h: Int, m: Int) =
        LocalDateTime.of(y, mo, d, h, m).toEpochSecond(ZoneOffset.UTC) / 60

    @Test fun androidEnglishWithMultilineNoticesAndMedia() {
        val chat = WhatsAppExport.parse(
            """
            12/30/23, 9:00 AM - Messages and calls are end-to-end encrypted.
            12/31/23, 9:41 PM - Sam: first line
            second line
            12/31/23, 9:42 PM - Sam: <Media omitted>
            12/31/23, 9:43 PM - Nour: ok <This message was edited>
            12/31/23, 9:44 PM - Nour: IMG-1.jpg (file attached)
            look at this
            12/31/23, 9:45 PM - Nour changed the subject to “a: b”
            12/31/23, 9:46 PM - Sam: This message was deleted
            """.trimIndent()
        )!!
        assertEquals(listOf("first line\nsecond line", "ok", "look at this"), chat.lines.map { it.text })
        assertEquals(at(2023, 12, 31, 21, 41), chat.lines[0].at)
        assertEquals(2, chat.senders.size)
    }

    @Test fun arabicDigitsMarksAndAmPm() {
        val chat = WhatsAppExport.parse(
            "\u200F٣١\u200F/١٢\u200F/٢٠٢٣، ٩:٤١ م - سالم: مرحبا ١٢\n" +
                "١/١/٢٠٢٤، ١٢:٠٥ ص - نور: اهلا\n" +
                "١/١/٢٠٢٤، ١٢:٠٦ ص - نور: <تم استبعاد الوسائط>\n"
        )!!
        assertEquals(listOf("مرحبا ١٢", "اهلا"), chat.lines.map { it.text })
        assertEquals(listOf(at(2023, 12, 31, 21, 41), at(2024, 1, 1, 0, 5)), chat.lines.map { it.at })
    }

    @Test fun iosBracketsAndAmbiguousDates() {
        val chat = WhatsAppExport.parse(
            "[01/02/2024, 10:00:05] Sam: a\n\u200E[03/02/2024, 10:01:00] Nour: b\n[04/02/2024, 10:02:00] Nour: \u200Eimage omitted"
        )!!
        assertEquals(listOf(at(2024, 2, 1, 10, 0), at(2024, 2, 3, 10, 1)), chat.lines.map { it.at })
        val yearFirst = WhatsAppExport.parse("2024-03-05, 18:30 - Sam: x")!!
        assertEquals(at(2024, 3, 5, 18, 30), yearFirst.lines[0].at)
        assertNull(WhatsAppExport.parse("just a note\nanother line"))
    }

    @Test fun reimportAddsOnlyWhatIsNew() {
        val old = listOf(Msg(1, true, "ok"), Msg(1, true, "ok"), Msg(2, false, "hi"))
        assertEquals(old, mergeMessages(old, old))
        val merged = mergeMessages(old, old + Msg(1, true, "ok") + Msg(3, true, "new"))
        assertEquals(5, merged.size)
    }

    @Test fun pairsAndStyle() {
        val messages = listOf(
            Msg(0, false, "وين انت"), Msg(1, false, "طمني"), Msg(3, true, "السلام عليكم هسي جاي 😂"), Msg(4, true, "ههههه"),
            Msg(5000, false, "تمام"), Msg(9000, true, "رد متأخر"),
        )
        val pairs = Style.pairs(messages)
        assertEquals(1, pairs.size)
        assertEquals("وين انت\nطمني", pairs[0].theirs)
        val style = Style.fingerprint(messages)
        assertEquals(3, style.myMessages)
        assertEquals(listOf("😂"), style.emojis)
        assertEquals(listOf("هسي"), style.slang)
        assertEquals(listOf("السلام عليكم"), style.greetings)
        assertTrue(style.formality < 50)
        assertEquals(listOf("👍🏽", "👨\u200D👩", "🇪🇬"), Style.emojisIn("a 👍🏽 👨\u200D👩 🇪🇬"))
    }

    private class XorWrapper(private val mask: Int) : KeyWrapper {
        override fun wrap(key: ByteArray) = ByteArray(key.size) { (key[it].toInt() xor mask).toByte() }
        override fun unwrap(wrapped: ByteArray) = wrap(wrapped)
    }

    private fun temp() = Files.createTempDirectory("persona").toFile()

    @Test fun storedEncryptedAndDeletable() {
        val dir = temp()
        val store = PersonaStore(dir, Sealer(XorWrapper(7)))
        val person = Person("1", "Sam", "friend", "note", listOf(Msg(1, true, "secretword")))
        store.save(person)
        assertEquals(person, store.load("1"))
        assertFalse(String(File(dir, "1.bin").readBytes(), Charsets.ISO_8859_1).contains("secretword"))
        val other = PersonaStore(dir, Sealer(XorWrapper(8))) // a different key: listed as broken, kept on disk
        assertEquals(listOf("1"), other.all().second)
        assertTrue(File(dir, "1.bin").isFile)
        store.delete("1")
        assertNull(store.load("1"))
    }

    @Test fun backupCarriesPeopleBetweenKeys() {
        val from = PersonaStore(temp(), Sealer(XorWrapper(1)))
        from.save(Person("5", "Sam", messages = listOf(Msg(1, false, "hi"))))
        val root = temp()
        val data = Backup.create(root, "password".toCharArray(), from.export())
        val files = Backup.open(data, "password".toCharArray())
        val to = PersonaStore(temp(), Sealer(XorWrapper(2)))
        to.save(Person("9", "Old"))
        Backup.restore(root, files)
        to.restore(files)
        assertFalse(File(root, "persona").exists())
        assertNotNull(to.load("5"))
        assertNull(to.load("9"))
        to.restore(emptyMap()) // a backup from before this feature
        assertNotNull(to.load("5"))
    }
}
