package com.personal.assistant.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/** Black on white whatever the theme, with the white border a camera needs. */
@Composable
fun QrCode(text: String, modifier: Modifier) {
    // Asking for size 0 gives one cell per module.
    val cells = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0) }
    Canvas(modifier) {
        val cell = size.minDimension / cells.width
        drawRect(Color.White, size = Size(cell * cells.width, cell * cells.height))
        for (y in 0 until cells.height) for (x in 0 until cells.width) {
            // A hair larger than the cell, so that no seams show between neighbours.
            if (cells.get(x, y)) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}
