package com.personal.assistant.data

import java.time.Instant
import java.time.ZoneId

/** Groups an already ordered list of chats under headings (idea 64). */
object ChatSections {
    enum class Section { PINNED, TODAY, WEEK, OLDER }

    fun of(pinned: Boolean, time: Long, now: Long, zone: ZoneId): Section {
        if (pinned) return Section.PINNED
        val day = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when {
            !day.isBefore(today) -> Section.TODAY
            day.isAfter(today.minusDays(7)) -> Section.WEEK
            else -> Section.OLDER
        }
    }

    fun group(chats: List<Conversations.Summary>, now: Long, zone: ZoneId): List<Pair<Section, List<Conversations.Summary>>> {
        val groups = chats.groupBy { of(it.pinned, it.time, now, zone) }
        return Section.entries.mapNotNull { s -> groups[s]?.let { s to it } }
    }
}
