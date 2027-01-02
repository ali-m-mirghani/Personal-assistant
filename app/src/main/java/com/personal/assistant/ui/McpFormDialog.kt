package com.personal.assistant.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.net.AndroidKeys
import com.personal.assistant.net.HttpsTransport
import com.personal.assistant.net.Keys
import com.personal.assistant.net.Mcp
import com.personal.assistant.net.McpForm
import com.personal.assistant.net.McpSignIn
import com.personal.assistant.net.McpTool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pick a tool and fill its fields. It only builds the command; the chat still shows the approval card. */
@Composable
internal fun McpFormDialog(onClose: () -> Unit, onSend: (String) -> Unit) {
    val context = LocalContext.current
    val keys = remember { AndroidKeys.get(context) }
    val ready = remember { keys.flag(Keys.ONLINE) && keys.get(Keys.MCP_URL).isNotBlank() }
    var tools by remember { mutableStateOf<List<McpTool>?>(null) }
    var error by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<McpTool?>(null) }
    var bad by remember { mutableStateOf("") }
    val typed = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(Unit) {
        if (!ready) return@LaunchedEffect
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val url = keys.get(Keys.MCP_URL).trim()
                val transport = HttpsTransport()
                Mcp(transport, url, McpSignIn.token(keys, transport, url)).catalog()
            }
        }
        result.onSuccess { tools = it }.onFailure { error = it.message ?: it.javaClass.simpleName }
    }

    val tool = chosen
    val fields = remember(tool) { tool?.let { McpForm.fields(it.schema) }.orEmpty() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tool?.name ?: stringResource(R.string.mcp_form_pick)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val list = tools
                when {
                    !ready -> Text(stringResource(R.string.mcp_form_setup))
                    error.isNotEmpty() -> Text(stringResource(R.string.mcp_form_failed) + ": " + error)
                    list == null -> Text(stringResource(R.string.mcp_form_loading))
                    list.isEmpty() -> Text(stringResource(R.string.mcp_form_none))
                    tool == null -> list.forEach {
                        Column(Modifier.fillMaxWidth().clickable { typed.clear(); bad = ""; chosen = it }.padding(vertical = 8.dp)) {
                            Text(it.name, style = MaterialTheme.typography.titleSmall)
                            Text(it.description, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                    }
                    else -> fields.forEach { field ->
                        Text(field.name + if (field.required) " *" else "", style = MaterialTheme.typography.titleSmall)
                        if (field.description.isNotEmpty()) Text(field.description.take(200), style = MaterialTheme.typography.bodySmall)
                        if (bad == field.name) Text(stringResource(R.string.mcp_form_bad), color = MaterialTheme.colorScheme.error)
                        if (field.options.isNotEmpty()) field.options.forEach { option ->
                            val text = option.toString()
                            val on = typed[field.name] == text
                            // A second tap clears an optional choice.
                            TextButton(onClick = { typed[field.name] = if (on) "" else text }) {
                                Text((if (on) "● " else "○ ") + text)
                            }
                        } else OutlinedTextField(
                            value = typed[field.name].orEmpty(),
                            onValueChange = { typed[field.name] = it },
                            placeholder = { Text(field.type) },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (tool != null) TextButton(onClick = {
                val (command, wrong) = McpForm.command(tool.name, fields, typed)
                if (command != null) onSend(command) else bad = wrong.orEmpty()
            }) { Text(stringResource(R.string.mcp_form_next)) }
        },
        dismissButton = {
            TextButton(onClick = { if (tool != null) chosen = null else onClose() }) {
                Text(stringResource(if (tool != null) R.string.mcp_form_back else R.string.mcp_form_cancel))
            }
        }
    )
}
