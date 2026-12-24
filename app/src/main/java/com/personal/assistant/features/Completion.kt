package com.personal.assistant.features

/** The "work finished" notification (idea 62): what happened, never what was said. */
object Completion {
    enum class Kind { DONE, FAILED, WAITING, DOWNLOADED }
}

/** Whether the conversation is in front of the user: an Anvo activity is started and shows the chat. */
object ChatPresence {
    private var started = 0
    private var shown = 0
    private var covers = 0

    @get:Synchronized
    val visible: Boolean get() = started > 0 && shown > 0 && covers == 0

    @Synchronized fun activityStarted() { started++ }
    @Synchronized fun activityStopped() { if (started > 0) started-- }
    @Synchronized fun chatShown() { shown++ }
    @Synchronized fun chatHidden() { if (shown > 0) shown-- }
    /** The app lock over the chat. */
    @Synchronized fun covered(on: Boolean) { if (on) covers++ else if (covers > 0) covers-- }
}
