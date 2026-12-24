package com.personal.assistant.ai

/** A ready writing style (idea 66). [prompt] is what the model is told; DEFAULT adds nothing. */
enum class WritingStyle(val id: String, val prompt: String) {
    DEFAULT("", ""),
    BRIEF("brief", "Answer in one short sentence."),
    FRIENDLY("friendly", "Be warm and friendly."),
    FORMAL("formal", "Be formal and polite."),
    SIMPLE("simple", "Use very simple everyday words.");

    companion object {
        fun of(id: String): WritingStyle = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** What the user told Anvo about themselves. It reaches the on-device model only, never an online service. */
data class Profile(
    val name: String = "",
    val job: String = "",
    val instructions: String = "",
    val style: WritingStyle = WritingStyle.DEFAULT
) {
    companion object {
        const val MAX_NAME = 30
        const val MAX_JOB = 60
        /** The model's context is small: every character here is taken from the conversation history. */
        const val MAX_INSTRUCTIONS = 200
    }
}
