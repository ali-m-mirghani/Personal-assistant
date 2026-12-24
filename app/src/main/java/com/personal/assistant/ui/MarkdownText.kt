package com.personal.assistant.ui

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.QuoteSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.features.Markdown
import com.personal.assistant.lang.LanguageDetector

/** A run of text for one selectable view, or a block that needs a view of its own. */
private sealed interface Part {
    data class Flow(val blocks: List<Markdown.Block>) : Part
    data class Alone(val block: Markdown.Block) : Part
}

private fun parts(text: String): List<Part> {
    val out = ArrayList<Part>()
    val flow = ArrayList<Markdown.Block>()
    fun flush() {
        if (flow.isNotEmpty()) out.add(Part.Flow(flow.toList()))
        flow.clear()
    }
    Markdown.parse(text).forEach {
        if (it is Markdown.Block.Code || it is Markdown.Block.Table || it is Markdown.Block.Math) {
            flush()
            out.add(Part.Alone(it))
        } else flow.add(it)
    }
    flush()
    return out
}

/** An answer with its Markdown drawn (idea 60). Text keeps the system selection toolbar. */
@Composable
fun MarkdownText(
    text: String, color: Color, modifier: Modifier = Modifier,
    family: FontFamily = FontFamily.SansSerif, lineScale: Float = 1.15f
) {
    val parts = remember(text) { parts(text) }
    val indent = with(LocalDensity.current) { 20.dp.roundToPx() }
    val colors = MaterialTheme.colorScheme
    val codeBack = colors.surfaceVariant.toArgb()
    val muted = colors.onSurfaceVariant.toArgb()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        parts.forEach { part ->
            when (part) {
                is Part.Flow -> {
                    val styled = remember(part, indent, codeBack, muted) { spanned(part.blocks, indent, codeBack, muted) }
                    NativeSelectableText(styled, color, Modifier.fillMaxWidth(), family, lineScale)
                }
                is Part.Alone -> when (val block = part.block) {
                    is Markdown.Block.Code -> CodeBlock(block)
                    is Markdown.Block.Table -> TableBlock(block, color)
                    is Markdown.Block.Math -> MathBlock(block.text, color)
                    else -> Unit
                }
            }
        }
    }
}

private fun SpannableStringBuilder.mark(from: Int, what: Any) =
    setSpan(what, from, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

private fun SpannableStringBuilder.add(spans: List<Markdown.Span>, codeBack: Int) {
    spans.forEach { span ->
        val from = length
        append(span.text)
        if (span.bold) mark(from, StyleSpan(Typeface.BOLD))
        if (span.italic) mark(from, StyleSpan(Typeface.ITALIC))
        if (span.strike) mark(from, StrikethroughSpan())
        if (span.code) {
            mark(from, TypefaceSpan("monospace"))
            mark(from, BackgroundColorSpan(codeBack))
        }
        // The address is shown, so a label cannot hide where a link goes.
        val link = span.link
        if (link != null) {
            if (span.text != link) append(" (")
            val at = if (span.text != link) length else from
            if (span.text != link) append(link)
            mark(at, URLSpan(link))
            if (span.text != link) append(")")
        }
    }
}

private fun spanned(blocks: List<Markdown.Block>, indent: Int, codeBack: Int, muted: Int): CharSequence {
    val out = SpannableStringBuilder()
    var previous: Markdown.Block? = null
    blocks.forEach { block ->
        if (previous != null) out.append(if (block is Markdown.Block.Item && previous is Markdown.Block.Item) "\n" else "\n\n")
        val from = out.length
        when (block) {
            is Markdown.Block.Heading -> {
                out.add(block.spans, codeBack)
                out.mark(from, StyleSpan(Typeface.BOLD))
                out.mark(from, RelativeSizeSpan(if (block.level == 1) 1.35f else if (block.level == 2) 1.2f else 1.08f))
            }
            is Markdown.Block.Paragraph -> out.add(block.spans, codeBack)
            is Markdown.Block.Item -> {
                out.append(block.marker).append("  ")
                out.add(block.spans, codeBack)
                out.mark(from, LeadingMarginSpan.Standard(block.depth * indent, (block.depth + 1) * indent))
            }
            is Markdown.Block.Quote -> {
                out.add(block.spans, codeBack)
                out.mark(from, QuoteSpan(muted))
                out.mark(from, ForegroundColorSpan(muted))
            }
            Markdown.Block.Rule -> {
                out.append("──────────")
                out.mark(from, ForegroundColorSpan(muted))
            }
            else -> Unit
        }
        previous = block
    }
    return out
}

@Composable
private fun CodeBlock(block: Markdown.Block.Code) {
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    // Code reads left to right in an Arabic interface too.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(shape = RoundedCornerShape(14.dp), color = colors.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        block.language, modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant
                    )
                    TextButton(onClick = { clipboard.setText(AnnotatedString(block.text)) }) {
                        Text(stringResource(R.string.copy))
                    }
                }
                SelectionContainer(Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                    Text(block.text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, softWrap = false)
                }
            }
        }
    }
}

private fun annotated(spans: List<Markdown.Span>): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        val style = SpanStyle(
            fontWeight = if (span.bold) FontWeight.Bold else null,
            fontStyle = if (span.italic) FontStyle.Italic else null,
            textDecoration = if (span.strike) TextDecoration.LineThrough else null,
            fontFamily = if (span.code) FontFamily.Monospace else null,
        )
        withStyle(style) { append(span.text) }
        span.link?.takeIf { it != span.text }?.let { append(" ($it)") }
    }
}

@Composable
private fun TableBlock(table: Markdown.Block.Table, color: Color) {
    val all = listOf(table.header) + table.rows
    // One width per column, from its longest cell; longer text wraps.
    val widths = table.header.indices.map { column ->
        val longest = all.maxOf { row -> row[column].sumOf { it.text.length } }
        (longest.coerceIn(4, 26) * 9 + 20).dp
    }
    val total = widths.fold(0.dp) { sum, w -> sum + w }
    val arabic = LanguageDetector.detect(all.joinToString(" ") { row -> row.joinToString(" ") { c -> c.joinToString("") { it.text } } }, "en") == "ar"
    CompositionLocalProvider(LocalLayoutDirection provides if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        SelectionContainer(Modifier.horizontalScroll(rememberScrollState())) {
            Column {
                all.forEachIndexed { index, row ->
                    Row {
                        row.forEachIndexed { column, cell ->
                            Text(
                                annotated(cell),
                                color = color,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (index == 0) FontWeight.Bold else null,
                                modifier = Modifier.width(widths[column]).padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                    HorizontalDivider(Modifier.width(total), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun MathBlock(text: String, color: Color) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        SelectionContainer(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Text(
                text, color = color, fontFamily = FontFamily.Serif, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 4.dp)
            )
        }
    }
}
