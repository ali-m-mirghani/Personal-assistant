package com.personal.assistant.desktop

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Connecting services and preparing a tool's data by hand. [onRun] only puts a card up for approval. */
@Composable
fun ConnectorsPage(modifier: Modifier, onRun: (Mcp, Tool, Map<String, Any?>) -> Unit) {
    Page(tr("الموصلات", "Connectors"), modifier) {
        Text(
            tr(
                "ما ترسله إلى خدمة يخرج من جهازك، وقد يستهلك رصيدك فيها. لا يُنفَّذ شيء قبل موافقتك. المفاتيح تُحفظ في ‎.anvo مشفّرة بحساب ويندوز.",
                "What you send to a service leaves this computer and may use your credit there. Nothing runs before you approve. Keys are kept in .anvo, encrypted for your Windows account.",
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        Mcp.all.forEach { ServiceCard(it, onRun) }
    }
}

@Composable
private fun ServiceCard(mcp: Mcp, onRun: (Mcp, Tool, Map<String, Any?>) -> Unit) {
    val scope = rememberCoroutineScope()
    var connected by remember { mutableStateOf(mcp.connected) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    var tools by remember { mutableStateOf<List<Tool>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Tool?>(null) }

    fun work(job: () -> List<Tool>) {
        busy = true
        problem = ""
        scope.launch {
            val done = withContext(Dispatchers.IO) { runCatching(job) }
            done.onSuccess { tools = it }.onFailure { problem = it.message ?: it.javaClass.simpleName }
            connected = mcp.connected
            busy = false
        }
    }

    Section(mcp.service.name) {
        Text(mcp.service.url, style = MaterialTheme.typography.labelMedium)
        if (problem.isNotEmpty()) Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        if (busy) {
            Text(tr("لحظة… أكمل الدخول في المتصفح إن فُتح.", "Working… finish signing in if the browser opened."))
            TextButton(onClick = { McpAuth.cancel() }) { Text(tr("إلغاء الدخول", "Cancel sign-in")) }
        } else if (!connected) {
            PillButton(tr("صِل", "Connect")) { work { mcp.connect(); mcp.tools() } }
        } else {
            TextButton(onClick = { work { mcp.tools() } }) { Text(tr("اعرض الأدوات", "Show tools")) }
            TextButton(onClick = {
                tools = emptyList()
                chosen = null
                work { mcp.disconnect(); emptyList() }
            }) { Text(tr("افصل", "Disconnect")) }
        }
        val tool = chosen
        if (!busy && connected && tool != null) ToolForm(tool, onBack = { chosen = null }) { onRun(mcp, tool, it) }
        else if (!busy && connected && tools.isNotEmpty()) {
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("ابحث في ${tools.size} أداة", "Search ${tools.size} tools")) })
            val found = tools.filter { it.name.contains(search, true) || it.description.contains(search, true) }
            // A few at a time.
            found.take(8).forEach { item -> TextButton(onClick = { chosen = item }) { Text(item.name) } }
            if (found.size > 8) Text(tr("ضيّق البحث لرؤية الباقي.", "Search to see the rest."), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ToolForm(tool: Tool, onBack: () -> Unit, onReview: (Map<String, Any?>) -> Unit) {
    val typed = remember(tool) { mutableStateMapOf<String, String>() }
    var problem by remember(tool) { mutableStateOf("") }
    Text(tool.name, style = MaterialTheme.typography.titleSmall)
    Text(tool.description.take(600), style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content))
    Mcp.fields(tool).forEach { field ->
        val hint = listOf(field.type, if (field.required) tr("مطلوب", "required") else "", field.options.joinToString(" | ")).filter { it.isNotEmpty() }
        OutlinedTextField(
            typed[field.name].orEmpty(), { typed[field.name] = it }, Modifier.fillMaxWidth(), maxLines = 5,
            label = { Text(field.name) },
            supportingText = { Text((hint.joinToString(" · ") + "\n" + field.about.take(200)).trim()) },
        )
    }
    if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error)
    PillButton(tr("راجع قبل الإرسال", "Review before sending")) {
        val (arguments, wrong) = Mcp.arguments(tool, typed)
        problem = wrong.orEmpty()
        if (wrong == null) onReview(arguments)
    }
    TextButton(onClick = onBack) { Text(tr("رجوع", "Back")) }
}
