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
        /** Separate consent: typed text leaves the phone to a cloud model. */
        const val CLOUD = "cloud_model"
        const val CLOUD_URL = "cloud_url"
        const val CLOUD_KEY = "cloud_key"
        const val CLOUD_NAME = "cloud_name"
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
        const val GOOGLE_URL = "google_url"
        const val GOOGLE_SECRET = "google_secret"

        const val DEFAULT_CLOUD_URL = "https://api.groq.com/openai/v1"
        const val DEFAULT_CLOUD_NAME = "openai/gpt-oss-20b"
    }
}
