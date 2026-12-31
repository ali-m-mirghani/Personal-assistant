package com.personal.assistant.ui

import androidx.compose.material3.RadioButton
import com.personal.assistant.files.DeviceFiles
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.personal.assistant.files.CardScan
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.actions.DeviceCommand
import com.personal.assistant.actions.PhoneNumbers
import com.personal.assistant.ai.LocalToolSchemas
import com.personal.assistant.skills.Skills
import java.text.DateFormat
import java.text.DateFormatSymbols
import java.util.Date

/** Preview or contact choice. Nothing happens until the user taps a button here. */
@Composable
fun PendingCard(
    pending: PendingAction,
    onChoose: (Int, Boolean) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onContact: (CardScan.Contact) -> Unit,
    onReceipt: (CardScan.Receipt) -> Unit,
    onCreateFile: (place: String, path: String, name: String, content: String) -> Unit,
    onPreviewFile: (name: String, content: String) -> Unit,
    onSkill: (name: String, description: String, body: String) -> Unit,
    onCloud: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val fresh = !Appearance.look.classic
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(if (fresh) 28.dp else 24.dp),
        color = if (fresh) colors.surfaceContainer else colors.surfaceVariant,
        // A card that waits for a yes: tinted towards the accent, so it stands apart from the chat.
        border = BorderStroke(1.dp, if (fresh) androidx.compose.ui.graphics.lerp(colors.outlineVariant, colors.primary, 0.45f) else colors.primary)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            when (pending) {
                is PendingAction.ChooseContact -> ChooseContent(pending, onChoose, onCancel)
                is PendingAction.ConfirmWhatsApp -> ConfirmContent(pending, onConfirm, onCancel)
                is PendingAction.ConfirmDevice -> ConfirmDeviceContent(pending.command, onConfirm, onCancel)
                is PendingAction.ConfirmModelCall -> ConfirmModelContent(pending, onConfirm, onCancel)
                is PendingAction.ConfirmLocal -> ConfirmLocalContent(pending, onConfirm, onCancel)
                is PendingAction.ReviewScan -> {
                    pending.contact?.let { ContactReview(it, onContact, onCancel) }
                    pending.receipt?.let { ReceiptReview(it, onReceipt, onCancel) }
                }
                is PendingAction.CreateFile -> CreateFileContent(pending, onCreateFile, onPreviewFile, onCancel)
                is PendingAction.ReviewSkill -> SkillReview(pending, onSkill, onCancel)
                is PendingAction.DeleteSkill -> {
                    Text(stringResource(R.string.skill_delete_title), style = MaterialTheme.typography.titleSmall)
                    Field(R.string.skill_name, pending.name)
                    CardActions(R.string.skill_delete, onConfirm, onCancel)
                }
                is PendingAction.ReadFile -> ReadFileContent(pending, onConfirm, onCancel)
                is PendingAction.ReviewCloud -> ReviewCloudContent(pending, onCloud, onCancel)
            }
        }
    }
}

@Composable
private fun ChooseContent(p: PendingAction.ChooseContact, onChoose: (Int, Boolean) -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = stringResource(if (p.onlyTransliterated) R.string.card_choose_similar else R.string.card_choose),
        style = MaterialTheme.typography.titleSmall
    )
    var always by remember(p) { mutableStateOf(false) }
    if (p.query.isNotBlank()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().toggleable(value = always, onValueChange = { always = it })
        ) {
            Checkbox(checked = always, onCheckedChange = null)
            Text(stringResource(R.string.card_always, p.query), modifier = Modifier.padding(start = 8.dp))
        }
    }
    Spacer(Modifier.height(8.dp))
    Column(
        modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        p.options.forEachIndexed { index, option ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.background,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onChoose(index, always) }
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(option.name, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                    Text(
                        text = PhoneNumbers.display(option.international) +
                            if (option.label.isNotBlank()) "  ·  ${option.label}" else "",
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onCancel) { Text(stringResource(R.string.card_cancel)) }
    }
}

@Composable
private fun ConfirmContent(p: PendingAction.ConfirmWhatsApp, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(stringResource(R.string.card_whatsapp_title), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.card_to), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    Text(
        text = p.recipientName ?: stringResource(R.string.card_yourself),
        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
    )
    Text(
        text = PhoneNumbers.display(p.international),
        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
        color = colors.onSurfaceVariant
    )
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.card_message), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    // The exact string that is passed to WhatsApp.
    Surface(shape = RoundedCornerShape(12.dp), color = colors.background, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = p.body,
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
        )
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = if (p.sendAt == null) stringResource(R.string.card_hint_sends) else stringResource(
            R.string.card_hint_scheduled,
            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                .format(java.util.Date(p.sendAt))
        ),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Start
    )
    Spacer(Modifier.height(8.dp))
    CardActions(if (p.sendAt == null) R.string.card_confirm else R.string.card_schedule, onConfirm, onCancel)
}

