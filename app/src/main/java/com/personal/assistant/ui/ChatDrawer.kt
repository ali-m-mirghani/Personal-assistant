package com.personal.assistant.ui

import androidx.compose.material3.Button
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.data.Conversations

/** The side list, in the style of the Claude app: new chat, shortcuts, earlier chats, and settings at the bottom. */
@Composable
fun ChatDrawer(
    userName: String,
    chats: List<Conversations.Summary>,
    query: String,
    onQuery: (String) -> Unit,
    onRenameChat: (String, String) -> Unit,
    onNewChat: () -> Unit,
    onOpenChat: (String) -> Unit,
    onDeleteChat: (String) -> Unit,
    onMemory: () -> Unit,
    onCommand: (String) -> Unit,
    onSettings: () -> Unit
) {
    var deleting by remember { mutableStateOf<Conversations.Summary?>(null) }
    val tasks = stringResource(R.string.command_tasks)
    val notes = stringResource(R.string.command_notes)
    val shopping = stringResource(R.string.command_shopping)
    val morning = stringResource(R.string.command_morning)

    ModalDrawerSheet {
        Column(modifier = Modifier.fillMaxHeight().padding(horizontal = 12.dp, vertical = 16.dp)) {
            Text(
                "ANVO",
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif, letterSpacing = 8.sp),
                modifier = Modifier.padding(start = 16.dp, bottom = 16.dp)
            )
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Button(onClick = onNewChat, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text(stringResource(R.string.drawer_new_chat))
                }
                DrawerItem(stringResource(R.string.memory_title), onMemory)
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                DrawerItem(tasks) { onCommand(tasks) }
                DrawerItem(notes) { onCommand(notes) }
                DrawerItem(shopping) { onCommand(shopping) }
                DrawerItem(morning) { onCommand(morning) }
                if (chats.isNotEmpty() || query.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        stringResource(R.string.drawer_chats),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 16.dp, bottom = 4.dp)
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQuery,
                        singleLine = true,
                        label = { Text(stringResource(R.string.drawer_search)) },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                    )
                    chats.forEach { chat ->
                        ChatRow(chat.title, onClick = { onOpenChat(chat.id) }, onLongClick = { deleting = chat })
                    }
                }
            }
            Spacer(Modifier.padding(4.dp))
            HorizontalDivider()
            NavigationDrawerItem(
                label = {
                    Text(
                        if (userName.isBlank()) stringResource(R.string.settings)
                        else userName + " · " + stringResource(R.string.settings),
                        color = MaterialTheme.colorScheme.tertiary
                    )
                },
                selected = false,
                onClick = onSettings
            )
        }
    }

    deleting?.let { chat ->
        var title by remember(chat.id) { mutableStateOf(chat.title) }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.drawer_edit)) },
            text = { OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { deleting = null; onRenameChat(chat.id, title) }) { Text(stringResource(R.string.drawer_save)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { deleting = null; onDeleteChat(chat.id) }) { Text(stringResource(R.string.memory_delete)) }
                    TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.card_cancel)) }
                }
            }
        )
    }
}

/** An earlier conversation: tap opens it, a long press offers to delete it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(title: String, onClick: () -> Unit, onLongClick: () -> Unit) {
    Text(
        title,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = stringResource(R.string.drawer_edit))
            .padding(horizontal = 16.dp, vertical = 14.dp)
    )
}

@Composable
private fun DrawerItem(label: String, onClick: () -> Unit) {
    NavigationDrawerItem(label = { Text(label) }, selected = false, onClick = onClick)
}
