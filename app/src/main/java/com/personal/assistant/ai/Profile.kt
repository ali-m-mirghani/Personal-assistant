package com.personal.assistant.ai

import com.personal.assistant.features.Extra
import com.personal.assistant.features.Extras

/** A ready writing style (idea 66). [prompt] is what the model is told; DEFAULT adds nothing. */
enum class WritingStyle(val id: String, val prompt: String, val extra: Extra? = null) {
    DEFAULT("", ""),
    BRIEF("brief", "Answer in one short sentence."),
    FRIENDLY("friendly", "Be warm and friendly."),
    FORMAL("formal", "Be formal and polite."),
    SIMPLE("simple", "Use very simple everyday words."),
    COMPANION("companion", "Be a chatty, warm companion: react to what the user says and offer a fun topic.", Extra.COMPANION),
    STUBBORN("stubborn", "Be playfully stubborn: grumble or tease before answering, but still help. Never insult.", Extra.STUBBORN);

    companion object {
        /** A locked style falls back to DEFAULT and comes back when it is opened again. */
        fun of(id: String): WritingStyle =
            entries.firstOrNull { it.id == id && (it.extra == null || Extras.on(it.extra)) } ?: DEFAULT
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
