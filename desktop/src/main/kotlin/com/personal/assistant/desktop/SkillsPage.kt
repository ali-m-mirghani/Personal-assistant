package com.personal.assistant.desktop

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.personal.assistant.skills.Skills
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser

private fun pickSkill(): File? {
    val dialog = FileDialog(null as Frame?, "ZIP / .skill / SKILL.md", FileDialog.LOAD)
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}

private fun pickSkillFolder(): File? {
    val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}

/** Import, read before adding, switch on and off, and delete. */
@Composable
fun SkillsPage(skills: Skills, modifier: Modifier) {
    var all by remember { mutableStateOf(skills.all()) }
    var review by remember { mutableStateOf<Skills.Read?>(null) }
    var problem by remember { mutableStateOf("") }
    var doomed by remember { mutableStateOf("") }

    fun show(from: File?) {
        if (from == null) return
        review = SkillFiles.read(from)
        problem = if (review != null) "" else tr(
            "ليست مهارة صالحة: يلزم SKILL.md فيه name وdescription وتعليمات، وبحجم لا يتجاوز 2 ميغابايت.",
            "Not a usable skill: it needs SKILL.md with a name, a description and instructions, within 2 MB.",
        )
    }

    Page(tr("المهارات", "Skills"), modifier) {
        Text(
            tr(
                "المهارة نص يُعطى للنموذج عند طلبك: «استعمل مهارة الاسم: طلبك». سكربتاتها تُحفظ ولا تُشغَّل.",
                "A skill is text given to the model when you ask: “use skill name: your request”. Its scripts are kept and never run.",
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        Row {
            TextButton(onClick = { show(pickSkill()) }) { Text(tr("استيراد ملف", "Import a file")) }
            TextButton(onClick = { show(pickSkillFolder()) }) { Text(tr("استيراد مجلد", "Import a folder")) }
        }
        if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error)
        review?.let { read ->
            Section(read.name) {
                Text(read.description)
                Text(read.body, style = MaterialTheme.typography.bodySmall)
                if (read.files.isNotEmpty()) Text(read.files.keys.joinToString("\n"), style = MaterialTheme.typography.labelMedium)
                Row {
                    TextButton(onClick = {
                        if (skills.save(read.name, read.description, read.body, read.files) == null) {
                            problem = tr("لم تُضف: قد يكون الاسم مستعملاً أو الحجم كبيراً.", "Not added: the name may be taken, or it is too large.")
                        } else {
                            review = null
                            problem = ""
                            all = skills.all()
                        }
                    }) { Text(tr("أضف", "Add")) }
                    TextButton(onClick = { review = null; problem = "" }) { Text(tr("إلغاء", "Cancel")) }
                }
            }
        }
        all.forEach { skill ->
            Section(skill.name) {
                Text(skill.description, style = MaterialTheme.typography.bodySmall)
                Row {
                    Switch(checked = skill.enabled, onCheckedChange = { skills.enable(skill.id, it); all = skills.all() })
                    TextButton(onClick = {
                        if (doomed != skill.id) doomed = skill.id
                        else {
                            skills.delete(skill.id)
                            all = skills.all()
                        }
                    }) { Text(if (doomed == skill.id) tr("احذف؟", "Delete?") else tr("حذف", "Delete")) }
                }
            }
        }
    }
}
