package com.personal.assistant.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.net.AndroidKeys
import com.personal.assistant.net.Keys
import com.personal.assistant.net.Pairing
import com.personal.assistant.net.SearchProvider

/** The content of the "Online" card: the two consents, then one foldable group per service. */
@Composable
fun OnlineSettings() {
    val context = LocalContext.current
    val keys = remember { AndroidKeys.get(context) }

    Consent(keys, Keys.ONLINE, R.string.setting_online)
    Text(stringResource(R.string.setting_online_hint), style = MaterialTheme.typography.bodySmall)

    Group(R.string.setting_search_key) { SearchSettings(keys) }
    Group(R.string.menu_cloud) {
        Consent(keys, Keys.CLOUD, R.string.setting_cloud)
        KeyField(keys, Keys.CLOUD_URL, R.string.setting_cloud_url, hint = Keys.DEFAULT_CLOUD_URL)
        KeyField(keys, Keys.CLOUD_KEY, R.string.setting_cloud_key, secret = true)
        KeyField(keys, Keys.CLOUD_NAME, R.string.setting_cloud_name, hint = Keys.DEFAULT_CLOUD_NAME)
        Text(stringResource(R.string.cloud_backup), style = MaterialTheme.typography.bodySmall)
        KeyField(keys, Keys.CLOUD2_URL, R.string.setting_cloud_url)
        KeyField(keys, Keys.CLOUD2_KEY, R.string.setting_cloud_key, secret = true)
        KeyField(keys, Keys.CLOUD2_NAME, R.string.setting_cloud_name)
    }
    Group(R.string.setting_pc) {
        Text(stringResource(R.string.setting_pc_hint), style = MaterialTheme.typography.bodySmall)
        var code by remember { mutableStateOf("") }
        var paired by remember { mutableStateOf(0) }
        OutlinedTextField(
            value = code,
            onValueChange = { code = it },
            label = { Text(stringResource(R.string.setting_pair_code)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Pairing.parse(code)?.let {
            PairDialog(it, keys) { saved ->
                code = ""
                if (saved) paired++
            }
        }
        // Made anew after pairing, so the fields show what was saved.
        key(paired) {
            KeyField(keys, Keys.PC_URL, R.string.setting_pc_url, hint = "https://my-pc.example.ts.net/v1")
            KeyField(keys, Keys.PC_KEY, R.string.setting_pc_key, secret = true)
            KeyField(keys, Keys.PC_CONTROL, R.string.setting_pc_control, secret = true)
        }
        var controlling by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { controlling = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.control_title))
        }
        if (controlling) ComputerControl(keys) { controlling = false }
        KeyField(keys, Keys.PC_NAME, R.string.setting_cloud_name, hint = Keys.DEFAULT_PC_NAME)
    }
    Service("Google") {
        KeyField(keys, Keys.GOOGLE_URL, R.string.setting_script_url, secret = true)
        KeyField(keys, Keys.GOOGLE_SECRET, R.string.setting_secret, secret = true)
    }
    Service("Telegram") {
        KeyField(keys, Keys.TELEGRAM_TOKEN, R.string.setting_token, secret = true)
        KeyField(keys, Keys.TELEGRAM_CHAT, R.string.setting_chat_id)
    }
    Service("Home Assistant") {
        KeyField(keys, Keys.HA_URL, R.string.setting_server)
        KeyField(keys, Keys.HA_TOKEN, R.string.setting_token, secret = true)
    }
    Service("GitHub") {
        KeyField(keys, Keys.GITHUB_REPO, R.string.setting_repo)
        KeyField(keys, Keys.GITHUB_TOKEN, R.string.setting_token, secret = true)
    }
    Service("Notion") {
        KeyField(keys, Keys.NOTION_PAGE, R.string.setting_page)
        KeyField(keys, Keys.NOTION_TOKEN, R.string.setting_token, secret = true)
    }
    Service("MCP") {
        var signed by remember { mutableStateOf(0) }
        McpConnect(keys) { signed++ }
        // Made anew after signing in or out, so the fields show what was saved.
        key(signed) {
            KeyField(keys, Keys.MCP_URL, R.string.setting_server)
            KeyField(keys, Keys.MCP_TOKEN, R.string.setting_token, secret = true)
        }
    }
}

@Composable
private fun SearchSettings(keys: Keys) {
    var chosen by remember { mutableStateOf(keys.get(Keys.SEARCH_PROVIDER)) }
    Text(stringResource(R.string.search_use), style = MaterialTheme.typography.bodySmall)
    (listOf("" to stringResource(R.string.search_auto)) + SearchProvider.entries.map { it.name to it.title }).forEach { (id, title) ->
        val pick = { chosen = id; keys.set(Keys.SEARCH_PROVIDER, id) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable(onClick = pick)) {
            RadioButton(selected = chosen == id, onClick = pick)
            Text(title)
        }
    }
    if (chosen.isNotEmpty()) {
        var fallback by remember { mutableStateOf(!keys.flag(Keys.SEARCH_NO_FALLBACK)) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.search_fallback), modifier = Modifier.weight(1f))
            Switch(checked = fallback, onCheckedChange = { fallback = it; keys.flag(Keys.SEARCH_NO_FALLBACK, !it) })
        }
    }
    SearchProvider.entries.forEach { p ->
        KeyField(keys, p.keyId, R.string.setting_token, secret = true, name = p.title)
    }
    Text(stringResource(R.string.search_free_hint), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Group(title: Int, content: @Composable () -> Unit) = Service(stringResource(title), content)

@Composable
private fun Service(title: String, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Text(
        text = (if (open) "▾ " else "▸ ") + title,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp)
    )
    if (open) content()
}

@Composable
private fun Consent(keys: Keys, id: String, label: Int) {
    var on by remember { mutableStateOf(keys.flag(id)) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(label), modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = { on = it; keys.flag(id, it) })
    }
}

@Composable
private fun KeyField(keys: Keys, id: String, label: Int, secret: Boolean = false, hint: String = "", name: String = "") {
    var value by remember { mutableStateOf(keys.get(id)) }
    OutlinedTextField(
        value = value,
        onValueChange = { value = it; keys.set(id, it) },
        label = { Text(if (name.isEmpty()) stringResource(label) else "$name · " + stringResource(label)) },
        placeholder = { if (hint.isNotEmpty()) Text(hint) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth()
    )
}
