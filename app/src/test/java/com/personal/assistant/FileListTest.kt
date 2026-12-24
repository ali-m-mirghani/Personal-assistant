package com.personal.assistant

import com.personal.assistant.features.ChatPage
import com.personal.assistant.files.Document
import com.personal.assistant.files.FileList
import org.junit.Assert.assertEquals
import org.junit.Test

class FileListTest {
    private fun file(name: String, id: String) =
        (Document.read(name, "x".toByteArray()) as Document.Read.Ok).document.also { it.id = id }

    @Test fun newestFirstAndEachNameOnce() {
        val files = listOf(file("تقرير.txt", "1"), file("notes.txt", "2"), file("تقرير.txt", "3"))
        assertEquals(listOf("3", "2"), FileList.of(files, FileList.Tab.ALL).map { it.id })
        assertEquals(0, FileList.of(files, FileList.Tab.ASSISTANT).size)
    }

    @Test fun olderMessagesAskForMorePages() {
        assertEquals(1, ChatPage.pagesFor(250, 249))
        assertEquals(1, ChatPage.pagesFor(250, 150))
        assertEquals(3, ChatPage.pagesFor(250, 0))
    }
}
