package com.personal.assistant.features

import java.io.File

/** Idea 54: saved places and one-time reminders on arrival. */
class Places(directory: File) {
    data class Place(val name: String, val lat: Double, val lon: Double)
    data class Reminder(val id: Int, val place: String, val text: String)
    sealed interface Command {
        data class Save(val name: String) : Command
        data class Add(val place: String, val text: String) : Command
        object ListAll : Command
        data class Delete(val place: String) : Command
    }

    private val file = Lines(File(directory, "places.txt"), max = 60)
    private fun rows() = file.all().map { it.split('\t') }
    private fun clean(s: String) = s.replace('\t', ' ').trim()

    fun places() = rows().filter { it[0] == "P" && it.size == 4 }.map { Place(it[1], it[2].toDouble(), it[3].toDouble()) }
    fun reminders() = rows().filter { it[0] == "R" && it.size == 4 }.map { Reminder(it[1].toInt(), it[2], it[3]) }

    private fun write(places: List<Place>, reminders: List<Reminder>) = file.save(
        places.map { "P\t${it.name}\t${it.lat}\t${it.lon}" } + reminders.map { "R\t${it.id}\t${it.place}\t${it.text}" }
    )

    fun savePlace(name: String, lat: Double, lon: Double) =
        write(places().filterNot { it.name == clean(name) } + Place(clean(name), lat, lon), reminders())

    /** Null when the place is unknown or ten reminders are already waiting. */
    fun add(place: String, text: String): Reminder? {
        val known = places().firstOrNull { it.name == clean(place) } ?: return null
        val all = reminders()
        if (all.size >= 10) return null
        val r = Reminder((all.maxOfOrNull { it.id } ?: 0) + 1, known.name, clean(text))
        return if (write(places(), all + r)) r else null
    }

    fun remove(ids: Set<Int>) = write(places(), reminders().filterNot { it.id in ids })

    companion object {
        private val save = Regex("^(?:احفظ هذا المكان باسم|save this place as)\\s+(.+)$", RegexOption.IGNORE_CASE)
        private val add = Regex("^(?:ذكرني|ذكّرني|remind me) (?:حين|عندما|لما|when i) (?:أصل|اصل|get|arrive at) (?:إلى |الى )?(.+?)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)
        private val delete = Regex("^(?:احذف تذكير المكان|delete place reminder)\\s+(.+)$", RegexOption.IGNORE_CASE)

        fun parse(text: String): Command? {
            val t = text.trim()
            save.matchEntire(t)?.let { return Command.Save(it.groupValues[1].trim()) }
            add.matchEntire(t)?.let { return Command.Add(it.groupValues[1].trim(), it.groupValues[2].trim()) }
            delete.matchEntire(t)?.let { return Command.Delete(it.groupValues[1].trim()) }
            return if (t == "تذكيرات الأماكن" || t.equals("place reminders", true)) Command.ListAll else null
        }
    }
}
