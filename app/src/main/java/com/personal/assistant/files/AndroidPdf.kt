package com.personal.assistant.files

import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.ByteArrayOutputStream

/** Idea 18: A4 pages. Android shapes Arabic and lays out right to left itself. */
object AndroidPdf {
    private const val WIDTH = 595
    private const val HEIGHT = 842
    private const val MARGIN = 48
    private const val GAP = 6f

    fun make(content: String): ByteArray? = runCatching {
        val pdf = PdfDocument()
        try {
            var number = 0
            fun open() = pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, ++number).create())
            var page = open()
            var y = MARGIN.toFloat()
            fun turn() {
                pdf.finishPage(page)
                page = open()
                y = MARGIN.toFloat()
            }
            for (block in FileMaker.blocks(content)) {
                if (block.breaks) {
                    if (y > MARGIN) turn()
                    continue
                }
                val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                    textSize = listOf(11f, 20f, 16f, 13f)[block.level]
                    if (block.level > 0) typeface = Typeface.DEFAULT_BOLD
                }
                val text = block.rows?.joinToString("\n") { it.joinToString("  |  ") }
                    ?: ((if (block.bullet) "• " else "") + block.text)
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, WIDTH - 2 * MARGIN)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                    .build()
                for (line in 0 until layout.lineCount) {
                    val top = layout.getLineTop(line)
                    val bottom = layout.getLineBottom(line)
                    if (y + (bottom - top) > HEIGHT - MARGIN) turn()
                    val canvas = page.canvas
                    canvas.save()
                    canvas.translate(MARGIN.toFloat(), y - top)
                    canvas.clipRect(0, top, WIDTH - 2 * MARGIN, bottom)
                    layout.draw(canvas)
                    canvas.restore()
                    y += bottom - top
                }
                y += GAP
            }
            pdf.finishPage(page)
            ByteArrayOutputStream().also { pdf.writeTo(it) }.toByteArray()
        } finally {
            pdf.close()
        }
    }.getOrNull()
}
