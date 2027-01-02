package com.personal.assistant.net

/** The services offered by name on both devices. Each still needs the user's own account and sign-in. */
object Connectors {
    class Entry(val id: String, val name: String, val url: String)

    val all = listOf(
        Entry("canva", "Canva", "https://mcp.canva.com/mcp"),
        Entry("adobe", "Adobe", "https://adobe-creativity.adobe.io/mcp"),
        Entry("elevenlabs", "ElevenLabs", "https://api.elevenlabs.io/v1/mcp"),
        Entry("arcads", "Arcads", "https://mcp.arcads.ai"),
        Entry("picsart", "Picsart", "https://api.picsart.com/gen-ai/mcp"),
        Entry("hyperframes", "HyperFrames by HeyGen", "https://mcp.heygen.com/mcp/hyperframes/"),
        Entry("higgsfield", "Higgsfield", "https://mcp.higgsfield.ai/mcp"),
        Entry("runway", "Runway", "https://mcp.runwayml.com/mcp"),
        Entry("montage", "Montage", "https://app.getmontage.ai/mcp"),
        Entry("shortyedit", "Shortyedit", "https://mcp.shortyedit.com/mcp"),
        Entry("stewdio", "Stewdio", "https://mcp.stewdio.ai/mcp")
    )
}
