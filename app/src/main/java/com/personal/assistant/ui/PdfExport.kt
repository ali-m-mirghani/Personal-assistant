package com.personal.assistant.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.personal.assistant.features.ChatExport
import java.io.File

/**
 * A4 pages drawn with Android's own text engine, which shapes and orders Arabic. Each paragraph takes its
 * direction from its first letter, with the interface language for one without letters.
 */
object PdfExport {
    private const val WIDTH = 595
    private const val HEIGHT = 842
    private const val MARGIN = 40

    fun write(file: File, entries: List<ChatExport.Entry>, arabic: Boolean, date: String) {
        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f }
        val bold = TextPaint(body).apply { typeface = Typeface.DEFAULT_BOLD }
        val heading = TextPaint(bold).apply { textSize = 16f }
        val direction = if (arabic) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR

        fun layout(text: String, paint: TextPaint): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, WIDTH - 2 * MARGIN)
                .setTextDirection(direction)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.2f)
                .setIncludePad(false)
                .build()

        val document = PdfDocument()
        try {
            var number = 1
            fun newPage() = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, number++).create())
            var page = newPage()
            var y = MARGIN
            val bottom = HEIGHT - MARGIN

            /** Draws whole lines, moving to a new page when the next one does not fit. */
            fun draw(block: StaticLayout, gap: Int) {
                var line = 0
                while (line < block.lineCount) {
                    val top = block.getLineTop(line)
                    var end = line
                    while (end < block.lineCount && block.getLineBottom(end) - top <= bottom - y) end++
                    if (end == line) {
                        if (y > MARGIN) {
                            document.finishPage(page)
                            page = newPage()
                            y = MARGIN
                            continue
                        }
                        end = line + 1
                    }
                    val height = block.getLineBottom(end - 1) - top
                    val canvas = page.canvas
                    canvas.save()
                    canvas.translate(MARGIN.toFloat(), (y - top).toFloat())
                    canvas.clipRect(0, top, WIDTH - 2 * MARGIN, top + height)
                    block.draw(canvas)
                    canvas.restore()
                    y += height
                    line = end
                }
                y += gap
            }

            draw(layout(ChatExport.title(arabic, date), heading), 16)
            for (entry in entries) {
                draw(layout(ChatExport.speaker(entry, arabic), bold), 2)
                draw(layout(entry.text, body), 12)
            }
            document.finishPage(page)
            file.outputStream().use { document.writeTo(it) }
        } finally {
            document.close()
        }
    }
}
