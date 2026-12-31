package com.personal.assistant.ui

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import java.util.Calendar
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
    onPersona: () -> Unit,
    onSettings: () -> Unit,
    onCommands: () -> Unit,
    stateOf: (String) -> ChatState,
    shownTitle: (String) -> String = { it },
    /** Null when there is nothing to share: an empty or private chat. */
    onShare: (() -> Unit)? = null
) {
    val fresh = !Appearance.look.classic
    val colors = MaterialTheme.colorScheme
    val light = colors.background.luminance() > 0.5f
    ModalDrawerSheet(drawerContainerColor = colors.surface) {
        Column(modifier = Modifier.fillMaxHeight().padding(horizontal = 12.dp, vertical = 16.dp)) {
            Text(
                "ANVO",
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = Cinzel, letterSpacing = 8.sp),
                modifier = Modifier.padding(start = 16.dp, bottom = 12.dp)
            )
            if (chats.isNotEmpty() || query.isNotEmpty()) OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                label = { Text(stringResource(R.string.drawer_search)) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (fresh) PillButton(stringResource(R.string.drawer_new_chat), onClick = onNewChat)
                else Button(onClick = onNewChat, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text(stringResource(R.string.drawer_new_chat))
                }
                // A search is about the chats, so the places step aside for its results.
                if (query.isBlank() && fresh) {
                    Spacer(Modifier.height(8.dp))
                    DotItem(Color(if (light) 0xFFC2185B else 0xFFFF5C97), stringResource(R.string.memory_screen_title), onMemory)
                    DotItem(Color(if (light) 0xFF6B3FC4 else 0xFFC59BFF), stringResource(R.string.persona_screen_title), onPersona)
                    DotItem(Color(if (light) 0xFF1F6FC4 else 0xFF7DB7FF), stringResource(R.string.projects_title), onProjects)
                    DotItem(colors.tertiary, stringResource(R.string.commands_title), onCommands)
                    if (onShare != null) DotItem(colors.onSurfaceVariant, stringResource(R.string.export_title), onShare)
                } else if (query.isBlank()) {
                    DrawerItem(Glyph.CUBE, stringResource(R.string.memory_screen_title), onMemory)
                    DrawerItem(Glyph.PERSON, stringResource(R.string.persona_screen_title), onPersona)
                    DrawerItem(Glyph.FOLDER, stringResource(R.string.projects_title), onProjects)
                    DrawerItem(Glyph.INFO, stringResource(R.string.commands_title), onCommands)
                    if (onShare != null) DrawerItem(Glyph.PLANE, stringResource(R.string.export_title), onShare)
                }
                if (limitWarning != null) {
                    Text(
                        limitWarning,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                // Only the latest here; a search shows more. All of them are on their own screen.
                var heading = 0
                chats.take(if (query.isBlank()) 20 else 50).forEach { chat ->
                    val age = if (chat.pinned) R.string.drawer_pinned else ageLabel(chat.time)
                    if (age != heading) {
                        heading = age
                        Text(
                            stringResource(age),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (fresh) colors.tertiary else colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                        )
                    }
                    ChatRow(chat, shownTitle(chat.title), stateOf(chat.id), onClick = { onOpenChat(chat.id) }, onLongClick = { onEditChat(chat) })
                }
                if (onViewAll != null) {
                    TextButton(onClick = onViewAll, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.chats_view_all))
                    }
                }
            }
            if (!fresh) HorizontalDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(if (fresh) colors.secondaryContainer else Color.Transparent)
                    .clickable(onClick = onSettings).padding(if (fresh) 12.dp else 16.dp)
            ) {
                if (fresh) Initial(userName) else LineIcon(Glyph.PERSON, MaterialTheme.colorScheme.tertiary)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    if (userName.isNotBlank()) Text(userName)
                    Text(stringResource(R.string.settings), color = MaterialTheme.colorScheme.tertiary)
                }
                LineIcon(Glyph.CHEVRON, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp), directional = true)
            }
        }
    }
}

/** The heading a chat falls under by the day it was last used. */
private fun ageLabel(time: Long): Int {
    val today = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val day = 24 * 60 * 60 * 1000L
    return when {
        time >= today -> R.string.drawer_today
        time >= today - day -> R.string.drawer_yesterday
        time >= today - 7 * day -> R.string.drawer_week
        else -> R.string.drawer_older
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
private fun DrawerItem(glyph: Glyph, label: String, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        icon = { LineIcon(glyph, MaterialTheme.colorScheme.tertiary) },
        selected = false,
        onClick = onClick
    )
}

@Composable
private fun DotItem(dot: Color, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(14.dp))
        Text(label)
    }
}
