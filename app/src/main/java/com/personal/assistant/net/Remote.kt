package com.personal.assistant.net

import com.personal.assistant.data.MiniJson
import com.personal.assistant.memory.FactSync
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.tasks.TaskSync
import java.time.ZonedDateTime
import com.personal.assistant.tasks.Task as Reminder

/** The phone's side of controlling the user's own computer. Blocking; call away from the screen's thread. */
class Remote(private val transport: Transport, private val keys: Keys) {

    class Card(val id: String, val question: String, val exact: String, val mayApprove: Boolean)

    /** [state] is waiting, running, done, refused or expired; the picture comes with a screenshot. */
    class Status(val state: String, val result: String, val image: String, val width: Int, val height: Int)

    /** Something the computer wants done here. [go] means it was approved and is to be done now. */
    class Task(val id: String, val question: String, val kind: String, val value: String, val mayApprove: Boolean, val go: Boolean)

    /** [mayAdd] is false when the computer takes nothing from the phone without being asked there. */
    class Reminders(val items: List<Reminder>, val mayAdd: Boolean)

    class Facts(val items: List<PersonalMemory.Fact>, val mayAdd: Boolean)

    class Refused(val code: Int) : Exception("HTTP $code")

    val ready: Boolean
        get() = keys.flag(Keys.ONLINE) && keys.get(Keys.PC_CONTROL).isNotBlank() && OwnAddress.accepts(keys.get(Keys.PC_URL))

    private fun post(path: String, body: Map<String, Any?>): Map<*, *> {
        // Checked at every request: the key must never travel to an address that is not the user's own.
        if (!ready) throw Refused(0)
        val reply = transport.send(
            "POST", keys.get(Keys.PC_URL).trim().trimEnd('/') + "/remote/" + path,
            mapOf("Authorization" to "Bearer " + keys.get(Keys.PC_CONTROL).trim()), MiniJson.stringify(body)
        )
        if (reply.code !in 200..299) throw Refused(reply.code)
        return MiniJson.parse(reply.text) as Map<*, *>
    }

    fun ask(text: String): Card = post("ask", mapOf("text" to text)).let {
        Card(it["id"] as String, it["question"] as String, it["exact"] as String, it["approve"] == true)
    }

    fun decide(id: String, yes: Boolean) {
        post("decide", mapOf("id" to id, "yes" to yes))
    }

    fun next(): Task? = post("next", emptyMap()).let {
        val id = it["id"] as? String ?: return null
        Task(id, it["question"] as String, it["kind"] as String, it["value"] as String, it["approve"] == true, it["go"] == true)
    }

    fun report(id: String, result: String) {
        post("report", mapOf("id" to id, "result" to result))
    }

    fun reminders(now: ZonedDateTime = ZonedDateTime.now()): Reminders = post("reminders", emptyMap()).let { reply ->
        Reminders((reply["items"] as List<*>).mapNotNull { TaskSync.read(it, now) }, reply["add"] == true)
    }

    /** Returns how many the computer did not have and took. */
    fun addReminders(items: List<Reminder>): Int = items.chunked(TaskSync.BATCH).sumOf { batch ->
        (post("reminders/add", mapOf("items" to batch.map { TaskSync.wire(it) }))["added"] as Number).toInt()
    }

    fun facts(): Facts = post("facts", emptyMap()).let { reply ->
        Facts((reply["items"] as List<*>).mapNotNull { FactSync.read(it) }, reply["add"] == true)
    }

    fun addFacts(items: List<PersonalMemory.Fact>): Int = items.chunked(FactSync.BATCH).sumOf { batch ->
        (post("facts/add", mapOf("items" to batch.map { FactSync.wire(it) }))["added"] as Number).toInt()
    }

    fun status(id: String): Status = post("state", mapOf("id" to id)).let {
        Status(
            it["state"] as String, it["result"] as? String ?: "", it["image"] as? String ?: "",
            (it["w"] as? Number)?.toInt() ?: 0, (it["h"] as? Number)?.toInt() ?: 0
        )
    }
}
