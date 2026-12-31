package com.personal.assistant.ui

import androidx.compose.ui.graphics.Color
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.data.ChatLimit
import com.personal.assistant.data.ChatSections
import com.personal.assistant.data.Conversations
import java.text.DateFormat
import java.time.ZoneId
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class Loaded(
    val chats: List<Conversations.Summary> = emptyList(),
    val active: Int = 0,
    val limit: Int = ChatLimit.OPTIONS.first(),
    val ready: Boolean = false,
)

private fun sectionTitle(section: ChatSections.Section) = when (section) {
    ChatSections.Section.PINNED -> R.string.chats_pinned
    ChatSections.Section.TODAY -> R.string.chats_today
    ChatSections.Section.WEEK -> R.string.chats_week
    ChatSections.Section.OLDER -> R.string.chats_older
}

/**
 * Every saved conversation (ideas 112 and 64): search, sections, the count against the limit, and choosing
 * several to pin, archive or delete. Part of the chat screen, so the app lock covers it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AllChatsScreen(vm: ChatViewModel, shownTitle: (String) -> String, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    var archive by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var editing by remember { mutableStateOf<Conversations.Summary?>(null) }
    var confirming by remember { mutableStateOf(false) }

    val loaded by produceState(Loaded(), vm.chatsVersion, query, archive) {
        if (query.isNotBlank()) delay(250)
        // A search reaches archived chats too.
        val chats = vm.chats(query, if (query.isBlank()) archive else null)
        val log = vm.saved
        value = withContext(Dispatchers.IO) {
            Loaded(chats, log?.activeCount() ?: 0, log?.limit ?: ChatLimit.OPTIONS.first(), ready = true)
        }
    }
    val chats = loaded.chats
    // Only what is on screen can be acted on.
    val chosen = chats.filter { it.id in selected }
    val dates = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val groups = remember(chats) { ChatSections.group(chats, System.currentTimeMillis(), ZoneId.systemDefault()) }

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }

    BackHandler { if (selected.isNotEmpty()) selected = emptySet() else onClose() }

    val fresh = !Appearance.look.classic
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Column {
            Row(Modifier.fillMaxWidth().height(if (fresh) 64.dp else 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconSlot(stringResource(R.string.back), { if (selected.isNotEmpty()) selected = emptySet() else onClose() }) {
                    BackIcon(colors.onBackground)
                }
                Text(
                    if (chosen.isEmpty()) stringResource(R.string.drawer_chats)
                    else stringResource(R.string.chats_selected, chosen.size),
                    style = if (fresh) MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold)
                    else MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                if (chosen.isNotEmpty()) {
                    TextButton(onClick = { selected = chats.map { it.id }.toSet() }) { Text(stringResource(R.string.chats_select_all)) }
                } else if (loaded.ready) {
                    Text(
                        stringResource(R.string.chats_count, loaded.active, loaded.limit),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                }
            }
            if (chosen.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                    val pin = chosen.any { !it.pinned }
                    val put = chosen.any { !it.archived }
                    TextButton(onClick = { vm.updateChats(chosen.map { it.id }) { it.copy(pinned = pin) }; selected = emptySet() }) {
                        Text(stringResource(if (pin) R.string.chats_pin else R.string.chats_unpin))
                    }
                    TextButton(onClick = { vm.updateChats(chosen.map { it.id }) { it.copy(archived = put) }; selected = emptySet() }) {
                        Text(stringResource(if (put) R.string.chats_archive else R.string.chats_unarchive))
                    }
                    TextButton(onClick = { confirming = true }) { Text(stringResource(R.string.memory_delete), color = colors.error) }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; selected = emptySet() },
                singleLine = true,
                shape = RoundedCornerShape(50),
                placeholder = { Text(stringResource(R.string.drawer_search)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            )
            if (query.isBlank()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tab(stringResource(R.string.drawer_chats), !archive) { archive = false; selected = emptySet() }
                    Tab(stringResource(R.string.chats_archived), archive) { archive = true; selected = emptySet() }
                }
            } else Spacer(Modifier.height(8.dp))

            val state = ChatLimit.state(loaded.active, loaded.limit)
            if (loaded.ready && state != ChatLimit.State.OK) {
                Surface(
                    shape = RoundedCornerShape(16.dp), color = colors.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(if (state == ChatLimit.State.FULL) R.string.chats_full else R.string.chats_near),
                            color = colors.onTertiaryContainer,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        LinearProgressIndicator(
                            progress = { (loaded.active.toFloat() / loaded.limit).coerceAtMost(1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        ChatLimit.raised(loaded.limit)?.let { next ->
                            OutlinedButton(onClick = { vm.setChatLimit(next) }) { Text(stringResource(R.string.chats_raise, next)) }
                        }
                    }
                }
            }

            if (loaded.ready && chats.isEmpty()) {
                Text(
                    stringResource(R.string.chats_empty), color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp)
                )
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                groups.forEach { (section, list) ->
                    item(key = "section:" + section.name) {
                        Text(
                            stringResource(sectionTitle(section)),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.tertiary,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
                        )
                    }
                    items(list, key = { it.id }) { chat ->
                        val title = shownTitle(chat.title)
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .then(if (fresh) Modifier.padding(horizontal = 12.dp, vertical = 3.dp).card() else Modifier)
                                .background(
                                    if (chat.id in selected) colors.primaryContainer
                                    else if (fresh) Color.Transparent else colors.background
                                )
                                .combinedClickable(
                                    onClick = { if (selected.isEmpty()) onOpen(chat.id) else toggle(chat.id) },
                                    onLongClick = { toggle(chat.id) },
                                    onLongClickLabel = stringResource(R.string.chats_select)
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selected.isNotEmpty()) Checkbox(checked = chat.id in selected, onCheckedChange = { toggle(chat.id) })
                            else ChatBadge(title, chat.color, chat.icon)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    dates.format(Date(chat.time)) +
                                        if (chat.archived) " · " + stringResource(R.string.chats_archived) else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            if (selected.isEmpty()) {
                                IconSlot(stringResource(R.string.drawer_edit), { editing = chat }) {
                                    Text("⋮", style = MaterialTheme.typography.titleLarge, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { chat -> ChatEditDialog(vm, chat) { editing = null } }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.chats_delete_selected)) },
            text = { Text(stringResource(R.string.history_clear_body, chosen.size)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    vm.deleteChats(chosen.map { it.id })
                    selected = emptySet()
                }) { Text(stringResource(R.string.memory_delete), color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.card_cancel)) } }
        )
    }
}

@Composable
private fun Tab(label: String, on: Boolean, onClick: () -> Unit) {
    if (!Appearance.look.classic) {
        FilterPill(label, on, onClick)
        return
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (on) colors.primary else colors.surfaceVariant,
        contentColor = if (on) colors.onPrimary else colors.onSurfaceVariant
    ) { Text(label, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge) }
}
