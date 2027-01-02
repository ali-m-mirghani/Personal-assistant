package com.personal.assistant.net

/** The online settings and the user's own keys. Stored encrypted on the phone (see AndroidKeys). */
interface Keys {
    fun get(id: String): String
    fun set(id: String, value: String)

    fun flag(id: String): Boolean = get(id) == "1"
    fun flag(id: String, on: Boolean) = set(id, if (on) "1" else "")

    companion object {
        /** Off by default: nothing goes to the internet except the model download. */
        const val ONLINE = "online_mode"
        const val SEARCH_KEY = "search_key"
        const val EXA_KEY = "exa_key"
        const val BRAVE_KEY = "brave_key"
        const val SERPER_KEY = "serper_key"
        /** A [SearchProvider] name to try first; empty means automatic. */
        const val SEARCH_PROVIDER = "search_provider"
        const val SEARCH_NO_FALLBACK = "search_no_fallback"
        /** A second cloud model, used when the first one fails. */
        const val CLOUD2_URL = "cloud2_url"
        const val CLOUD2_KEY = "cloud2_key"
        const val CLOUD2_NAME = "cloud2_name"
        /** Separate consent: typed text leaves the phone to a cloud model. */
        const val CLOUD = "cloud_model"
        const val CLOUD_URL = "cloud_url"
        const val CLOUD_KEY = "cloud_key"
        const val CLOUD_NAME = "cloud_name"
        /** "low", "medium", "high", or empty for the model's own choice. */
        const val CLOUD_EFFORT = "cloud_effort"
        /** A model on the user's own computer (Ollama or llama.cpp server), reached at a private address. */
        const val PC_URL = "pc_url"
        /** The key the computer's app shows. Empty for a server that asks for none. */
        const val PC_KEY = "pc_key"
        /** "url fingerprint" from a pairing code: the certificate that address must present. */
        const val PC_PIN = "pc_pin"
        /** The computer's second key, for commands. Empty while control is off there. */
        const val PC_CONTROL = "pc_control"
        const val PC_NAME = "pc_name"
        const val TELEGRAM_TOKEN = "telegram_token"
        const val TELEGRAM_CHAT = "telegram_chat"
        const val HA_URL = "ha_url"
        const val HA_TOKEN = "ha_token"
        const val GITHUB_TOKEN = "github_token"
        const val GITHUB_REPO = "github_repo"
        const val NOTION_TOKEN = "notion_token"
        const val NOTION_PAGE = "notion_page"
        const val MCP_URL = "mcp_url"
        const val MCP_TOKEN = "mcp_token"
        /** What signing in to the MCP server saved, as JSON. */
        const val MCP_OAUTH = "mcp_oauth"
        const val GOOGLE_URL = "google_url"
        const val GOOGLE_SECRET = "google_secret"

        const val DEFAULT_PC_NAME = "qwen3.5:2b"
        const val DEFAULT_CLOUD_URL = "https://api.groq.com/openai/v1"
        const val DEFAULT_CLOUD_NAME = "openai/gpt-oss-20b"
    }
}
