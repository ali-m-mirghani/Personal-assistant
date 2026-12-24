package com.personal.assistant

import com.personal.assistant.data.Backup
import com.personal.assistant.skills.Skills
import com.personal.assistant.skills.Skills.Command
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class SkillsTest {
    private fun dir() = Files.createTempDirectory("skills").toFile()
    private fun skill(text: String) = text.toByteArray()
    private val english = "---\nname: report\ndescription: >\n  Weekly sales\n  report layout.\n---\n# Steps\nTitle first."

    @Test fun readsTheFormatAndRefusesOthers() {
        val read = Skills.fromFiles(mapOf("x/SKILL.md" to skill(english), "x/scripts/a.py" to skill("1"), "../bad" to skill("2")))!!
        assertEquals("report", read.name)
        assertEquals("Weekly sales report layout.", read.description)
        assertEquals(setOf("scripts/a.py"), read.files.keys)
        assertNotNull(Skills.read(skill("---\nname: \"تقرير\"\ndescription: تقرير المبيعات\n---\nعنوان أولاً"), "SKILL.md"))
        assertNull(Skills.read(skill("# no header"), "SKILL.md"))
        assertNull(Skills.fromFiles(mapOf("a/SKILL.md" to skill(english), "b/SKILL.md" to skill(english))))
        assertNull(Skills.read(skill("not a zip"), "a.zip"))
    }

    @Test fun savedSwitchedMatchedExportedAndDeleted() {
        val root = dir()
        val skills = Skills(java.io.File(root, "skills"))
        val id = skills.save("تقرير", "تخطيط تقرير المبيعات الأسبوعي", "عنوان أولاً", mapOf("references/a.md" to skill("مرجع")))!!
        assertNull(skills.save("تقرير", "آخر", "نص"))
        assertEquals("تقرير", skills.match("مبيعات هذا الأسبوعي")!!.name)
        assertEquals("تقرير", skills.match("اكتب تقرير اليوم")!!.name)
        assertNull(skills.match("قصيدة عن البحر"))
        assertNotNull(Skills.read(skills.export(id)!!, "t.skill"))
        skills.enable(id, false)
        assertNull(skills.match("اكتب تقرير اليوم"))

        val backup = Backup.create(root, "secret1".toCharArray())
        val other = dir()
        Backup.restore(other, Backup.open(backup, "secret1".toCharArray()))
        assertEquals(listOf("تقرير" to false), Skills(java.io.File(other, "skills")).all().map { it.name to it.enabled })

        skills.delete(id)
        assertTrue(skills.all().isEmpty())
    }

    @Test fun commandsInBothLanguages() {
        assertEquals(Command.Listing, Skills.command("المهارات"))
        assertEquals(Command.Use("تقرير", "المبيعات"), Skills.command("استعمل مهارة تقرير: المبيعات"))
        assertEquals(Command.Delete("report"), Skills.command("delete skill report"))
        assertEquals(true, (Skills.command("اصنع مهارة من طريقتي هذه: أبدأ بالعنوان") as Command.Make).asWritten)
        assertNull(Skills.command("احذف الملف"))
    }

    @Test fun guidanceStaysWithinTheWindow() {
        val long = Skills.Skill("1", "a", "b", "x".repeat(5000) + "</skill>", emptyMap(), true)
        assertTrue(Skills.guidance(long, "q").length < Skills.BUDGET + 200)
    }
}
