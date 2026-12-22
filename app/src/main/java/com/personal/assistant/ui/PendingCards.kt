package com.personal.assistant.ui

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
import java.text.DateFormat
import java.text.DateFormatSymbols
import java.util.Date

/** Preview or contact choice. Nothing happens until the user taps a button here. */
@Composable
fun PendingCard(
    pending: PendingAction,
    onChoose: (Int) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            when (pending) {
                is PendingAction.ChooseContact -> ChooseContent(pending, onChoose, onCancel)
                is PendingAction.ConfirmWhatsApp -> ConfirmContent(pending, onConfirm, onCancel)
                is PendingAction.ConfirmDevice -> ConfirmDeviceContent(pending.command, onConfirm, onCancel)
                is PendingAction.ConfirmModelCall -> ConfirmModelContent(pending, onConfirm, onCancel)
                is PendingAction.ConfirmLocal -> ConfirmLocalContent(pending, onConfirm, onCancel)
            }
        }
    }
}

@Composable
private fun ChooseContent(p: PendingAction.ChooseContact, onChoose: (Int) -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = stringResource(if (p.onlyTransliterated) R.string.card_choose_similar else R.string.card_choose),
        style = MaterialTheme.typography.titleSmall
    )
    Spacer(Modifier.height(8.dp))
    Column(
        modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        p.options.forEachIndexed { index, option ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceVariant,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onChoose(index) }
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
    Surface(shape = RoundedCornerShape(12.dp), color = colors.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = p.body,
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
        )
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.card_hint_sends),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Start
    )
    Spacer(Modifier.height(8.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onCancel) { Text(stringResource(R.string.card_cancel)) }
        Spacer(Modifier.padding(4.dp))
        Button(onClick = onConfirm) { Text(stringResource(R.string.card_confirm)) }
    }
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
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onCancel) { Text(stringResource(R.string.card_cancel)) }
        Spacer(Modifier.padding(4.dp))
        Button(onClick = onConfirm) { Text(stringResource(confirmRes)) }
    }
}


@Composable
private fun ConfirmLocalContent(p: PendingAction.ConfirmLocal, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val title = when (p.call.name) {
        LocalToolSchemas.FORGET -> R.string.card_forget_title
        LocalToolSchemas.DELETE_TASKS -> R.string.card_delete_tasks_title
        LocalToolSchemas.CLEAR_NOTIFICATIONS -> R.string.card_clear_title
        LocalToolSchemas.REPLY -> R.string.card_reply_title
        "schedule_task" -> R.string.card_task_title
        "remember_fact" -> R.string.card_fact_title
        "schedule_repeating" -> R.string.card_task_title
        "delete_item" -> R.string.card_delete_item_title
        "run_routine" -> R.string.card_routine_title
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
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onCancel) { Text(stringResource(R.string.card_cancel)) }
        Spacer(Modifier.padding(4.dp))
        Button(onClick = onConfirm) { Text(stringResource(R.string.card_confirm_run)) }
    }
}

/** Generic preview of a model-chosen call: the exact tool name and arguments that will run. */
@Composable
private fun ConfirmModelContent(p: PendingAction.ConfirmModelCall, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(stringResource(R.string.card_model_title), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.card_model_action), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    Surface(shape = RoundedCornerShape(12.dp), color = colors.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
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
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onCancel) { Text(stringResource(R.string.card_cancel)) }
        Spacer(Modifier.padding(4.dp))
        Button(onClick = onConfirm) { Text(stringResource(R.string.card_confirm_run)) }
    }
}
