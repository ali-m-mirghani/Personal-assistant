package com.personal.assistant

import com.personal.assistant.features.Markdown
import com.personal.assistant.features.Markdown.Block
import com.personal.assistant.features.Markdown.Span
import com.personal.assistant.features.MathText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    private fun words(spans: List<Span>) = spans.joinToString("") { it.text }

    @Test fun plainAnswersStayAsTheyAre() {
        val text = "المهام:\nاتصل بأمي — 5:00\nفي ملف my_file_name.txt والناتج 5 * 3 * 2"
        assertEquals(listOf(Block.Paragraph(listOf(Span(text)))), Markdown.parse(text))
        assertEquals(text, Markdown.plain(text))
        val money = "دفعت \$5 ثم \$10"
        assertEquals(money, Markdown.plain(money))
    }

    @Test fun blocks() {
        val blocks = Markdown.parse(
            "## عنوان\n\n- أول\n  - تحته\n1. ثانٍ\n> اقتباس\n\n---\n```kotlin\nval a = 1 * 2\n\n# not a heading\n```\n" +
                "| الاسم | العمر |\n|---|:--:|\n| سارة | 30 |\n| علي |"
        )
        assertEquals(2, (blocks[0] as Block.Heading).level)
        assertEquals("أول", words((blocks[1] as Block.Item).spans))
        assertEquals(1, (blocks[2] as Block.Item).depth)
        assertEquals("1.", (blocks[3] as Block.Item).marker)
        assertEquals("اقتباس", words((blocks[4] as Block.Quote).spans))
        assertEquals(Block.Rule, blocks[5])
        assertEquals(Block.Code("kotlin", "val a = 1 * 2\n\n# not a heading"), blocks[6])
        val table = blocks[7] as Block.Table
        assertEquals(listOf("الاسم", "العمر"), table.header.map(::words))
        assertEquals(listOf(listOf("سارة", "30"), listOf("علي", "")), table.rows.map { it.map(::words) })
        assertEquals(8, blocks.size)
    }

    @Test fun aFenceStillBeingWrittenIsCode() =
        assertEquals(listOf(Block.Code("py", "print(1)")), Markdown.parse("```py\nprint(1)"))

    @Test fun inlineMarks() {
        assertEquals(
            listOf(Span("a "), Span("b", bold = true), Span(" "), Span("c", italic = true), Span(" "), Span("d*e", code = true)),
            Markdown.inline("a **b** *c* `d*e`")
        )
        assertEquals(listOf(Span("مهم", bold = true)), Markdown.inline("**مهم**"))
        assertEquals(listOf(Span("site", link = "https://a.example/x")), Markdown.inline("[site](https://a.example/x)"))
        assertEquals("*not*", words(Markdown.inline("\\*not\\*")))
        assertEquals("a ** b", words(Markdown.inline("a ** b")))
        assertEquals("**", words(Markdown.inline("**")))
    }

    @Test fun formulas() {
        assertEquals("x² + y₁ = (a+1)/2", MathText.render("x^2 + y_{1} = \\frac{a+1}{2}"))
        assertEquals("√2 × π ≤ 90°", MathText.render("\\sqrt{2} \\times \\pi \\le 90^\\circ"))
        assertEquals(listOf(Block.Math("E = mc²")), Markdown.parse("\$\$\nE = mc^2\n\$\$"))
        assertEquals(listOf(Block.Math("a/b")), Markdown.parse("\\[\\frac{a}{b}\\]"))
        assertEquals("حيث x² موجب", Markdown.plain("حيث \$x^2\$ موجب"))
        // A lone opening mark is left as text.
        assertTrue(Markdown.parse("\$\$ لا إغلاق").single() is Block.Paragraph)
    }
}
