package com.personal.assistant.actions

import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

/** ISO-8601 date-time to epoch milliseconds. Pure Kotlin (java.time). */
object IsoTime {
    /**
     * Accepts "2026-12-21T13:00:00Z", "2026-12-21T13:00:00+02:00" and local forms such as
     * "2026-12-21T13:00" or "2026-12-21T13:00:00" (read in [zone]). Returns null if it is not valid.
     */
    fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val s = text.trim()
        if (s.isEmpty()) return null
        try {
            return OffsetDateTime.parse(s).toInstant().toEpochMilli()
        } catch (e: DateTimeParseException) {
            // not an offset form, try the local form below
        }
        return try {
            LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
        } catch (e: DateTimeParseException) {
            null
        }
    }
}
