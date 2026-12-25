package com.personal.assistant.ui

import androidx.compose.ui.draw.clip
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.persona.Fingerprint
import com.personal.assistant.persona.ParsedChat
import com.personal.assistant.persona.Person
import com.personal.assistant.persona.Style
import com.personal.assistant.persona.WhatsAppExport
import com.personal.assistant.persona.mergeMessages
import com.personal.assistant.persona.personaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val MAX_IMPORT = 20 * 1024 * 1024
private const val PAGE = 50

/** The export's wall-clock minutes are kept as if UTC, so they are shown in UTC. */
private fun date(minutes: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(minutes * 60_000))

/** The people whose chats were imported: import, view, edit notes, delete. */
@Composable
fun PersonaScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val store = remember { personaStore(context) }
    var version by remember { mutableStateOf(0) }
    var people by remember { mutableStateOf(emptyList<Person>()) }
    var broken by remember { mutableStateOf(emptyList<String>()) }
    var open by remember { mutableStateOf<String?>(null) }
    var parsed by remember { mutableStateOf<ParsedChat?>(null) }
    var working by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    val badFile = stringResource(R.string.persona_bad_file)
    val group = stringResource(R.string.persona_group)
    val oneSender = stringResource(R.string.persona_one_sender)
    val tooLarge = stringResource(R.string.persona_too_large)
    val failed = stringResource(R.string.persona_failed)
    val added = stringResource(R.string.persona_added)

    LaunchedEffect(version) {
        working = true
        val (read, unreadable) = withContext(Dispatchers.IO) { store.all() }
        people = read
        broken = unreadable
        working = false
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            working = true
            status = ""
            var large = false
            val chat = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = ByteArrayOutputStream()
                    context.contentResolver.openInputStream(uri)!!.use { input ->
                        val buffer = ByteArray(8192)
                        while (bytes.size() <= MAX_IMPORT) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            bytes.write(buffer, 0, n)
                        }
                    }
                    if (bytes.size() > MAX_IMPORT) {
                        large = true
                        null
                    } else WhatsAppExport.parse(bytes.toString("UTF-8"))
                }.getOrNull()
            }
            working = false
            when {
                large -> status = tooLarge
                chat == null -> status = badFile
                chat.senders.size > 2 -> status = group
                chat.senders.size < 2 -> status = oneSender
                else -> parsed = chat
            }
        }
    }

    BackHandler { status = ""; if (open != null) open = null else onBack() }

    val current = people.firstOrNull { it.id == open }
    if (current != null) {
        PersonDetail(
            person = current,
            status = status,
            onBack = { open = null },
            onSave = { changed ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { store.save(changed) }.isSuccess }
                    status = if (ok) "" else failed
                    version++
                }
            },
            onDelete = {
                store.delete(current.id)
                open = null
                version++
            }
        )
    } else {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ScreenHeader(stringResource(R.string.persona_screen_title), onBack)
            Button(onClick = { picker.launch(arrayOf("text/plain")) }, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.persona_import))
            }
            Text(stringResource(R.string.persona_how), style = MaterialTheme.typography.bodySmall)
            if (working) Text(stringResource(R.string.persona_working))
            if (status.isNotEmpty()) Text(status)
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (!working && people.isEmpty() && broken.isEmpty()) Text(stringResource(R.string.persona_empty))
                people.forEach { p ->
                    Surface(
                        shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(20.dp))
                            .clickable { status = ""; open = p.id }
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            LineIcon(Glyph.PERSON, MaterialTheme.colorScheme.tertiary)
                            Column(modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
                                Text(if (p.relation.isBlank()) p.name else "${p.name} · ${p.relation}")
                                Text(
                                    stringResource(R.string.persona_counts, p.messages.size, p.messages.count { it.mine }),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            LineIcon(Glyph.CHEVRON, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp), directional = true)
                        }
                    }
                }
                broken.forEach { id ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.persona_broken), modifier = Modifier.weight(1f))
                        TextButton(onClick = { store.delete(id); version++ }) { Text(stringResource(R.string.memory_delete)) }
                    }
                }
            }
        }
    }

    parsed?.let { chat ->
        ImportDialog(
            chat = chat,
            people = people,
            onDismiss = { parsed = null },
            onImport = { me, target, name ->
                parsed = null
                scope.launch {
                    working = true
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            // Loaded again here: an unreadable record must not be replaced by the new lines.
                            val person = if (target == null) Person(store.newId(), name) else store.load(target)!!
                            val new = chat.messages(me)
                            val merged = mergeMessages(person.messages, new)
                            store.save(person.copy(messages = merged))
                            val count = merged.size - person.messages.size
                            count to new.size - count
                        }.getOrNull()
                    }
                    status = result?.let { String.format(Locale.getDefault(), added, it.first, it.second) } ?: failed
                    working = false
                    version++
                }
            }
        )
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label)
    }
}

