package com.personal.assistant.local

import com.personal.assistant.data.MiniJson
import com.personal.assistant.data.MiniJsonException

/** One row of assets/models.json: the model of a memory tier. */
data class ModelSpec(
    val tier: Tier,
    val name: String,
    val role: String,
    val format: String,
    val file: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String,
    val license: String,
    val nCtx: Int,
    val assistantPrefix: String,
) {
    /**
     * A model may be downloaded and loaded only when everything needed to check it is present:
     * an https link, a plain .gguf file name, a size and a full SHA-256. An empty sha256 means "never load"
     * (SPEC.md 14.3): the app does not trust a file it cannot verify.
     */
    val usable: Boolean
        get() = role != "none" && url.startsWith("https://") && SAFE_FILE.matches(file) &&
            (file.endsWith(".gguf") || (role == "stt" && file.endsWith(".bin"))) && sizeBytes > 0 && SHA256.matches(sha256)

    val sizeMb: Long get() = MemoryPolicy.fileMb(sizeBytes)

    companion object {
        private val SAFE_FILE = Regex("[A-Za-z0-9._-]{1,120}")
        private val SHA256 = Regex("[0-9a-fA-F]{64}")
    }
}

class ModelCatalogException(message: String) : Exception(message)

/** The parsed models.json: one spec per tier plus the policy flags. */
class ModelCatalog(private val specs: Map<Tier, ModelSpec>, val confirmAllModelToolCalls: Boolean) {

    /** The model of [tier] if it is complete and may be used, else null (tier S has none). */
    fun specFor(tier: Tier): ModelSpec? = specs[tier]?.takeIf { it.usable }

    /** The row as written, even when it is incomplete (for diagnostics). */
    fun rawSpec(tier: Tier): ModelSpec? = specs[tier]

    companion object {
        val EMPTY = ModelCatalog(emptyMap(), confirmAllModelToolCalls = true)

        /** Throws [ModelCatalogException] when the file is not valid JSON of the expected shape. */
        fun parse(json: String): ModelCatalog {
            val root = try {
                MiniJson.parse(json) as? Map<*, *>
            } catch (e: MiniJsonException) {
                throw ModelCatalogException("models.json is not valid JSON: ${e.message}")
            } ?: throw ModelCatalogException("models.json must be an object")
            val tiers = root["tiers"] as? Map<*, *> ?: throw ModelCatalogException("models.json has no tiers")
            val out = LinkedHashMap<Tier, ModelSpec>()
            for ((k, v) in tiers) {
                val tier = Tier.parse(k.toString()) ?: continue
                val m = v as? Map<*, *> ?: continue
                out[tier] = ModelSpec(
                    tier = tier,
                    name = m.str("name"),
                    role = m.str("role"),
                    format = m.str("format"),
                    file = m.str("file"),
                    url = m.str("url"),
                    sizeBytes = (m["size_bytes"] as? Number)?.toLong() ?: 0L,
                    sha256 = m.str("sha256").lowercase(),
                    license = m.str("license"),
                    nCtx = (m["n_ctx"] as? Number)?.toInt()?.takeIf { it in 256..8192 } ?: MemoryPolicy.nCtx(tier),
                    assistantPrefix = m.str("assistant_prefix"),
                )
            }
            val policy = root["policy"] as? Map<*, *>
            val confirmAll = policy?.get("confirm_all_model_tool_calls") as? Boolean ?: true
            return ModelCatalog(out, confirmAll)
        }

        private fun Map<*, *>.str(key: String): String = (this[key] as? String) ?: ""
    }
}
