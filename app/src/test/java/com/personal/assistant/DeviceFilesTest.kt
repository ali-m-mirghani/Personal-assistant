package com.personal.assistant

import com.personal.assistant.data.Backup
import com.personal.assistant.files.DeviceFiles
import com.personal.assistant.files.DeviceFiles.Command
import com.personal.assistant.files.FileAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DeviceFilesTest {
    private fun dir() = Files.createTempDirectory("device").toFile()

    @Test fun commandsInBothLanguages() {
        assertEquals(Command.Search("التقرير"), DeviceFiles.command("ابحث عن ملف التقرير؟"))
        assertEquals(Command.Search("الفاتورة"), DeviceFiles.command("ابحث في ملفاتي عن الفاتورة"))
        assertEquals(Command.Search("report.pdf"), DeviceFiles.command("find file report.pdf"))
        assertEquals(Command.Create("أفكار.txt", "سطر\nثان"), DeviceFiles.command("أنشئ ملف أفكار: سطر\nثان"))
        assertEquals(Command.Create("plan.md", "# Plan: one"), DeviceFiles.command("create file plan.md: # Plan: one"))
        assertEquals(Command.Unsupported("a.exe"), DeviceFiles.command("create file a.exe: x"))
        assertEquals(Command.Open(3), DeviceFiles.command("افتح النتيجة ٣"))
        // The words about an attached file keep their meaning.
        assertNull(DeviceFiles.command("ابحث في الملف عن الاجتماع"))
        assertNull(DeviceFiles.command("search the file for meeting"))
        assertNull(DeviceFiles.command("ابحث عن مطعم"))
    }

    @Test fun namesCarryNoPath() {
        assertEquals("etcpasswd.txt", DeviceFiles.fileName("../etc/passwd"))
        assertEquals("report v1.2.txt", DeviceFiles.fileName("report v1.2"))
        assertEquals("a.md", DeviceFiles.fileName(".a.MD"))
        assertNull(DeviceFiles.fileName("..."))
        assertNull(DeviceFiles.fileName("x.doc"))
        val root = dir()
        assertNull(DeviceFiles.inside(root, "../out"))
        assertNull(DeviceFiles.inside(root, "Android/data"))
        assertEquals(File(root, "Documents/notes"), DeviceFiles.inside(root, "/Documents/notes/"))
    }

    @Test fun matchingIgnoresArabicSpellingDifferences() {
        assertTrue(DeviceFiles.matches("إدارة_المشروع.pdf", "ادارة المشروع"))
        assertTrue(DeviceFiles.matches("Sales Report 2026.xlsx", "report sales"))
        assertFalse(DeviceFiles.matches("report.txt", "invoice"))
    }

    @Test fun nothingIsOverwritten() {
        val root = dir()
        assertEquals("a.txt", DeviceFiles.createIn(root, "a.txt", "one"))
        assertEquals("a (2).txt", DeviceFiles.createIn(root, "a.txt", "two"))
        assertEquals("one", File(root, "a.txt").readText())
        assertEquals("two", File(root, "a (2).txt").readText())
    }

    @Test fun aNeighbourNamedLikeATemporaryFileIsLeftAlone() {
        val root = dir()
        File(root, "a.txt.tmp").writeText("mine")
        assertEquals("a.txt", DeviceFiles.createIn(root, "a.txt", "new"))
        assertEquals("mine", File(root, "a.txt.tmp").readText())
    }

    @Test fun searchSkipsHiddenAndAppFolders() {
        val root = dir()
        for (path in listOf("Documents/note.txt", ".hidden/note.txt", "Android/data/note.txt", "note.md")) {
            File(root, path).apply { parentFile!!.mkdirs(); writeText("x") }
        }
        val found = DeviceFiles.search(root, "note")
        assertEquals(listOf("note.md" to "", "note.txt" to "Documents"), found.hits.map { it.name to it.where })
        assertFalse(found.cut)
        repeat(DeviceFiles.MAX_HITS) { File(root, "note$it.txt").writeText("x") }
        assertTrue(DeviceFiles.search(root, "note").cut)
        assertTrue(DeviceFiles.search(root, "note") { true }.hits.isEmpty())
    }

    @Test fun switchesStartOffAndARestoreKeepsThemOff() {
        val root = dir()
        assertEquals(FileAccess.State(), FileAccess(root).load())
        val on = FileAccess.State(true, true, listOf(FileAccess.Folder("content://x/tree/a", "مستنداتي")))
        FileAccess(root).save(on)
        assertEquals(on, FileAccess(root).load())
        val backup = Backup.create(root, "secret1".toCharArray())
        val other = dir()
        Backup.restore(other, Backup.open(backup, "secret1".toCharArray()))
        assertEquals(on.copy(folders = false, all = false), FileAccess(other).load())
        // A backup made before this version leaves the phone's own choice in place.
        Backup.restore(root, emptyMap())
        assertEquals(on, FileAccess(root).load())
    }

    @Test fun theStorageCodeNeverDeletes() {
        for (name in listOf("DeviceFiles.kt", "AndroidDeviceStorage.kt")) {
            val text = File("src/main/java/com/personal/assistant/files/$name").readText()
            assertFalse(name, Regex("\\.delete\\w*\\(").containsMatchIn(text))
        }
    }
}
