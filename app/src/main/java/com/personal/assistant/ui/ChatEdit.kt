package com.personal.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.data.Conversations

/** Index 1.. of [Conversations.Meta.color]; 0 is none. */
private val CHAT_COLORS = listOf(0xFFB8237F, 0xFF7A3FB0, 0xFF2F78B7, 0xFF27855A, 0xFFAD7413, 0xFFB4472F)
private val CHAT_ICONS = listOf("⭐", "💼", "📚", "🛒", "🏠", "✈️", "💡", "❤️")

/** The round mark before a chat: its icon, or the first letter of its title, on its color. */
@Composable
fun ChatBadge(title: String, color: Int, icon: String, size: Int = 40) {
    val colors = MaterialTheme.colorScheme
    val back = CHAT_COLORS.getOrNull(color - 1)?.let { Color(it) }
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(back ?: colors.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Text(
            icon.ifEmpty { title.trim().let { t -> if (t.isEmpty()) "" else String(Character.toChars(t.codePointAt(0))) } },
            color = if (back != null) Color.White else colors.onSurfaceVariant,
            style = if (size >= 36) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium
        )
    }
}

/** Name, color, icon, pin, archive and delete of one conversation. */
@Composable
fun ChatEditDialog(vm: ChatViewModel, chat: Conversations.Summary, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var title by remember(chat.id) { mutableStateOf(chat.title) }
    var color by remember(chat.id) { mutableStateOf(chat.color) }
    var icon by remember(chat.id) { mutableStateOf(chat.icon) }
    var deleting by remember(chat.id) { mutableStateOf(false) }

    if (deleting) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text(stringResource(R.string.chats_delete_one)) },
            text = { Text(title) },
            confirmButton = {
                TextButton(onClick = { vm.deleteChat(chat.id); onClose() }) {
                    Text(stringResource(R.string.memory_delete), color = colors.error)
                }
            },
            dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.card_cancel)) } }
        )
        return
    }

    fun save() {
        if (title != chat.title) vm.renameChat(chat.id, title)
        vm.updateChats(listOf(chat.id)) { it.copy(color = color, icon = icon) }
    }

    val colorLabel = stringResource(R.string.chats_color)
    val iconLabel = stringResource(R.string.chats_icon)

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.drawer_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true)
                Text(colorLabel, style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (0..CHAT_COLORS.size).forEach { index ->
                        val fill = CHAT_COLORS.getOrNull(index - 1)?.let { Color(it) } ?: colors.surfaceVariant
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(fill)
                                .border(if (color == index) 3.dp else 1.dp, if (color == index) colors.onSurface else colors.outlineVariant, CircleShape)
                                .clickable { color = index }
                                .semantics { contentDescription = "$colorLabel $index"; selected = color == index }
                        )
                    }
                }
                Text(iconLabel, style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (listOf("") + CHAT_ICONS).forEach { option ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape)
                                .background(if (icon == option) colors.primaryContainer else Color.Transparent)
                                .clickable { icon = option }
                                .semantics { selected = icon == option },
                            contentAlignment = Alignment.Center
                        ) { Text(option.ifEmpty { "∅" }, style = MaterialTheme.typography.titleMedium) }
                    }
                }
                val context = androidx.compose.ui.platform.LocalContext.current
                val projects = remember {
                    com.personal.assistant.projects.Projects(java.io.File(context.filesDir, "projects")).all()
                }
                var inProject by remember(chat.id) { mutableStateOf(vm.saved?.meta(chat.id)?.project.orEmpty()) }
                if (projects.isNotEmpty()) {
                    Text(stringResource(R.string.project_move), style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        (listOf("" to stringResource(R.string.project_none)) +
                            projects.filter { !it.archived || it.id == inProject }.map { it.id to it.name }).forEach { (id, label) ->
                            TextButton(onClick = { vm.moveChat(chat.id, id); inProject = id }) {
                                Text(if (inProject == id) "✓ $label" else label)
                            }
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = { save(); vm.updateChats(listOf(chat.id)) { it.copy(pinned = !chat.pinned) }; onClose() }) {
                        Text(stringResource(if (chat.pinned) R.string.chats_unpin else R.string.chats_pin))
                    }
                    TextButton(onClick = { save(); vm.updateChats(listOf(chat.id)) { it.copy(archived = !chat.archived) }; onClose() }) {
                        Text(stringResource(if (chat.archived) R.string.chats_unarchive else R.string.chats_archive))
                    }
                    TextButton(onClick = { deleting = true }) { Text(stringResource(R.string.memory_delete), color = colors.error) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save(); onClose() }) { Text(stringResource(R.string.drawer_save)) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.card_cancel)) } }
    )
}
