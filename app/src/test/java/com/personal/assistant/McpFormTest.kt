package com.personal.assistant

import com.personal.assistant.data.MiniJson
import com.personal.assistant.net.McpForm
import org.junit.Assert.assertEquals
import org.junit.Test

class McpFormTest {
    private val fields = McpForm.fields(
        MiniJson.parse("""{"properties":{"n":{"type":"integer"},"q":{"type":"string"},"b":{"type":"boolean"}},"required":["q"]}""") as Map<*, *>
    )

    @Test fun requiredComesFirst() = assertEquals("q", fields.first().name)

    @Test fun typedValuesBecomeJson() = assertEquals(
        "mcp t {\"q\": \"a\", \"n\": 3, \"b\": false}",
        McpForm.command("t", fields, mapOf("q" to "a", "n" to "3", "b" to "false")).first
    )

    @Test fun missingAndWrongFieldsAreNamed() {
        assertEquals("q", McpForm.command("t", fields, emptyMap()).second)
        assertEquals("n", McpForm.command("t", fields, mapOf("q" to "a", "n" to "x")).second)
    }
}
