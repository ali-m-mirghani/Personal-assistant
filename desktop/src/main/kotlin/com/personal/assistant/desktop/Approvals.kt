package com.personal.assistant.desktop

import java.io.File
import java.util.concurrent.Executors

enum class Device { COMPUTER, PHONE }

/** Who may say yes to what the phone asks for. Chosen on the computer only. */
enum class Who { BOTH, COMPUTER, PHONE }

class Request(val id: String, val action: Action, val remote: Boolean, val at: Long) {
    /** waiting, approved (for the phone to fetch), running, done, refused or expired. */
    @Volatile var state = "waiting"
    @Volatile var result = ""
}

/**
 * The only place an [Action] is run, and only after a yes from a device allowed to give it. One request
 * waits at a time, and the first answer settles it.
 */
class Approvals(
    private val who: () -> Who,
    private val stepAside: (Boolean) -> Unit,
    private val log: File,
    private val changed: (Request) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var current: Request? = null
    // Kept so that the phone still hears how its request ended after something replaced it.
    private var previous: Request? = null
    private var count = 0
    private val worker = Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }

    /**
     * Null when something else is still open: the phone cannot push a request aside, so what is on the
     * card cannot change under a finger. Typing at the computer replaces what waits.
     */
    @Synchronized
    fun offer(action: Action, remote: Boolean): Request? {
        expire()
        val open = current
        if (open != null && open.state == "running") return null
        if (open != null && (open.state == "waiting" || open.state == "approved")) {
            if (remote) return null
            finish(open, "refused")
        }
        // Not guessable, so an old answer cannot settle a new request.
        val request = Request("${++count}-${LocalModel.newKey().take(12)}", action, remote, clock())
        previous = current
        current = request
        changed(request)
        return request
    }

    fun may(device: Device, request: Request): Boolean =
        if (!request.remote && request.action !is Action.Phone) device == Device.COMPUTER
        else when (who()) {
            Who.BOTH -> true
            Who.COMPUTER -> device == Device.COMPUTER
            Who.PHONE -> device == Device.PHONE
        }

    /** False when this answer does not count. Either side may always say no to what comes from or goes to the phone. */
    @Synchronized
    fun decide(id: String, yes: Boolean, device: Device): Boolean {
        expire()
        val request = current?.takeIf { it.id == id && it.state == "waiting" } ?: return false
        if (!may(device, request) && (yes || (device != Device.COMPUTER && !request.remote && request.action !is Action.Phone))) return false
        Action.note(log, request.action, yes)
        if (!yes) {
            finish(request, "refused")
            return true
        }
        if (request.action is Action.Phone) {
            request.state = "approved"
            changed(request)
            return true
        }
        request.state = "running"
        changed(request)
        worker.execute { perform(request) }
        return true
    }

    /**
     * What the phone has to look at: a card waiting, or an approved request. The second is true once
     * only, so that nothing runs twice.
     */
    @Synchronized
    fun forPhone(): Pair<Request, Boolean>? {
        expire()
        val request = current?.takeIf { it.action is Action.Phone } ?: return null
        return when (request.state) {
            "waiting" -> request to false
            "approved" -> {
                request.state = "running"
                changed(request)
                request to true
            }
            else -> null
        }
    }

    /** The phone says how it went. */
    @Synchronized
    fun report(id: String, result: String) {
        val request = current?.takeIf { it.id == id && it.state == "running" && it.action is Action.Phone } ?: return
        request.result = result
        finish(request, "done")
    }

    @Synchronized
    fun get(id: String): Request? {
        expire()
        return listOfNotNull(current, previous).firstOrNull { it.id == id }
    }

    /** What the phone asked for, or has to do, is dropped after two minutes without an answer. */
    @Synchronized
    fun expire() {
        val request = current ?: return
        val phone = request.action is Action.Phone
        if (clock() - request.at <= 120_000) return
        if ((request.remote || phone) && (request.state == "waiting" || request.state == "approved")) finish(request, "expired")
        else if (phone && request.state == "running") {
            request.result = tr("لم يؤكد الهاتف التنفيذ.", "The phone did not confirm it was done.")
            finish(request, "done")
        }
    }

    private fun finish(request: Request, state: String) {
        request.state = state
        changed(request)
    }

    private fun perform(request: Request) {
        val action = request.action
        val result = runCatching {
            if (action.needsScreen) {
                stepAside(true)
                // The window takes a moment to go, and the one behind it to take the keyboard.
                Thread.sleep(700)
            }
            try {
                action.run()
            } finally {
                if (action.needsScreen) stepAside(false)
            }
        }
        request.result = result.getOrElse { tr("تعذر: ", "Failed: ") + it.message.orEmpty() }
        finish(request, "done")
    }
}
