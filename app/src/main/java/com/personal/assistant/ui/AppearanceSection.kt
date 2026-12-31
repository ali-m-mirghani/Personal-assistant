package com.personal.assistant.ui

import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import kotlin.math.roundToInt

private val ACCENTS = listOf("", "#2F7DE1", "#2E9E6B", "#8A5CD6", "#D6457A", "#B8860B")

/** Colour mode and fonts at a glance, then everything else under "advanced". */
@Composable
fun AppearanceSection() {
    val context = LocalContext.current
    val look = Appearance.look
    fun set(value: Look) = Appearance.set(context, value)
    var advanced by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Picker(R.string.design_style, listOf(R.string.design_new, R.string.design_classic), look.style) {
            set(look.copy(style = it))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.color_mode), modifier = Modifier.weight(1f))
            ModeCard(Look.LIGHT, R.string.mode_light, look) { set(look.copy(mode = it)) }
            ModeCard(Look.DARK, R.string.mode_dark, look) { set(look.copy(mode = it)) }
            ModeCard(Look.SYSTEM, R.string.mode_system, look) { set(look.copy(mode = it)) }
        }
        Picker(R.string.font_style, listOf(R.string.font_default, R.string.font_serif, R.string.font_mono), look.font) {
            set(look.copy(font = it))
        }
        Picker(R.string.response_font, listOf(R.string.font_serif, R.string.font_match, R.string.font_mono), look.responseFont) {
            set(look.copy(responseFont = it))
        }
        ReadingFontRow(R.string.font_latin, look.latinFont, arabic = false) { set(Appearance.look.copy(latinFont = it)) }
        ReadingFontRow(R.string.font_arabic, look.arabicFont, arabic = true) { set(Appearance.look.copy(arabicFont = it)) }
        Text(stringResource(R.string.font_import_hint), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { advanced = !advanced }) {
            Text((if (advanced) "▾ " else "▸ ") + stringResource(R.string.look_advanced))
        }
        if (!advanced) return@Column

        Text(stringResource(R.string.look_accent))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ACCENTS.forEach { hex ->
                val color = Look.color(hex)?.let { Color(it) } ?: if (look.classic) Color(0xFFB8237F) else Color(0xFFD81B70)
                Box(
                    modifier = Modifier.size(34.dp).clip(CircleShape).background(color)
                        .border(if (look.accent == hex) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        .semantics { contentDescription = hex.ifEmpty { "#B8237F" } }
                        .clickable { set(look.copy(accent = hex)) }
                )
            }
        }
        HexField(R.string.look_accent_hex, look.accent) { set(look.copy(accent = it)) }
        HexField(R.string.look_background, look.background) { set(look.copy(background = it)) }
        HexField(R.string.look_bubble, look.bubble) { set(look.copy(bubble = it)) }
        Amount(R.string.look_text_size, look.textPercent, 80, 140, "%") { set(look.copy(textPercent = it)) }
        Amount(R.string.look_line_spacing, look.linePercent, 90, 150, "%") { set(look.copy(linePercent = it)) }
        Amount(R.string.look_corner, look.corner, 0, 28, "") { set(look.copy(corner = it)) }
        Amount(R.string.look_spacing, look.spacing, 4, 32, "") { set(look.copy(spacing = it)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.look_user_bubble), modifier = Modifier.weight(1f))
            Switch(checked = look.userBubble, onCheckedChange = { set(look.copy(userBubble = it)) })
        }
        TextButton(onClick = { set(Look(style = look.style)) }) { Text(stringResource(R.string.look_reset)) }
    }
}

@Composable
private fun ReadingFontRow(label: Int, current: String, arabic: Boolean, save: (String) -> Unit) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = ReadingFonts.import(context, uri, arabic)
            failed = name == null
            if (name != null) save(name)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), modifier = Modifier.weight(1f))
        TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.font_choose)) }
        if (current.isNotEmpty()) {
            TextButton(onClick = { save("") }) { Text(stringResource(R.string.font_remove)) }
        }
    }
    if (failed) Text(stringResource(R.string.font_bad), color = MaterialTheme.colorScheme.error)
}

/** A small picture of a chat: light, dark, or split between the two for "system". */
@Composable
private fun ModeCard(mode: Int, label: Int, look: Look, pick: (Int) -> Unit) {
    val description = stringResource(label)
    val edge = if (look.mode == mode) BorderStroke(3.dp, Color(0xFF2F7DE1)) else BorderStroke(1.dp, Color(0xFF808080))
    val light = Color(0xFFFFFFFF)
    val dark = Color(0xFF1F1F1F)
    Canvas(
        modifier = Modifier.size(54.dp, 44.dp).clip(RoundedCornerShape(10.dp)).border(edge, RoundedCornerShape(10.dp))
            .semantics { contentDescription = description }.clickable { pick(mode) }
    ) {
        drawRect(if (mode == Look.DARK) dark else light)
        if (mode == Look.SYSTEM) {
            drawPath(Path().apply {
                moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close()
            }, dark)
        }
        val ink = if (mode == Look.DARK) Color(0xFFB0B0B0) else Color(0xFF555555)
        drawLine(ink, Offset(size.width * .18f, size.height * .25f), Offset(size.width * .68f, size.height * .25f), 4f)
        drawLine(ink, Offset(size.width * .18f, size.height * .42f), Offset(size.width * .52f, size.height * .42f), 4f)
        drawCircle(Color(0xFFB8237F), size.width * .08f, Offset(size.width * .75f, size.height * .72f))
    }
}

@Composable
private fun Picker(title: Int, options: List<Int>, selected: Int, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 6.dp)) {
        Text(stringResource(title))
        Text(stringResource(options[selected.coerceIn(0, options.lastIndex)]), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(title)) },
            text = {
                Column {
                    options.forEachIndexed { index, option ->
                        Row(verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { pick(index); open = false }) {
                            RadioButton(selected = index == selected, onClick = { pick(index); open = false })
                            Text(stringResource(option))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.card_cancel)) } }
        )
    }
}

/** Saves only complete colours (or an empty field); the text stays while it is being typed. */
@Composable
private fun HexField(label: Int, value: String, save: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            if (it.isEmpty() || Look.color(it) != null) save(it)
        },
        label = { Text(stringResource(label)) }, placeholder = { Text("#RRGGBB") }, singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun Amount(label: Int, value: Int, from: Int, to: Int, unit: String, save: (Int) -> Unit) {
    Text(stringResource(label) + ": " + value + unit)
    Slider(value = value.toFloat(), onValueChange = { save(it.roundToInt()) }, valueRange = from.toFloat()..to.toFloat())
}
