package com.personal.assistant.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The identity's icons: one line, 1.7 thick, on a 24 by 24 grid. */
enum class Glyph(val path: String) {
    CAMERA("M4 8h3l2-3h6l2 3h3v11H4z M12 10a3.5 3.5 0 1 0 0.01 0z"),
    IMAGE("M4 5h16v14H4z M4 17l5-5 4 4 3-3 4 4 M15 8.5h0.01"),
    FILE("M6 3h8l4 4v14H6z M14 3v4h4"),
    CHECK("M4 12.5l5 5L20 6.5"),
    NOTE("M5 3h14v18H5z M8 8h8 M8 12h8"),
    CART("M3 4h2.5l2 11h10l2-8H7 M9 19.5h0.01 M17 19.5h0.01"),
    SUN("M12 8a4 4 0 1 0 0.01 0z M12 2v2 M12 20v2 M2 12h2 M20 12h2 M5 5l1.5 1.5 M17.5 17.5L19 19 M5 19l1.5-1.5 M17.5 6.5L19 5"),
    CLOUD("M7 18a4 4 0 0 1 0-8 5.5 5.5 0 0 1 10.6 1.2A3.4 3.4 0 0 1 17 18z"),
    WEATHER("M8 19a3.5 3.5 0 0 1 0-7 5 5 0 0 1 9.5 1A3 3 0 0 1 17 19z M7 9a3.5 3.5 0 0 1 6-3.5 M5 3l1 1.5 M2 8h2"),
    NEWS("M4 5h16v14H4z M7 9h5v4H7z M15 9h2 M15 13h2 M7 16h10"),
    MONEY("M5 8h14l-3-3 M19 16H5l3 3"),
    BOOK("M12 6c-2-1.5-5-2-8-1v13c3-1 6-.5 8 1 2-1.5 5-2 8-1V5c-3-1-6-.5-8 1z M12 6v13"),
    TRANSLATE("M4 6h9 M8.5 4v2 M11 6c-1 4-4 7-7 8 M6 9c1 2 3 4 5 5 M12 20l4-10 4 10 M13.5 17h5"),
    SUMMARY("M5 6h14 M5 10h14 M5 14h9 M5 18h6"),
    PIN("M12 21s-6-5.5-6-11a6 6 0 0 1 12 0c0 5.5-6 11-6 11z M12 8a2 2 0 1 0 0.01 0z"),
    BELL("M6 17v-6a6 6 0 0 1 12 0v6l2 1H4z M10 21h4"),
    MAIL("M3 6h18v12H3z M3 7l9 7 9-7"),
    CALENDAR("M4 6h16v14H4z M4 10h16 M8 3v4 M16 3v4"),
    FOLDER("M3 6h6l2 2h10v11H3z"),
    CODE("M9 7l-5 5 5 5 M15 7l5 5-5 5"),
    PAGE("M6 3h12v18H6z M9 8h6 M9 12h6 M9 16h3"),
    PLANE("M21 4L3 11l7 3 3 7z M10 14l11-10"),
    HOME("M4 11l8-7 8 7v9h-5v-6H9v6H4z"),
    PLUG("M9 3v5 M15 3v5 M6 8h12v3a6 6 0 0 1-12 0z M12 17v4"),
    PERSON("M12 4a4 4 0 1 0 0.01 0z M4 21c1-5 4-7 8-7s7 2 8 7"),
    CHIP("M7 7h10v10H7z M10 3v4 M14 3v4 M10 17v4 M14 17v4 M3 10h4 M3 14h4 M17 10h4 M17 14h4"),
    WAVE("M4 10v4 M8 6v12 M12 3v18 M16 7v10 M20 10v4"),
    CUBE("M12 3l8 4.5v9L12 21l-8-4.5v-9z M4 7.5l8 4.5 8-4.5 M12 12v9"),
    SHIELD("M12 3l8 3v6c0 5-4 8-8 9-4-1-8-4-8-9V6z"),
    PALETTE("M12 3a9 9 0 1 0 0 18c2 0 1-2 2-3s4 1 6-2c2-6-2-13-8-13z M8 10h0.01 M12 7.5h0.01 M16 10h0.01"),
    GLOBE("M12 3a9 9 0 1 0 0.01 0z M3 12h18 M12 3c3 3 3 15 0 18 M12 3c-3 3-3 15 0 18"),
    REPLY("M4 5h16v11H10l-5 4v-4H4z M8 9h8 M8 12h5"),
    INFO("M12 3a9 9 0 1 0 0.01 0z M12 11v6 M12 7.5h0.01"),
    CLOSE("M6 6l12 12 M18 6L6 18"),
    THUMB_UP("M4 11h3v9H4z M7 11l4-8c2 0 3 1.5 2.5 3.5L13 9h6c1.2 0 2 1 1.7 2.2l-1.7 7c-.2 1-1 1.8-2 1.8H7"),
    THUMB_DOWN("M17 4h3v9h-3z M17 13l-4 8c-2 0-3-1.5-2.5-3.5L11 15H5c-1.2 0-2-1-1.7-2.2l1.7-7c.2-1 1-1.8 2-1.8h10"),
    PINNED("M9 3h6l-1 7 3 3H7l3-3z M12 13v8"),
    BUG("M8 9h8v6a4 4 0 0 1-8 0z M10 9a2 3 0 0 1 4 0 M4 9l4 2 M20 9l-4 2 M4 14h4 M16 14h4 M5 20l4-3 M19 20l-4-3"),
    STAR("M12 3l2.7 5.8 6.3.8-4.6 4.4 1.2 6.3L12 17.2 6.4 20.3l1.2-6.3L3 9.6l6.3-.8z"),
    BRIEFCASE("M4 8h16v12H4z M9 8V5h6v3 M4 13h16"),
    BULB("M9 18h6 M10 21h4 M12 3a6 6 0 0 0-4 10.5c1 1 1 2 1 2.5h6c0-.5 0-1.5 1-2.5A6 6 0 0 0 12 3z"),
    HEART("M12 20s-8-5-8-11a4 4 0 0 1 8-2 4 4 0 0 1 8 2c0 6-8 11-8 11z"),
    WARNING("M12 4L2.5 20h19z M12 10v4 M12 17h0.01"),
    DASH("M6 12h12"),
    CHEVRON("M9 5l7 7-7 7")
}

/** [directional] icons point the other way in right-to-left layouts. */
@Composable
fun LineIcon(glyph: Glyph, color: Color, modifier: Modifier = Modifier.size(22.dp), directional: Boolean = false, description: String? = null) {
    val path = remember(glyph) { PathParser().parsePathString(glyph.path).toPath() }
    val flip = directional && LocalLayoutDirection.current == LayoutDirection.Rtl
    val labelled = if (description == null) modifier else modifier.semantics { contentDescription = description }
    Canvas(labelled) {
        val unit = size.minDimension / 24f
        scale(if (flip) -unit else unit, unit, pivot = Offset.Zero) {
            val shift = if (flip) -24f else 0f
            drawContext.transform.translate(shift, 0f)
            drawPath(path, color, style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawContext.transform.translate(-shift, 0f)
        }
    }
}

/** A warning: the drawn triangle and its words. */
@Composable
fun WarningLine(text: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LineIcon(Glyph.WARNING, color, Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}