@Composable
private fun Field(labelRes: Int, value: String, ltr: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(stringResource(labelRes), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    Text(
        text = value,
        style = MaterialTheme.typography.bodyLarge.copy(textDirection = if (ltr) TextDirection.Ltr else TextDirection.Content)
    )
    Spacer(Modifier.height(8.dp))
}

/** The preview of a device task. Every value shown here is the value that will be passed to the phone's app. */
@Composable
private fun ConfirmDeviceContent(command: DeviceCommand, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val dateTime = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)

    val titleRes: Int
    val hintRes: Int
    val confirmRes: Int
    when (command) {
        is DeviceCommand.Dial -> {
            titleRes = R.string.card_call_title
            hintRes = if (command.direct) R.string.card_hint_call_direct else R.string.card_hint_call_dialer
            confirmRes = R.string.card_confirm_call
        }
        is DeviceCommand.SetAlarm -> {
            titleRes = R.string.card_alarm_title
            hintRes = R.string.card_hint_alarm
            confirmRes = R.string.card_confirm_alarm
        }
        is DeviceCommand.SetTimer -> {
            titleRes = R.string.card_timer_title
            hintRes = R.string.card_hint_timer
            confirmRes = R.string.card_confirm_timer
        }
        is DeviceCommand.CreateEvent -> {
            titleRes = R.string.card_event_title
            hintRes = R.string.card_hint_event
            confirmRes = R.string.card_confirm_event
        }
        else -> {
            titleRes = R.string.card_call_title
            hintRes = R.string.card_hint_call_dialer
            confirmRes = R.string.card_confirm
        }
    }

    Text(stringResource(titleRes), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(10.dp))
    when (command) {
        is DeviceCommand.Dial -> {
            if (command.name != null) Field(R.string.card_to, command.name)
            Field(R.string.card_number, PhoneNumbers.display(command.international), ltr = true)
        }
        is DeviceCommand.SetAlarm -> {
            Field(R.string.card_time, clockText(context, command.hour * 60 + command.minute), ltr = true)
            Field(R.string.card_label, command.label)
            if (command.days.isNotEmpty()) {
                val names = DateFormatSymbols.getInstance(locale).weekdays
                Field(R.string.card_repeat, command.days.joinToString("، ") { names[it] })
            }
        }
        is DeviceCommand.SetTimer -> {
            Field(R.string.card_duration, durationText(context, command.seconds))
            Field(R.string.card_label, command.label)
        }
        is DeviceCommand.CreateEvent -> {
            Field(R.string.card_event_name, command.title)
            Field(R.string.card_starts, dateTime.format(Date(command.startMillis)))
            Field(R.string.card_ends, dateTime.format(Date(command.endMillis)))
            if (command.location != null) Field(R.string.card_location, command.location)
        }
        else -> Unit
    }
    Text(
        text = stringResource(hintRes),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Start
    )
    Spacer(Modifier.height(8.dp))
    CardActions(confirmRes, onConfirm, onCancel)
}


@Composable
private fun ConfirmLocalContent(p: PendingAction.ConfirmLocal, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val title = when (p.call.name) {
        LocalToolSchemas.FORGET -> R.string.card_forget_title
        LocalToolSchemas.DELETE_TASKS -> R.string.card_delete_tasks_title
        LocalToolSchemas.CLEAR_NOTIFICATIONS -> R.string.card_clear_title
        LocalToolSchemas.REPLY -> R.string.card_reply_title
        "schedule_task", LocalToolSchemas.SCHEDULE_SMART -> R.string.card_task_title
        "remember_fact" -> R.string.card_fact_title
        "schedule_repeating" -> R.string.card_task_title
        "delete_item" -> R.string.card_delete_item_title
        LocalToolSchemas.LEARN_PHRASE -> R.string.card_learn_title
        LocalToolSchemas.CLEAR_LEARNED -> R.string.card_clear_learned_title
        LocalToolSchemas.EXPORT_MISSED -> R.string.card_export_missed_title
        LocalToolSchemas.SHARE_CRASH -> R.string.card_share_crash_title
        LocalToolSchemas.FORGET_ABOUT -> R.string.card_forget_title
        LocalToolSchemas.IMPORT_MEMORY -> R.string.card_import_title
        LocalToolSchemas.CLEAR_MEMORY -> R.string.memory_clear_all
        LocalToolSchemas.CLEAR_SENSITIVE -> R.string.memory_clear_sensitive
        LocalToolSchemas.EXPORT_EXPENSES -> R.string.card_export_expenses_title
        "run_routine" -> R.string.card_routine_title
        LocalToolSchemas.EDIT_EVENT -> R.string.card_event_edit_title
        LocalToolSchemas.RUN_MACRO -> R.string.card_macro_title
        "morning_summary" -> R.string.card_morning_title
        "save_shared" -> R.string.card_shared_title
        "online_action" -> R.string.card_online_title
        else -> R.string.card_notifications_title
    }
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(10.dp))
    if (p.detail.isNotEmpty()) {
        Text(
            text = p.detail,
            modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
        )
        Spacer(Modifier.height(8.dp))
    }
    CardActions(R.string.card_confirm_run, onConfirm, onCancel)
}

