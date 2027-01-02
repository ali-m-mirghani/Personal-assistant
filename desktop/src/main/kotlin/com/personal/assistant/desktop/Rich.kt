package com.personal.assistant.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.personal.assistant.features.Markdown

/** An answer with its Markdown drawn, read by the same parser as on the phone. */
@Composable
fun Rich(text: String, color: Color, modifier: Modifier = Modifier) {
    val blocks = remember(text) { Markdown.parse(text) }
    val codeBack = MaterialTheme.colorScheme.surfaceVariant
    SelectionContainer {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { Piece(it, color, codeBack) }
        }
    }
}

@Composable
private fun Piece(block: Markdown.Block, color: Color, codeBack: Color) {
    val body = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
    val line = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    when (block) {
        is Markdown.Block.Heading -> Words(
            block.spans, color, codeBack,
            body.copy(fontWeight = FontWeight.Bold, fontSize = body.fontSize * (if (block.level <= 2) 1.3f else 1.1f)),
        )
        is Markdown.Block.Paragraph -> Words(block.spans, color, codeBack, body)
        is Markdown.Block.Item -> Directed(block.spans.joinToString("") { it.text }) {
            Row(Modifier.fillMaxWidth().padding(start = (block.depth * 20).dp)) {
                Text(block.marker, Modifier.padding(end = 10.dp), color = color, style = body)
                Words(block.spans, color, codeBack, body, Modifier.weight(1f))
            }
        }
        is Markdown.Block.Quote -> Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(codeBack).padding(12.dp)) {
            Words(block.spans, color, codeBack, body)
        }
        Markdown.Block.Rule -> Spacer(Modifier.fillMaxWidth().height(1.dp).background(line))
        is Markdown.Block.Code -> CodeBox(block, color, codeBack)
        is Markdown.Block.Table -> Directed(block.header.flatten().joinToString("") { it.text }) {
            Column(Modifier.fillMaxWidth().border(1.dp, line, RoundedCornerShape(8.dp))) {
                (listOf(block.header) + block.rows).forEachIndexed { index, row ->
                    if (index > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(line))
                    Row(Modifier.fillMaxWidth()) {
                        val style = if (index == 0) body.copy(fontWeight = FontWeight.Bold) else body
                        row.forEach { cell -> Words(cell, color, codeBack, style, Modifier.weight(1f).padding(8.dp)) }
                    }
                }
            }
        }
        // Already turned into readable signs by the parser.
        is Markdown.Block.Math -> LeftToRight {
            Text(block.text, Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), color = color, style = body)
        }
    }
}

/** Links show their address and are not opened: a model's link is only text until the user takes it. */
@Composable
private fun Words(
    spans: List<Markdown.Span>, color: Color, codeBack: Color, style: TextStyle, modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val words = buildAnnotatedString {
        spans.forEachIndexed { index, span ->
            val marks = SpanStyle(
                fontWeight = if (span.bold) FontWeight.Bold else null,
                fontStyle = if (span.italic) FontStyle.Italic else null,
                fontFamily = if (span.code) FontFamily.Monospace else null,
                background = if (span.code) codeBack else Color.Unspecified,
                textDecoration = when {
                    span.strike -> TextDecoration.LineThrough
                    span.link != null -> TextDecoration.Underline
                    else -> null
                },
            )
            withStyle(marks) { append(span.text) }
            val address = span.link
            if (address != null && address != span.text && spans.getOrNull(index + 1)?.link != address) append(" ($address)")
        }
    }
    Text(words, modifier, color = color, style = style)
}

@Composable
private fun CodeBox(block: Markdown.Block.Code, color: Color, back: Color) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(block.text) { mutableStateOf(false) }
    LeftToRight {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(back).padding(12.dp)) {
            DisableSelection {
                Row(Modifier.fillMaxWidth()) {
                    Text(block.language, Modifier.weight(1f), color = color.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium)
                    Text(
                        if (copied) tr("نُسخ", "Copied") else tr("نسخ", "Copy"),
                        Modifier.clickable {
                            clipboard.setText(AnnotatedString(block.text))
                            copied = true
                        },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp)) {
                Text(
                    block.text, color = color, softWrap = false,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }
}

@Composable
private fun LeftToRight(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

/** Puts bullets and table columns on the side the words start from. */
@Composable
private fun Directed(text: String, content: @Composable () -> Unit) {
    val own = when (Direction.rightToLeft(text)) {
        true -> LayoutDirection.Rtl
        false -> LayoutDirection.Ltr
        null -> LocalLayoutDirection.current
    }
    CompositionLocalProvider(LocalLayoutDirection provides own, content = content)
}
