package com.personal.assistant.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personal.assistant.R

/** The identity's screen header: the back arrow, then the title. */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    if (!Appearance.look.classic) {
        NewHeader(title, onBack)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconSlot(stringResource(R.string.back), onBack) { BackIcon(MaterialTheme.colorScheme.onBackground) }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
    }
}

/** A rounded filter; gold marks the one chosen, as these pages are about the user. */
@Composable
fun FilterPill(label: String, chosen: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(50),
        color = if (!chosen) colors.surfaceVariant else if (Appearance.look.classic) colors.tertiary else colors.primary,
        contentColor = if (!chosen) colors.onSurfaceVariant else if (Appearance.look.classic) colors.onTertiary else colors.onPrimary,
        border = if (chosen || Appearance.look.classic) null else androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).semantics { selected = chosen }
    ) {
        Text(label, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
    }
}
