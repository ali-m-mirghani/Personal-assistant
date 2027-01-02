package com.personal.assistant.desktop

import com.personal.assistant.memory.FactSync
import com.personal.assistant.tasks.TaskSync
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import javax.imageio.ImageIO

/**
 * What the phone may ask of the computer: offer a command, answer its card, and see how it went.
 * It needs its own key, separate from the model's, and runs nothing itself (see [Approvals]).
 */
class RemoteApi(
    private val key: () -> String?,
    private val approvals: Approvals,
    private val reminders: Reminders? = null,
    private val facts: Facts? = null,
    /** False when the user wants what comes from the phone approved at the computer alone. */
    private val phoneMayAdd: () -> Boolean = { false },
    private val parse: (String) -> Action?,
) {
    /** [key] is null while control from the phone is off: then there is nothing here. */
    fun handle(method: String, path: String, authorization: String, body: ByteArray): Pair<Int, String> {
        val expected = key() ?: return error(404, "off")
        if (!MessageDigest.isEqual(authorization.toByteArray(), "Bearer $expected".toByteArray())) return error(401, "key")
        if (method != "POST") return error(404, "path")
        val sent = runCatching { Json.read(body.decodeToString()) as Map<*, *> }.getOrNull() ?: return error(400, "json")
        val id = sent["id"] as? String ?: ""
        return when (path) {
            "/v1/remote/ask" -> {
                val action = parse(sent["text"] as? String ?: "")?.takeIf { it !is Action.Phone }
                    ?: return error(422, "not a command")
                val request = approvals.offer(action, remote = true) ?: return error(409, "busy")
                200 to Json.write(
                    mapOf(
                        "id" to request.id, "question" to action.question(), "exact" to action.exact,
                        "approve" to approvals.may(Device.PHONE, request),
                    )
                )
            }
            "/v1/remote/decide" ->
                if (approvals.decide(id, sent["yes"] == true, Device.PHONE)) 200 to "{}" else error(403, "not allowed")
            "/v1/remote/next" -> {
                val (request, go) = approvals.forPhone() ?: return 200 to "{}"
                val action = request.action as Action.Phone
                200 to Json.write(
                    mapOf(
                        "id" to request.id, "question" to action.question(), "kind" to action.kind,
                        "value" to action.value, "approve" to approvals.may(Device.PHONE, request), "go" to go,
                    )
                )
            }
            "/v1/remote/report" -> {
                approvals.report(id, (sent["result"] as? String ?: "").take(500))
                200 to "{}"
            }
            "/v1/remote/state" -> {
                val request = approvals.get(id) ?: return error(404, "gone")
                val reply = mutableMapOf<String, Any?>("state" to request.state, "result" to request.result)
                val action = request.action
                if (request.state == "done" && action is Action.Screenshot) reply.putAll(picture(action.file))
                200 to Json.write(reply)
            }
            "/v1/remote/reminders" -> {
                val here = reminders ?: return error(404, "path")
                200 to Json.write(mapOf("items" to here.shared().map { TaskSync.wire(it) }, "add" to phoneMayAdd()))
            }
            "/v1/remote/reminders/add" -> {
                val here = reminders ?: return error(404, "path")
                if (!phoneMayAdd()) return error(403, "not allowed")
                200 to Json.write(mapOf("added" to here.receive(sent["items"] as? List<*> ?: emptyList<Any>())))
            }
            "/v1/remote/facts" -> {
                val here = facts ?: return error(404, "path")
                200 to Json.write(mapOf("items" to here.shared().map { FactSync.wire(it) }, "add" to phoneMayAdd()))
            }
            "/v1/remote/facts/add" -> {
                val here = facts ?: return error(404, "path")
                if (!phoneMayAdd()) return error(403, "not allowed")
                200 to Json.write(mapOf("added" to here.receive(sent["items"] as? List<*> ?: emptyList<Any>())))
            }
            else -> error(404, "path")
        }
    }

    private fun error(code: Int, why: String) = code to Json.write(mapOf("error" to why))

    /** The screenshot made small enough to send; the real size goes with it, for taps. */
    private fun picture(file: File): Map<String, Any> {
        val full = runCatching { ImageIO.read(file) }.getOrNull() ?: return emptyMap()
        val width = minOf(full.width, 1280)
        val height = full.height * width / full.width
        val small = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        small.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(full, 0, 0, width, height, null)
            dispose()
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(small, "jpg", out)
        return mapOf("image" to Base64.getEncoder().encodeToString(out.toByteArray()), "w" to full.width, "h" to full.height)
    }
}
