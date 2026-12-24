package com.personal.assistant

import com.personal.assistant.data.DataWipe
import com.personal.assistant.features.SettingsSearch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SettingsToolsTest {
    private val titles = listOf("الخصوصية والأمان", "Privacy and security", "إشعارات الأذان", "مسح كل بياناتي")

    private fun found(query: String) = SettingsSearch.matches(query, titles)

    @Test fun arabicSpellingDifferencesDoNotMatter() {
        listOf("خصوصيه", "الامان", "أمان", "اشعارات", "الإشعارات", "الأذَان", "بيانات").forEach {
            assertTrue(it, found(it))
        }
    }

    @Test fun englishIgnoresCaseAndBlankMatchesAll() {
        assertTrue(found("PRIVACY"))
        assertTrue(found("security privacy"))
        assertTrue(found("  "))
    }

    @Test fun allWordsMustBeInOneTitle() {
        assertFalse(found("privacy الاذان"))
        assertFalse(found("طقس"))
    }

    @Test fun confirmationWord() {
        assertTrue(DataWipe.confirmed(" حذف "))
        assertTrue(DataWipe.confirmed("Delete"))
        assertFalse(DataWipe.confirmed("نعم"))
        assertFalse(DataWipe.confirmed(""))
    }

    @Test fun modelsStayUnlessAsked() {
        val root = Files.createTempDirectory("wipe").toFile()
        try {
            val files = File(root, "files")
            val cache = File(root, "cache")
            val model = File(files, "models/m.gguf")
            listOf(model, File(files, "chats/1.chat"), File(files, "memory.txt"), File(cache, "export/a.txt")).forEach {
                it.parentFile!!.mkdirs()
                it.writeText("x")
            }
            assertTrue(DataWipe.deleteFiles(files, cache, includeModels = false))
            assertTrue(model.isFile)
            assertTrue(files.list()!!.toList() == listOf("models") && cache.list()!!.isEmpty())
            assertTrue(DataWipe.deleteFiles(files, cache, includeModels = true))
            assertTrue(files.list()!!.isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }
}