/** Nothing is stored until the user says which name is theirs and who the chat is with. */
@Composable
private fun ImportDialog(
    chat: ParsedChat,
    people: List<Person>,
    onDismiss: () -> Unit,
    onImport: (me: String, target: String?, name: String) -> Unit
) {
    var me by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    val other = chat.senders.map { it.first }.firstOrNull { it != me }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.persona_which_me)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.persona_range, date(chat.lines.minOf { it.at }), date(chat.lines.maxOf { it.at })),
                    style = MaterialTheme.typography.bodySmall
                )
                chat.senders.forEach { (sender, count) ->
                    Choice("$sender ($count)", me == sender) {
                        me = sender
                        val them = chat.senders.map { it.first }.first { it != sender }
                        name = them
                        target = people.firstOrNull { it.name == them }?.id
                    }
                }
                if (me != null) {
                    Text(stringResource(R.string.persona_target), style = MaterialTheme.typography.titleSmall)
                    Choice(stringResource(R.string.persona_new), target == null) { target = null }
                    people.forEach { p -> Choice(p.name, target == p.id) { target = p.id } }
                    if (target == null) OutlinedTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        label = { Text(stringResource(R.string.persona_name)) }, modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = me != null && (target != null || name.isNotBlank()),
                onClick = { onImport(me!!, target, name.trim().ifEmpty { other.orEmpty() }) }
            ) { Text(stringResource(R.string.persona_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.card_cancel)) } }
    )
}

@Composable
private fun PersonDetail(person: Person, status: String, onBack: () -> Unit, onSave: (Person) -> Unit, onDelete: () -> Unit) {
    var relation by remember(person.id) { mutableStateOf(person.relation) }
    var notes by remember(person.id) { mutableStateOf(person.notes) }
    var shown by remember(person.id) { mutableStateOf(PAGE) }
    var deleting by remember { mutableStateOf(false) }
    // A long chat takes a moment to read through, so not on the main thread.
    val summary by produceState<Pair<Fingerprint, Int>?>(null, person.messages) {
        value = withContext(Dispatchers.Default) {
            Style.fingerprint(person.messages) to Style.pairs(person.messages).size
        }
    }
    val newestFirst = remember(person.messages) { person.messages.asReversed() }
    val me = stringResource(R.string.persona_me)

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ScreenHeader(person.name, onBack)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = relation, onValueChange = { relation = it }, singleLine = true,
                    label = { Text(stringResource(R.string.persona_relation)) }, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.persona_notes)) }, modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { onSave(person.copy(relation = relation.trim(), notes = notes.trim())) }) {
                    Text(stringResource(R.string.persona_save))
                }
                if (status.isNotEmpty()) Text(status, color = MaterialTheme.colorScheme.error)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.persona_style), style = MaterialTheme.typography.titleSmall)
                val ready = summary
                if (ready == null) Text(stringResource(R.string.persona_working)) else StyleSummary(ready.first, ready.second)
                OutlinedButton(onClick = { deleting = true }) { Text(stringResource(R.string.persona_delete)) }
                Text(stringResource(R.string.persona_messages), style = MaterialTheme.typography.titleSmall)
            }
        }
        items(newestFirst.take(shown)) { m ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Text("${if (m.mine) me else person.name} · ${date(m.at)}", style = MaterialTheme.typography.labelSmall)
                Text(m.text)
            }
        }
        if (shown < newestFirst.size) item {
            TextButton(onClick = { shown += PAGE }) { Text(stringResource(R.string.persona_more)) }
        }
    }

    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(R.string.persona_delete)) },
        text = { Text(stringResource(R.string.persona_delete_confirm)) },
        confirmButton = {
            TextButton(onClick = { deleting = false; onDelete() }) { Text(stringResource(R.string.memory_delete)) }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.card_cancel)) } }
    )
}

@Composable
private fun StyleSummary(style: Fingerprint, pairs: Int) {
    Text(stringResource(R.string.persona_pairs, pairs))
    if (pairs < Style.MIN_PAIRS) {
        Text(stringResource(R.string.persona_few, Style.MIN_PAIRS), color = MaterialTheme.colorScheme.error)
    }
    Text(stringResource(R.string.persona_length, String.format(Locale.getDefault(), "%.1f", style.averageWords)))
    if (style.words.isNotEmpty()) Text(stringResource(R.string.persona_words, style.words.joinToString("، ")))
    if (style.slang.isNotEmpty()) Text(stringResource(R.string.persona_slang, style.slang.joinToString("، ")))
    Text(stringResource(R.string.persona_emoji, style.emojiPercent, style.emojis.joinToString(" ")))
    if (style.greetings.isNotEmpty()) Text(stringResource(R.string.persona_greetings, style.greetings.joinToString("، ")))
    Text(stringResource(R.string.persona_formality, style.formality))
}
