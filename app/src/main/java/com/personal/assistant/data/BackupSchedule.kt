package com.personal.assistant.data

object BackupSchedule {
    /** [last] is the epoch day of the last copy, 0 for none. A clock set back also counts as due. */
    fun due(last: Long, today: Long) = last == 0L || today - last >= 7 || today < last
}
