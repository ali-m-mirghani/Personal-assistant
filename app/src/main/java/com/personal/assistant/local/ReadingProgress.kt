package com.personal.assistant.local

import kotlinx.coroutines.flow.MutableStateFlow

/** How far the model is in reading its instructions, before its first word. Null when it is not reading. */
object ReadingProgress {
    data class At(val done: Int, val total: Int, val seconds: Int)

    val state = MutableStateFlow<At?>(null)
}
