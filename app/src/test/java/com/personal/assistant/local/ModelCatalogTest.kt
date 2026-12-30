package com.personal.assistant.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class ModelCatalogTest {
    private fun shippedJson() = File("src/main/assets/models.json").readText(Charsets.UTF_8)

    @Test fun shippedCatalogHasModelsForMAndLAndNoneForS() {
        val c = ModelCatalog.parse(shippedJson())
        val s = c.rawSpec(Tier.S)!! // the command model; its size and sha256 are those of the owner's own file
        assertEquals("functiongemma", s.format)
        assertEquals("anvo-fg-en-q8.gguf", s.file)
        assertEquals(2048, s.nCtx)
        val m = c.specFor(Tier.M)!!
        assertEquals("Qwen3-0.6B-Q4_K_M.gguf", m.file)
        assertEquals(396705472L, m.sizeBytes)
        assertEquals("ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a", m.sha256)
        assertEquals("json_gbnf", m.format)
        assertEquals("<think>\n\n</think>\n\n", m.assistantPrefix)
        assertEquals(2048, m.nCtx)
        val l = c.specFor(Tier.L)!!
        assertEquals(1107409472L, l.sizeBytes)
        assertTrue(c.confirmAllModelToolCalls)
    }

    private fun json(sha: String, file: String = "m.gguf", url: String = "https://h/x.gguf", size: String = "100") = """
        {"policy": {"confirm_all_model_tool_calls": false},
         "tiers": {"M": {"name": "n", "role": "tools_chat", "format": "json_gbnf", "file": "$file", "url": "$url",
                         "size_bytes": $size, "sha256": "$sha", "license": "l", "n_ctx": 2048}}}"""

    private val goodSha = "a".repeat(64)

    @Test fun emptyShaMeansTheModelIsNeverUsable() {
        assertNull(ModelCatalog.parse(json("")).specFor(Tier.M))
        assertNull(ModelCatalog.parse(json("abc")).specFor(Tier.M))
        assertEquals(Tier.M, ModelCatalog.parse(json(goodSha)).specFor(Tier.M)?.tier)
    }

    @Test fun unsafeFileNamesAndLinksAreRejected() {
        assertNull(ModelCatalog.parse(json(goodSha, file = "../x.gguf")).specFor(Tier.M))
        assertNull(ModelCatalog.parse(json(goodSha, file = "a/b.gguf")).specFor(Tier.M))
        assertNull(ModelCatalog.parse(json(goodSha, file = "x.bin")).specFor(Tier.M))
        assertNull(ModelCatalog.parse(json(goodSha, url = "http://h/x.gguf")).specFor(Tier.M))
        assertNull(ModelCatalog.parse(json(goodSha, size = "0")).specFor(Tier.M))
    }

    @Test fun policyDefaultsToConfirmingEverything() {
        assertFalse(ModelCatalog.parse(json(goodSha)).confirmAllModelToolCalls)
        assertTrue(ModelCatalog.parse("""{"tiers": {}}""").confirmAllModelToolCalls)
    }

    @Test fun badCatalogThrowsClearException() {
        for (bad in listOf("nope", "[]", "{}")) {
            try {
                ModelCatalog.parse(bad)
                fail("should reject $bad")
            } catch (e: ModelCatalogException) {
                // expected
            }
        }
    }
}
