package com.personal.assistant.ui

import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Arrangement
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
    /** The count against the limit, when it is near or reached. */
    limitWarning: String?,
    onEditChat: (Conversations.Summary) -> Unit,
    /** Null while saving is off. */
    onViewAll: (() -> Unit)?,
    onNewChat: () -> Unit,
    onOpenChat: (String) -> Unit,
    onMemory: () -> Unit,
    onProjects: () -> Unit,
    onCommand: (String) -> Unit,
    onSettings: () -> Unit,
    onCommands: () -> Unit,
    stateOf: (String) -> ChatState,
    shownTitle: (String) -> String = { it },
    /** Null when there is nothing to share: an empty or private chat. */
    onShare: (() -> Unit)? = null
) {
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
                DrawerItem(stringResource(R.string.projects_title), onProjects)
                DrawerItem(stringResource(R.string.memory_title), onMemory)
                DrawerItem(stringResource(R.string.commands_title), onCommands)
                if (onShare != null) DrawerItem(stringResource(R.string.export_title), onShare)
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                DrawerItem(tasks) { onCommand(tasks) }
                DrawerItem(notes) { onCommand(notes) }
                DrawerItem(shopping) { onCommand(shopping) }
                DrawerItem(morning) { onCommand(morning) }
                if (chats.isNotEmpty() || query.isNotEmpty() || onViewAll != null) {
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
                    if (limitWarning != null) {
                        Text(
                            limitWarning,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                    // Only the latest here; a search shows more. All of them are on their own screen.
                    chats.take(if (query.isBlank()) 20 else 50).forEach { chat ->
                        val title = shownTitle(chat.title)
                        ChatRow(chat, title, stateOf(chat.id), onClick = { onOpenChat(chat.id) }, onLongClick = { onEditChat(chat) })
                    }
                    if (onViewAll != null) {
                        TextButton(onClick = onViewAll, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.chats_view_all))
                        }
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
}

/** An earlier conversation: tap opens it, a long press offers to edit it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(chat: Conversations.Summary, title: String, state: ChatState, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = stringResource(R.string.drawer_edit))
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        if (chat.color != 0 || chat.icon.isNotEmpty()) ChatBadge(title, chat.color, chat.icon, size = 24)
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        ChatDot(state)
        if (chat.pinned) LineIcon(Glyph.PINNED, MaterialTheme.colorScheme.tertiary, Modifier.size(16.dp))
    }
}

@Composable
private fun DrawerItem(label: String, onClick: () -> Unit) {
    NavigationDrawerItem(label = { Text(label) }, selected = false, onClick = onClick)
}
