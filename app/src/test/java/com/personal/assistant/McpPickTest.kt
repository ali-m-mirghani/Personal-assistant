package com.personal.assistant

import com.personal.assistant.data.MiniJson
import com.personal.assistant.net.McpPick
import com.personal.assistant.net.McpTool
import org.junit.Assert.assertEquals
import org.junit.Test

class McpPickTest {
    private val make = McpTool("make_design", "Create a design",
        MiniJson.parse("""{"properties":{"title":{"type":"string"},"pages":{"type":"integer"}},"required":["title"]}""") as Map<*, *>)
    private val list = McpTool("list_files", "List your files", emptyMap<Any, Any>())

    @Test fun onlyTheExplicitPhraseAsks() {
        assertEquals("a poster", McpPick.request("use connector: a poster"))
        assertEquals("ملصق", McpPick.request("استعمل الموصل: ملصق"))
        assertEquals(null, McpPick.request("a poster"))
    }

    @Test fun theChoiceMustBeOneOfferedTool() {
        assertEquals("make_design", McpPick.chosen("make_design.", listOf(make, list))?.name)
        assertEquals(null, McpPick.chosen("delete_all", listOf(make, list)))
        assertEquals(null, McpPick.chosen("make_design or list_files", listOf(make, list)))
    }

    @Test fun argumentsMustFitTheSchema() {
        assertEquals("mcp make_design {\"title\": \"x\"}", McpPick.command(make, "```json\n{\"title\": \"x\"}\n```"))
        assertEquals(null, McpPick.command(make, "{\"pages\": 2}"))
        assertEquals(null, McpPick.command(make, "{\"title\": \"x\", \"other\": 1}"))
        assertEquals(null, McpPick.command(make, "{\"title\": \"x\", \"pages\": \"2\"}"))
    }
}
