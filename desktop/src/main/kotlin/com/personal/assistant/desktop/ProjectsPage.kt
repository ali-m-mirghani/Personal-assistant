package com.personal.assistant.desktop

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Making projects, their instructions and files, and starting a chat inside one. */
@Composable
fun ProjectsPage(store: ProjectStore, busy: Boolean, modifier: Modifier, onChat: (String) -> Unit) {
    var all by remember { mutableStateOf(store.all()) }
    var name by remember { mutableStateOf("") }
    var doomed by remember { mutableStateOf("") }

    Page(tr("المشاريع", "Projects"), modifier) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(tr("اسم مشروع جديد", "New project name")) }, singleLine = true)
        TextButton(enabled = name.isNotBlank(), onClick = {
            if (store.create(name) != null) {
                name = ""
                all = store.all()
            }
        }) { Text(tr("أنشئ", "Create")) }
        all.forEach { project ->
            key(project.id) {
                var instructions by remember { mutableStateOf(project.instructions) }
                var saved by remember { mutableStateOf(project.instructions) }
                var files by remember { mutableStateOf(store.files(project.id)) }
                var problem by remember { mutableStateOf("") }
                Section(project.name) {
                    OutlinedTextField(
                        instructions, { instructions = it.take(4000) }, Modifier.fillMaxWidth(),
                        label = { Text(tr("تعليمات المشروع (يصل النموذج أول 600 حرف)", "Instructions (the model gets the first 600 characters)")) },
                    )
                    if (instructions != saved) TextButton(onClick = {
                        if (store.instruct(project.id, instructions)) saved = instructions
                    }) { Text(tr("احفظ التعليمات", "Save instructions")) }
                    files.forEach { file ->
                        Row {
                            Text(file.name, Modifier.weight(1f))
                            TextButton(onClick = { store.remove(project.id, file.name); files = store.files(project.id) }) { Text("✕") }
                        }
                    }
                    if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error)
                    Row {
                        TextButton(onClick = {
                            pickTextFile()?.let { file ->
                                problem = when (val result = Attachment.read(file)) {
                                    is Attachment.Result.Refused -> result.why
                                    is Attachment.Result.Read ->
                                        if (store.add(project.id, file)) "" else tr("تعذرت الإضافة: الحد 10 ملفات.", "Not added: the limit is 10 files.")
                                }
                                files = store.files(project.id)
                            }
                        }) { Text(tr("أضف ملفاً", "Add a file")) }
                        TextButton(enabled = !busy, onClick = { onChat(project.id) }) { Text(tr("محادثة جديدة فيه", "New chat in it")) }
                        TextButton(onClick = {
                            if (doomed != project.id) doomed = project.id
                            else {
                                store.delete(project.id)
                                all = store.all()
                            }
                        }) { Text(if (doomed == project.id) tr("احذف؟ تبقى محادثاته", "Delete? Its chats stay") else tr("حذف", "Delete")) }
                    }
                }
            }
        }
    }
}
