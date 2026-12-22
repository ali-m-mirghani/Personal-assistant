package com.personal.assistant.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif),
                modifier = Modifier.padding(start = 16.dp, bottom = 16.dp)
            )
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                DrawerItem(stringResource(R.string.drawer_new_chat), onNewChat)
                DrawerItem(stringResource(R.string.memory_title), onMemory)
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                DrawerItem(tasks) { onCommand(tasks) }
                DrawerItem(notes) { onCommand(notes) }
                DrawerItem(shopping) { onCommand(shopping) }
                DrawerItem(morning) { onCommand(morning) }
                if (chats.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        stringResource(R.string.drawer_chats),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 16.dp, bottom = 4.dp)
                    )
                    chats.forEach { chat ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.weight(1f)) { DrawerItem(chat.title) { onOpenChat(chat.id) } }
                            TextButton(onClick = { deleting = chat }) { Text("✕") }
                        }
                    }
                }
            }
            Spacer(Modifier.padding(4.dp))
            HorizontalDivider()
            DrawerItem(
                if (userName.isBlank()) stringResource(R.string.settings)
                else userName + " · " + stringResource(R.string.settings),
                onSettings
            )
        }
    }

    deleting?.let { chat ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.memory_delete)) },
            text = { Text(chat.title) },
            confirmButton = {
                TextButton(onClick = { deleting = null; onDeleteChat(chat.id) }) { Text(stringResource(R.string.memory_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.card_cancel)) } }
        )
    }
}

@Composable
private fun DrawerItem(label: String, onClick: () -> Unit) {
    NavigationDrawerItem(label = { Text(label) }, selected = false, onClick = onClick)
}
