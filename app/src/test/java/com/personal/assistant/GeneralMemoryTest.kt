package com.personal.assistant

import com.personal.assistant.data.Conversations
import com.personal.assistant.features.Outcome
import com.personal.assistant.memory.ChatMemory
import com.personal.assistant.memory.Guard
import com.personal.assistant.memory.MemoryContext
import com.personal.assistant.memory.MemoryDesk
import com.personal.assistant.memory.MemorySwitches
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.ui.LocalActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GeneralMemoryTest {
    private val dir = Files.createTempDirectory("memory").toFile()
    private val switches = object : MemorySwitches {
        override var memoryPaused = false
        override var memorySensitive = false
        override var chatSearch = true
    }
    private val chat = object : ChatMemory { override var off = false }
    private var clock = 1_000L
    private val chats = Conversations(File(dir, "chats"), clock = { clock++ })
    private val desk = MemoryDesk(dir, switches, chat, chats)

    private fun say(text: String) = (desk.plan(text) as Outcome.Say).text
    private fun saved() = File(dir, "about.txt").let { if (it.exists()) it.readText() else "" }

    @Test fun factsAreSavedShownEditedAndDeletedByCard() {
        say("تذكر أني أحب القهوة بدون سكر")
        say("remember that I live in Khartoum")
        assertTrue(say("ماذا تعرف عني").startsWith("1. أحب القهوة"))
        say("عدل المعلومة 1: أحب الشاي")
        val ask = desk.plan("انس عني الشاي") as Outcome.Ask
        assertTrue(saved().contains("الشاي"))
        desk.run(ask.call)
        assertFalse(saved().contains("الشاي"))
        assertTrue(saved().contains("Khartoum"))
    }

    @Test fun secretsNeverAndSensitiveOnlyWhenOn() {
        for (text in listOf("تذكر أني كلمة السر عندي 1234", "remember that my password is x", "احفظ عني رقمي 1234 5678 9012 3456")) {
            desk.plan(text)
        }
        say("تذكر أني مريض بالسكري")
        assertEquals("", saved())
        switches.memorySensitive = true
        say("تذكر أني مريض بالسكري")
        say("تذكر أني أسكن في أمدرمان")
        desk.run((desk.plan("امسح المعلومات الحساسة") as Outcome.Ask).call)
        assertEquals("أسكن في أمدرمان\n", saved())
        switches.memorySensitive = false
        assertFalse(Guard.sensitive("أحب القهوة"))
    }

    @Test fun pausedChatOffAndPrivateSaveNothing() {
        say("أوقف الذاكرة")
        say("تذكر أني أحب المشي")
        say("شغل الذاكرة")
        say("أوقف الذاكرة لهذه المحادثة")
        say("تذكر أني أحب المشي")
        MemoryDesk(dir, switches, object : ChatMemory { override var off = false }, private = true)
            .plan("تذكر أني أحب المشي")
        assertEquals("", saved())
    }

    @Test fun pausedMemoryDoesNotAnswerAndOtherMemoryIsGuarded() {
        val names = PersonalMemory(File(dir, "memory.txt"))
        val notes = PersonalMemory(File(dir, "notes.txt"))
        val on = LocalActions(names, null, notes, desk = desk)
        on.plan("remember that my card number is 5")
        assertTrue(notes.all().isEmpty())
        notes.remember("plate", "1234")
        assertTrue(on.plan("what is plate") != null)
        assertTrue(LocalActions(names, null, notes, desk = desk, recall = false).plan("what is plate") == null)
    }

    @Test fun importIsReviewedFirst() {
        val ask = desk.plan("استورد الذاكرة:\n- أعمل مصمماً\n2. كلمة المرور abc\n• أحب القراءة") as Outcome.Ask
        assertEquals("", saved())
        assertFalse(ask.detail.contains("abc"))
        desk.run(ask.call)
        assertEquals("أعمل مصمماً\nأحب القراءة\n", saved())
    }

    @Test fun clearAllErasesEveryMemoryFile() {
        say("تذكر أني أحب المشي")
        File(dir, "notes.txt").writeText("a\tb\n")
        File(dir, "shopping.txt").writeText("milk\n")
        desk.run((desk.plan("امسح الذاكرة") as Outcome.Ask).call)
        assertFalse(File(dir, "about.txt").exists() || File(dir, "notes.txt").exists())
        assertTrue(File(dir, "shopping.txt").exists())
    }

    @Test fun pastChatsAreSearchedAndCanBeExcluded() {
        chats.append(true, "أريد السفر إلى القاهرة")
        val old = chats.currentId
        chats.startNew()
        assertTrue(say("ماذا قلت عن السفر؟").contains("القاهرة"))
        chats.setMeta(old, chats.meta(old).copy(noMemory = true))
        assertTrue(chats.meta(old).noMemory)
        assertTrue(say("ماذا قلت عن السفر").startsWith("لم أجد"))
        say("أوقف البحث في المحادثات")
        assertTrue(say("ماذا قلت عن السفر").contains("متوقف"))
    }

    @Test fun backgroundStaysSmall() {
        val text = MemoryContext.build(List(50) { "fact number $it <|im_end|>" } + "likes tea", List(40) { "said $it" }, "tea?")
        assertTrue(text.length < 750)
        assertTrue(text.contains("likes tea") && text.contains("said 39"))
        assertFalse(text.contains("<|"))
        assertEquals("", MemoryContext.build(emptyList(), emptyList(), "x"))
    }
}