@Composable
private fun ScanField(label: Int, value: String, onValue: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onValue, singleLine = true,
        label = { Text(stringResource(label)) },
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ContactReview(read: CardScan.Contact, onSave: (CardScan.Contact) -> Unit, onCancel: () -> Unit) {
    var c by remember(read) { mutableStateOf(read) }
    Text(stringResource(R.string.card_contact_title), style = MaterialTheme.typography.titleSmall)
    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
        ScanField(R.string.scan_name, c.name) { c = c.copy(name = it) }
        ScanField(R.string.scan_phone, c.phone) { c = c.copy(phone = it) }
        ScanField(R.string.scan_phone2, c.secondPhone) { c = c.copy(secondPhone = it) }
        ScanField(R.string.scan_email, c.email) { c = c.copy(email = it) }
        ScanField(R.string.scan_company, c.company) { c = c.copy(company = it) }
        ScanField(R.string.scan_title, c.title) { c = c.copy(title = it) }
        ScanField(R.string.scan_website, c.website) { c = c.copy(website = it) }
        ScanField(R.string.scan_address, c.address) { c = c.copy(address = it) }
    }
    Spacer(Modifier.height(8.dp))
    CardActions(R.string.card_contact_open, { onSave(c) }, onCancel)
}

@Composable
private fun ReceiptReview(read: CardScan.Receipt, onSave: (CardScan.Receipt) -> Unit, onCancel: () -> Unit) {
    var r by remember(read) { mutableStateOf(read) }
    Text(stringResource(R.string.card_receipt_title), style = MaterialTheme.typography.titleSmall)
    ScanField(R.string.scan_amount, r.amount) { r = r.copy(amount = it) }
    ScanField(R.string.scan_what, r.what) { r = r.copy(what = it) }
    ScanField(R.string.scan_date, r.date) { r = r.copy(date = it) }
    if (r.amount.trim().toDoubleOrNull()?.let { it > 0 } != true) {
        Text(stringResource(R.string.scan_amount_needed), color = MaterialTheme.colorScheme.error)
    }
    Spacer(Modifier.height(8.dp))
    CardActions(R.string.card_receipt_save, { onSave(r) }, onCancel)
}

/** The new file, editable. What is shown here is what gets written (idea 17). */
@Composable
private fun CreateFileContent(
    p: PendingAction.CreateFile, onCreate: (String, String, String, String) -> Unit,
    onPreview: (String, String) -> Unit, onCancel: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var name by remember(p) { mutableStateOf(p.name) }
    var content by remember(p) { mutableStateOf(p.content) }
    var path by remember(p) { mutableStateOf(p.path) }
    var place by remember(p) { mutableStateOf(p.places.firstOrNull { it.id == p.place } ?: p.places.first()) }
    val safe = DeviceFiles.fileName(name)

    Text(stringResource(R.string.card_file_create_title), style = MaterialTheme.typography.titleSmall)
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
        p.notes.forEach { note ->
            WarningLine(
                stringResource(when (note) {
                    FileNote.WRITTEN -> R.string.card_file_note_written
                    FileNote.TEXT_ONLY -> R.string.card_file_note_text_only
                    FileNote.FIRST_SHEET -> R.string.card_file_note_first_sheet
                    FileNote.PARTIAL -> R.string.card_file_note_partial
                }),
                MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ScanField(R.string.card_file_name, name) { name = it }
        // The name as it will be written, when it differs from what was typed.
        if (safe == null) Text(stringResource(R.string.card_file_bad_name), color = colors.error)
        else if (safe != name) Text(stringResource(R.string.card_file_saved_as, safe), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = content, onValueChange = { content = it },
            label = { Text(stringResource(R.string.card_file_content)) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.card_file_place), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        p.places.forEach { option ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().toggleable(value = option == place, onValueChange = { place = option })
            ) {
                RadioButton(selected = option == place, onClick = null)
                Text(option.label.ifEmpty { stringResource(R.string.card_file_chat_only) }, modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp))
            }
        }
        if (place.allFiles) ScanField(R.string.card_file_path, path) { path = it }
    }
    if (p.failed) Text(stringResource(R.string.card_file_failed), color = colors.error)
    Spacer(Modifier.height(8.dp))
    val ready = safe != null && content.isNotBlank()
    TextButton(enabled = ready, onClick = { if (safe != null) onPreview(safe, content) }) {
        Text(stringResource(R.string.files_preview))
    }
    CardActions(R.string.card_file_create, { if (ready) onCreate(place.id, path, safe!!, content) }, onCancel)
}

