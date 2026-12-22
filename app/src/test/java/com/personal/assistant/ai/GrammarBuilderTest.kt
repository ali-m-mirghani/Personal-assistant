package com.personal.assistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GrammarBuilderTest {
    private fun golden(name: String) =
        javaClass.getResourceAsStream("/anvo/$name")!!.readBytes().toString(Charsets.UTF_8)

    /** The grammar the phase-7 numbers were measured with (eval/evallib.py build_gbnf, via make_goldens.py). */
    @Test fun matchesTheEvaluationGrammarByteForByte() {
        assertEquals(golden("golden_gbnf.txt"), GrammarBuilder.build(ToolSchemas.all))
    }

    @Test fun everyToolHasARuleAndIsInCall() {
        val g = GrammarBuilder.build(ToolSchemas.all)
        for (t in ToolSchemas.all) {
            val rule = "c-" + t.name.replace('_', '-')
            assertTrue(rule, g.contains("$rule ::= "))
            assertTrue(rule, g.lineSequence().first { it.startsWith("call ::=") }.contains(rule))
        }
    }

    @Test fun newToolNeedsNoChangeToTheBuilder() {
        val extra = ToolSchema(
            "set_volume", "Set the volume.",
            listOf(ParamSpec("level", ParamType.INT, true, 0, 100), ParamSpec("mode", ParamType.STRING, false, allowed = listOf("a", "b"))),
            requiresConfirmation = false
        )
        val g = GrammarBuilder.build(ToolSchemas.all + extra)
        assertTrue(g.contains("c-set-volume ::= "))
        assertTrue(g.contains("\"\\\"mode\\\"\" ws \":\" ws (\"\\\"a\\\"\" | \"\\\"b\\\"\")"))
    }

    @Test fun grammarForbidsAnythingButOneObject() {
        val g = GrammarBuilder.build(ToolSchemas.all)
        assertTrue(g.startsWith("root ::= call | reply\n"))
        // no rule lets text appear before the opening brace, so no <think> block can start
        assertTrue(g.lineSequence().first { it.startsWith("reply ::=") }.startsWith("reply ::= \"{\""))
    }
}
