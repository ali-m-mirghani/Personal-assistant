package com.personal.assistant.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/** The readers that need Android (idea 16): PDF and pictures. Everything stays on the phone. */
object AndroidReaders {
    private const val PDF_PAGES = 100
    /** Scanned pages take seconds each, so fewer of them are read. */
    private const val SCANNED_PAGES = 10
    private const val PAGE_WIDTH = 1700

    fun read(context: Context, name: String, bytes: ByteArray): Document.Read {
        val head = String(bytes, 0, minOf(bytes.size, 5), Charsets.ISO_8859_1)
        val pdf = head.startsWith("%PDF") || name.endsWith(".pdf", ignoreCase = true)
        val picture = Document.isPicture(name) || head.startsWith("\u0089PNG") || head.startsWith("\u00FF\u00D8\u00FF")
        if (!pdf && !picture) return Document.read(name, bytes)
        val limit = if (pdf) Document.MAX_PACKED_BYTES else Document.MAX_PICTURE_BYTES
        if (bytes.size > limit) return Document.Read.Refused(Document.Refusal.TOO_LARGE)
        return try {
            if (pdf) pdf(context, name, bytes) else picture(context, name, bytes)
        } catch (e: Exception) {
            Document.Read.Refused(Document.Refusal.DAMAGED)
        } catch (e: OutOfMemoryError) {
            Document.Read.Refused(Document.Refusal.DAMAGED)
        }
    }

    private fun picture(context: Context, name: String, bytes: ByteArray): Document.Read {
        if (!Ocr.available(context)) return Document.Read.Refused(Document.Refusal.NO_OCR)
        val bitmap = Ocr.decode(bytes) ?: return Document.Read.Refused(Document.Refusal.DAMAGED)
        val text = Ocr.session(context) { recognize -> recognize(bitmap) }
        return Document.extracted(name, Document.Kind.IMAGE, text, listOf(Document.Warning.FROM_OCR))
    }

    private fun pdf(context: Context, name: String, bytes: ByteArray): Document.Read {
        PDFBoxResourceLoader.init(context.applicationContext)
        var pages = 0
        val text = PDDocument.load(bytes).use { document ->
            pages = document.numberOfPages
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            // Page by page, so an answer can name the page.
            val out = StringBuilder()
            var any = false
            for (page in 1..minOf(pages, PDF_PAGES)) {
                stripper.startPage = page
                stripper.endPage = page
                val words = stripper.getText(document)
                any = any || words.isNotBlank()
                out.append("## p. ").append(page).append('\n').append(words.trim()).append('\n')
            }
            if (any) out.toString() else ""
        }
        if (text.isBlank() && Ocr.available(context)) return scanned(context, name, bytes)
        val warnings = if (pages > PDF_PAGES) listOf(Document.Warning.FIRST_PAGES_ONLY) else emptyList()
        return Document.extracted(name, Document.Kind.PDF, text, warnings)
    }

    /** A PDF of pictures: each page is drawn and then read like a photo. */
    private fun scanned(context: Context, name: String, bytes: ByteArray): Document.Read {
        val temporary = File.createTempFile("scan", ".pdf", context.cacheDir)
        try {
            temporary.outputStream().use { it.write(bytes) }
            val descriptor = ParcelFileDescriptor.open(temporary, ParcelFileDescriptor.MODE_READ_ONLY)
            return PdfRenderer(descriptor).use { renderer ->
                val text = Ocr.session(context) { recognize ->
                    (0 until minOf(renderer.pageCount, SCANNED_PAGES)).joinToString("\n") { index ->
                        renderer.openPage(index).use { page ->
                            val height = (PAGE_WIDTH.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, 4000)
                            val bitmap = Bitmap.createBitmap(PAGE_WIDTH, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            "## p. ${index + 1}\n" + recognize(bitmap).also { bitmap.recycle() }
                        }
                    }
                }
                val warnings = mutableListOf(Document.Warning.FROM_OCR)
                if (renderer.pageCount > SCANNED_PAGES) warnings.add(Document.Warning.FIRST_PAGES_ONLY)
                Document.extracted(name, Document.Kind.PDF, text, warnings)
            }
        } finally {
            temporary.delete()
        }
    }
}
