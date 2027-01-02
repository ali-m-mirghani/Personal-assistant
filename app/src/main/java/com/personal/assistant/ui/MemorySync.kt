package com.personal.assistant.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import com.personal.assistant.R
import com.personal.assistant.memory.FactSync
import com.personal.assistant.memory.PersonalMemory
import com.personal.assistant.net.Remote
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What each memory says that the other does not. A different value on the other side starts unticked. */
@Composable
internal fun MemorySync(remote: Remote, failed: (Throwable) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var toPhone by remember { mutableStateOf<List<FactSync.Incoming>>(emptyList()) }
    var toComputer by remember { mutableStateOf<List<FactSync.Incoming>>(emptyList()) }
    var ticked by remember { mutableStateOf(setOf<FactSync.Incoming>()) }
    var message by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }

    fun memory() = PersonalMemory(File(context.applicationContext.filesDir, "memory.txt"))

    fun compare() {
        working = true
        message = ""
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val there = remote.facts()
                    val here = memory().all()
                    val mine = FactSync.news(there.items, here)
                    val theirs: List<FactSync.Incoming> = if (there.mayAdd) FactSync.news(here, there.items) else emptyList()
                    mine to theirs
                }
            }.onSuccess {
                toPhone = it.first
                toComputer = it.second
                ticked = (it.first + it.second).filter { item -> item.old == null }.toSet()
                if (it.first.isEmpty() && it.second.isEmpty()) message = context.getString(R.string.memory_sync_nothing)
            }.onFailure(failed)
            working = false
        }
    }

    fun copy() {
        working = true
        val here = toPhone.filter { it in ticked }.map { it.fact }
        val there = toComputer.filter { it in ticked }.map { it.fact }
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val added = FactSync.take(memory(), here)
                    val sent: Int = if (there.isEmpty()) 0 else remote.addFacts(there)
                    added to sent
                }
            }.onSuccess {
                message = context.getString(R.string.sync_done, it.first, it.second)
                toPhone = emptyList()
                toComputer = emptyList()
            }.onFailure(failed)
            working = false
        }
    }

    OutlinedButton(onClick = { compare() }, enabled = !working) { Text(stringResource(R.string.memory_sync)) }
    Rows(R.string.sync_to_phone, toPhone, ticked) { ticked = it }
    Rows(R.string.sync_to_computer, toComputer, ticked) { ticked = it }
    if (toPhone.isNotEmpty() || toComputer.isNotEmpty()) {
        Button(onClick = { copy() }, enabled = !working) { Text(stringResource(R.string.sync_copy)) }
    }
    if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Rows(title: Int, items: List<FactSync.Incoming>, ticked: Set<FactSync.Incoming>, change: (Set<FactSync.Incoming>) -> Unit) {
    if (items.isEmpty()) return
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
    for (item in items) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = item in ticked, onCheckedChange = { change(if (it) ticked + item else ticked - item) })
            val old = item.old?.let { " (" + stringResource(R.string.memory_sync_replaces, it) + ")" }.orEmpty()
            Text(
                item.fact.alias + ": " + item.fact.name + old,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
            )
        }
    }
}
