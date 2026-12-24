package com.personal.assistant.files

/** Idea 21: the files of a conversation as listed. */
object FileList {
    enum class Tab { ALL, MINE, ASSISTANT }

    /** Newest first, each name once with its latest version. [files] may be in any order. */
    fun of(files: List<Document>, tab: Tab): List<Document> =
        files.sortedByDescending { it.id.toLongOrNull() ?: 0L }.distinctBy { it.name }.filter {
            when (tab) {
                Tab.ALL -> true
                Tab.MINE -> !it.fromAssistant
                Tab.ASSISTANT -> it.fromAssistant
            }
        }
}
