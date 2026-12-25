package com.personal.assistant.ui

import com.personal.assistant.contacts.People
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.personal.assistant.R
import com.personal.assistant.features.Lines
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.memory.ChatMemory
import com.personal.assistant.memory.MemoryDesk
import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.ai.ToolCall
import com.personal.assistant.data.SettingsStore
import androidx.compose.material3.Switch
import androidx.compose.runtime.key
import com.personal.assistant.tasks.AndroidTaskScheduler
import com.personal.assistant.tasks.taskStore
import java.io.File
import java.text.DateFormat
import java.util.Date

private class Item(val text: String, val delete: () -> Unit)

/** Everything Anvo keeps about the user, with a delete button per entry. */
@Composable
fun MemoryScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var version by remember { mutableStateOf(0) }
    var deleting by remember { mutableStateOf<Item?>(null) }
    val sections = remember(version) { load(context) }
    val settings = remember { SettingsStore(context) }
    var clearing by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack = onBack)

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.memory_back)) }
            Text(stringResource(R.string.memory_title), style = MaterialTheme.typography.titleMedium)
        }
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // [version] is read so a change redraws the switches.
            key(version) {
                Toggle(R.string.memory_pause, settings.memoryPaused) { settings.memoryPaused = it; version++ }
                Toggle(R.string.memory_sensitive, settings.memorySensitive) { settings.memorySensitive = it; version++ }
                Toggle(R.string.memory_chat_search, settings.chatSearch) { settings.chatSearch = it; version++ }
                Toggle(R.string.memory_log_missed, settings.logMisunderstood) { settings.logMisunderstood = it; version++ }
                Toggle(R.string.memory_ask_rating, settings.askRating) { settings.askRating = it; version++ }
            }
            TextButton(onClick = { clearing = LocalToolSchemas.CLEAR_SENSITIVE }) { Text(stringResource(R.string.memory_clear_sensitive)) }
            TextButton(onClick = { clearing = LocalToolSchemas.CLEAR_MEMORY }) { Text(stringResource(R.string.memory_clear_all)) }
            if (sections.all { it.second.isEmpty() }) Text(stringResource(R.string.memory_empty))
            sections.filter { it.second.isNotEmpty() }.forEach { (title, items) ->
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 16.dp)
                )
                items.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) {
                        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(item.text, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
                            TextButton(onClick = { deleting = item }) { Text(stringResource(R.string.memory_delete)) }
                        }
                    }
                }
            }
        }
    }

    clearing?.let { name ->
        val label = if (name == LocalToolSchemas.CLEAR_MEMORY) R.string.memory_clear_all else R.string.memory_clear_sensitive
        AlertDialog(
            onDismissRequest = { clearing = null },
            title = { Text(stringResource(label)) },
            text = { Text(stringResource(R.string.memory_clear_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    MemoryDesk(context.filesDir, settings, object : ChatMemory { override var off = false })
                        .run(ToolCall(name, emptyMap()))
                    clearing = null
                    version++
                }) { Text(stringResource(R.string.memory_delete)) }
            },
            dismissButton = { TextButton(onClick = { clearing = null }) { Text(stringResource(R.string.card_cancel)) } }
        )
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.memory_delete)) },
            text = { Text(item.text) },
            confirmButton = {
                TextButton(onClick = { item.delete(); deleting = null; version++ }) {
                    Text(stringResource(R.string.memory_delete))
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.card_cancel)) } }
        )
    }
}

@Composable
private fun Toggle(label: Int, checked: Boolean, set: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(label), modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = set)
    }
}

private fun load(context: android.content.Context): List<Pair<Int, List<Item>>> {
    val dir = context.filesDir
    fun memory(name: String, max: Int): List<Item> {
        val store = PersonalMemory(File(dir, name), max)
        return store.all().map { fact -> Item("${fact.alias}: ${fact.name}") { store.forget(fact.alias) } }
    }
    fun lines(name: String, max: Int = 500, show: (List<String>) -> String = { it.joinToString(" · ") }): List<Item> {
        val store = Lines(File(dir, name), max)
        return store.all().mapIndexed { index, line ->
            // Removed by position, and only if that line is still the one shown.
            Item(show(line.split('\t'))) {
                val now = store.all()
                if (now.getOrNull(index) == line) store.save(now.filterIndexed { i, _ -> i != index })
            }
        }
    }
    val dates = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    val tasks = taskStore(context)
    val scheduler = AndroidTaskScheduler(context)
    return listOf(
        R.string.memory_people to memory("memory.txt", 50),
        R.string.memory_choices to People(dir).let { people ->
            people.all().map { fact -> Item("${fact.alias} → +${fact.name}") { people.forget(fact.alias) } }
        },
        R.string.memory_about to lines("about.txt", 200),
        R.string.memory_phrases to lines("phrases.txt", 200) { it.joinToString(" ← ") },
        R.string.memory_ratings to lines("ratings.txt", 300) { p ->
            (if (p.getOrNull(1) == "up") "+ " else "- ") + p.getOrElse(3) { "" }
        },
        R.string.memory_missed to lines("missed.txt", 300),
        R.string.memory_facts to memory("notes.txt", 200),
        R.string.memory_tasks to tasks.all().map { task ->
            Item("${task.title} · ${dates.format(Date(task.atMillis))}") {
                scheduler.cancel(task)
                tasks.remove(task.id)
            }
        },
        R.string.memory_notes to lines("jots.txt"),
        R.string.memory_shopping to lines("shopping.txt"),
        R.string.memory_expenses to lines("expenses.txt", 5000) { p ->
            val at = p.getOrNull(0)?.toLongOrNull()
            if (at == null) p.joinToString(" · ") else p.drop(1).joinToString(" · ") + " · " + dates.format(Date(at))
        },
        R.string.memory_budget to lines("budget.txt", 30) { it.joinToString(": ") },
        R.string.memory_debts to lines("debts.txt", 5000) { p ->
            val sign = if (p.getOrNull(1) == "lent" || p.getOrNull(1) == "paid") "+" else "−"
            "${p.getOrElse(2) { "" }} · $sign${p.getOrElse(3) { "" }}"
        },
        R.string.memory_routines to lines("routines.txt", 30) { it.joinToString(": ") },
    )
}
