package com.personal.assistant.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.personal.assistant.R
import com.personal.assistant.skills.Skills
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** Idea 19: import, read, switch, export and delete skills. Nothing imported is active before it is read. */
@Composable
internal fun SkillsSettings() {
    val context = LocalContext.current
    val skills = remember { Skills(File(context.filesDir, "skills")) }
    var all by remember { mutableStateOf(skills.all()) }
    var review by remember { mutableStateOf<PendingAction.ReviewSkill?>(null) }
    var doomed by remember { mutableStateOf<Skills.Skill?>(null) }
    var saving by remember { mutableStateOf("") }

    fun toast(text: Int) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun show(read: Skills.Read?) {
        if (read == null) toast(R.string.skill_bad)
        else review = PendingAction.ReviewSkill(read.name, read.description, read.body, files = read.files)
    }

    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) show(runCatching {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: "skill.zip"
            context.contentResolver.openInputStream(uri)!!.use { capped(it) }?.let { Skills.read(it, name) }
        }.getOrNull())
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) show(runCatching { Skills.fromFiles(tree(context, uri)) }.getOrNull())
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val bytes = skills.export(saving)
        if (uri != null && bytes != null) {
            val done = runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) } }.isSuccess
            toast(if (done) R.string.preview_saved else R.string.attach_failed)
        }
    }

    Text(stringResource(R.string.skill_hint), style = MaterialTheme.typography.bodySmall)
    all.forEach { skill ->
        SwitchRow(skill.name, skill.enabled) { on ->
            skills.enable(skill.id, on)
            all = skills.all()
        }
        Text(skill.description, style = MaterialTheme.typography.bodySmall, maxLines = 3)
        if (skill.hasScripts) Text(stringResource(R.string.skill_scripts), style = MaterialTheme.typography.bodySmall)
        Row {
            TextButton(onClick = { review = PendingAction.ReviewSkill(skill.name, skill.description, skill.body, skill.id, skill.files) }) {
                Text(stringResource(R.string.skill_edit))
            }
            TextButton(onClick = { saving = skill.id; export.launch(skill.name + ".skill") }) { Text(stringResource(R.string.skill_export)) }
            TextButton(onClick = { doomed = skill }) { Text(stringResource(R.string.skill_delete)) }
        }
    }
    OutlinedButton(onClick = { file.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.skill_import_file)) }
    OutlinedButton(onClick = { folder.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.skill_import_folder)) }

    review?.let { card ->
        Dialog(onDismissRequest = { review = null }) {
            Surface {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    SkillReview(card, { name, description, body ->
                        if (skills.save(name, description, body, card.files, card.id) == null) {
                            review = card.copy(name = name, description = description, body = body, failed = true)
                        } else {
                            review = null
                            all = skills.all()
                        }
                    }, { review = null })
                }
            }
        }
    }
    doomed?.let { skill ->
        AlertDialog(
            onDismissRequest = { doomed = null },
            title = { Text(stringResource(R.string.skill_delete_title)) },
            text = { Text(skill.name) },
            confirmButton = {
                TextButton(onClick = { skills.delete(skill.id); doomed = null; all = skills.all() }) { Text(stringResource(R.string.skill_delete)) }
            },
            dismissButton = { TextButton(onClick = { doomed = null }) { Text(stringResource(R.string.card_cancel)) } }
        )
    }
}

/** Null when the file is larger than a skill may be. */
private fun capped(input: InputStream): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) return out.toByteArray()
        out.write(buffer, 0, n)
        if (out.size() > Skills.MAX_BYTES) return null
    }
}

/** The files of a chosen folder by path, within the limits of a skill. */
private fun tree(context: Context, root: Uri): Map<String, ByteArray> {
    val out = LinkedHashMap<String, ByteArray>()
    var total = 0
    val queue = ArrayDeque(listOf(Triple(DocumentsContract.getTreeDocumentId(root), "", 0)))
    val columns = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE
    )
    while (queue.isNotEmpty()) {
        val (id, path, depth) = queue.removeFirst()
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(root, id), columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val child = c.getString(0)
                val name = path + c.getString(1)
                if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (depth < 5) queue.add(Triple(child, "$name/", depth + 1))
                    continue
                }
                require(out.size < Skills.MAX_FILES)
                val uri = DocumentsContract.buildDocumentUriUsingTree(root, child)
                val bytes = requireNotNull(context.contentResolver.openInputStream(uri)!!.use { capped(it) })
                total += bytes.size
                require(total <= Skills.MAX_BYTES)
                out[name] = bytes
            }
        }
    }
    return out
}