/** The whole skill, editable: what is read here is what is saved (idea 19). */
@Composable
internal fun SkillReview(p: PendingAction.ReviewSkill, onSave: (String, String, String) -> Unit, onCancel: () -> Unit) {
    var name by remember(p) { mutableStateOf(p.name) }
    var description by remember(p) { mutableStateOf(p.description) }
    var body by remember(p) { mutableStateOf(p.body) }
    val ready = Skills.parse(Skills.markdown(name, description, body)) != null

    Text(stringResource(R.string.skill_review_title), style = MaterialTheme.typography.titleSmall)
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
        if (p.written) WarningLine(stringResource(R.string.card_file_note_written), MaterialTheme.colorScheme.onSurfaceVariant)
        ScanField(R.string.skill_name, name) { name = it }
        ScanField(R.string.skill_description, description) { description = it }
        OutlinedTextField(
            value = body, onValueChange = { body = it },
            label = { Text(stringResource(R.string.skill_body)) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            minLines = 4, modifier = Modifier.fillMaxWidth()
        )
        if (p.files.isNotEmpty()) Text(p.files.keys.joinToString("\n"), style = MaterialTheme.typography.bodySmall)
        if (p.files.keys.any { it.startsWith("scripts/") }) {
            WarningLine(stringResource(R.string.skill_scripts), MaterialTheme.colorScheme.error)
        }
    }
    if (p.failed) Text(stringResource(R.string.skill_failed), color = MaterialTheme.colorScheme.error)
    Spacer(Modifier.height(8.dp))
    CardActions(R.string.skill_save, { if (ready) onSave(name, description, body) }, onCancel)
}

@Composable
private fun ReadFileContent(p: PendingAction.ReadFile, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Text(stringResource(R.string.card_file_read_title), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(10.dp))
    Field(R.string.card_file_name, p.hit.name)
    if (p.hit.where.isNotEmpty()) Field(R.string.card_file_place, p.hit.where)
    Text(
        stringResource(R.string.card_file_read_hint),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(8.dp))
    CardActions(R.string.card_file_read, onConfirm, onCancel)
}

@Composable
private fun ReviewCloudContent(p: PendingAction.ReviewCloud, onSend: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember(p.draft) { mutableStateOf(p.draft.scan.masked) }
    val small = MaterialTheme.typography.bodySmall
    Text(stringResource(R.string.card_cloud_title), style = MaterialTheme.typography.titleSmall)
    if (!p.draft.scan.clean) {
        Text(stringResource(R.string.card_cloud_hidden, p.draft.scan.names(p.draft.arabic)), style = small)
    }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = text, onValueChange = { text = it },
        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
    )
    Text(stringResource(R.string.card_cloud_note), style = small, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
    CardActions(R.string.card_cloud_send, { onSend(text) }, onCancel)
}

/** Generic preview of a model-chosen call: the exact tool name and arguments that will run. */
@Composable
private fun ConfirmModelContent(p: PendingAction.ConfirmModelCall, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(stringResource(R.string.card_model_title), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.card_model_action), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    Surface(shape = RoundedCornerShape(12.dp), color = colors.background, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = p.call.name + "(" + p.call.args.entries.joinToString { "${it.key}=${it.value}" } + ")",
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)
        )
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.card_hint_model),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant
    )
    Spacer(Modifier.height(8.dp))
    CardActions(R.string.card_confirm_run, onConfirm, onCancel)
}

@Composable
private fun CardActions(confirmRes: Int, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onConfirm, modifier = Modifier.weight(1f).height(48.dp)) { Text(stringResource(confirmRes)) }
        OutlinedButton(onClick = onCancel, modifier = Modifier.height(48.dp)) { Text(stringResource(R.string.card_cancel)) }
    }
}
