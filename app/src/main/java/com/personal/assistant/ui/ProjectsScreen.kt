package com.personal.assistant.ui

import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.files.Document
import com.personal.assistant.projects.Projects
import com.personal.assistant.skills.Skills
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Idea 22: the list of projects and one project. Every delete asks first. */
@Composable
fun ProjectsScreen(vm: ChatViewModel, onOpenChat: (String) -> Unit, onNewChat: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { Projects(File(context.filesDir, "projects")) }
    var changes by remember { mutableStateOf(0) }
    var openId by rememberSaveable { mutableStateOf("") }
    val all = remember(changes) { store.all() }
    val open = all.firstOrNull { it.id == openId }

    BackHandler { if (open != null) openId = "" else onClose() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ScreenHeader(open?.name ?: stringResource(R.string.projects_title)) { if (open != null) openId = "" else onClose() }
            if (open == null) ProjectList(store, all, { openId = it }, { changes++ })
            else ProjectPage(vm, store, open, changes, { changes++ }, onOpenChat, onNewChat) { openId = "" }
        }
    }
}

@Composable
private fun ProjectList(store: Projects, all: List<Projects.Project>, onOpen: (String) -> Unit, onChanged: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var archived by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.project_new_name)) },
        singleLine = true, modifier = Modifier.fillMaxWidth())
    val fresh = !Appearance.look.classic
    val create: () -> Unit = { store.create(name)?.let { name = ""; onChanged(); onOpen(it.id) } }
    // The pill has no disabled state, so it appears once there is a name.
    if (!fresh) Button(enabled = name.isNotBlank(), onClick = create) { Text(stringResource(R.string.project_create)) }
    else if (name.isNotBlank()) PillButton(stringResource(R.string.project_create), onClick = create)
    val shown = all.filter { it.archived == archived }
    if (shown.isEmpty()) Text(stringResource(R.string.projects_empty))
    shown.forEachIndexed { index, p ->
        Surface(
            shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant,
            border = if (fresh) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { onOpen(p.id) }
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                LineIcon(Glyph.FOLDER, if (fresh) Accents[index % Accents.size] else MaterialTheme.colorScheme.tertiary)
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                    if (p.description.isNotEmpty()) Text(p.description, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
                LineIcon(Glyph.CHEVRON, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(18.dp), directional = true)
            }
        }
    }
    TextButton(onClick = { archived = !archived }) {
        Text(stringResource(if (archived) R.string.project_show_active else R.string.project_show_archived))
    }
}

@Composable
private fun ProjectPage(
    vm: ChatViewModel, store: Projects, project: Projects.Project, changes: Int, onChanged: () -> Unit,
    onOpenChat: (String) -> Unit, onNewChat: (String) -> Unit, onGone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(project.id) { mutableStateOf(project.name) }
    var description by remember(project.id) { mutableStateOf(project.description) }
    var instructions by remember(project.id) { mutableStateOf(project.instructions) }
    var deleting by remember { mutableStateOf(false) }
    /** A knowledge file or a memory fact waiting for the confirmation. */
    var doomed by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val skills = remember { Skills(File(context.filesDir, "skills")).all() }
    val documents = remember(changes) { store.documents(project.id) }
    val facts = remember(changes) { store.memory(project.id)?.all().orEmpty() }
    val chats = androidx.compose.runtime.produceState(emptyList<Pair<String, String>>(), project.id, vm.chatsVersion) {
        val listed = vm.chats("")
        value = withContext(Dispatchers.IO) {
            listed.filter { vm.saved?.meta(it.id)?.project == project.id }.map { it.id to it.title }
        }
    }.value

    fun save(changed: Projects.Project) {
        if (vm.saveProject(changed)) onChanged()
    }
    fun edited() = project.copy(name = name, description = description, instructions = instructions)

    val start: () -> Unit = { save(edited()); onNewChat(project.id) }
    if (Appearance.look.classic) Button(onClick = start) { Text(stringResource(R.string.project_new_chat)) }
    else PillButton(stringResource(R.string.project_new_chat), onClick = start)
    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.project_name)) },
        singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.project_description)) },
        modifier = Modifier.fillMaxWidth())
    OutlinedTextField(instructions, { instructions = it.take(Projects.MAX_INSTRUCTIONS) },
        label = { Text(stringResource(R.string.project_instructions)) }, minLines = 3, modifier = Modifier.fillMaxWidth())
    Text(stringResource(R.string.project_instructions_note, Projects.BUDGET), style = MaterialTheme.typography.bodySmall)
    Button(enabled = name.isNotBlank(), onClick = { save(edited()) }) { Text(stringResource(R.string.drawer_save)) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.project_link_memory), Modifier.weight(1f))
        Switch(project.linked, { save(edited().copy(linked = it)) })
    }

    Heading(R.string.project_files)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val added = withContext(Dispatchers.IO) {
                val read = readDocument(context, uri, displayName(context, uri))
                read is Document.Read.Ok && store.addDocument(project.id, read.document)
            }
            if (!added) Toast.makeText(context, R.string.attach_failed, Toast.LENGTH_LONG).show()
            onChanged()
        }
    }
    documents.forEach { d -> Removable(d.name) { doomed = true to d.name } }
    TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.project_add_file)) }

    if (skills.isNotEmpty()) {
        Heading(R.string.section_skills)
        skills.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(s.id in project.skills, { on ->
                    save(edited().copy(skills = if (on) project.skills + s.id else project.skills - s.id))
                }, enabled = s.enabled)
                Text(s.name)
            }
        }
    }

    Heading(R.string.project_memory)
    if (facts.isEmpty()) Text(stringResource(R.string.project_memory_empty), style = MaterialTheme.typography.bodySmall)
    facts.forEach { f -> Removable(f) { doomed = false to f } }

    Heading(R.string.drawer_chats)
    chats.forEach { (id, title) ->
        Text(title, Modifier.fillMaxWidth().clickable { onOpenChat(id) }.padding(vertical = 12.dp), maxLines = 1)
    }

    HorizontalDivider()
    Row {
        TextButton(onClick = { save(edited().copy(archived = !project.archived)); onGone() }) {
            Text(stringResource(if (project.archived) R.string.chats_unarchive else R.string.chats_archive))
        }
        TextButton(onClick = { deleting = true }) {
            Text(stringResource(R.string.memory_delete), color = MaterialTheme.colorScheme.error)
        }
    }

    if (deleting) Confirm(stringResource(R.string.project_delete_title, project.name), stringResource(R.string.project_delete_text),
        { deleting = false }) {
        vm.deleteProject(project.id)
        deleting = false
        onGone()
        onChanged()
    }
    doomed?.let { (isFile, what) ->
        Confirm(stringResource(R.string.memory_delete), what, { doomed = null }) {
            if (isFile) store.removeDocument(project.id, what) else store.memory(project.id)?.remove(what)
            doomed = null
            onChanged()
        }
    }
}

@Composable
private fun Heading(label: Int) {
    HorizontalDivider()
    Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun Removable(text: String, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        TextButton(onClick = onRemove) { Text(stringResource(R.string.memory_delete)) }
    }
}

@Composable
private fun Confirm(title: String, text: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.memory_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.card_cancel)) } }
    )
}
