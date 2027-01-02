package com.personal.assistant.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.personal.assistant.R
import com.personal.assistant.net.Connectors
import com.personal.assistant.net.HttpsTransport
import com.personal.assistant.net.Keys
import com.personal.assistant.net.McpSignIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sign in, choose and sign out of the named services. [changed] makes the fields beside it read again. */
@Composable
internal fun McpConnect(keys: Keys, changed: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf("") }
    // Counted up so that the rows read the saved state again.
    var version by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf("") }
    val needsOnline = stringResource(R.string.mcp_online_first)
    val done = stringResource(R.string.mcp_done)
    val failed = stringResource(R.string.mcp_failed)

    Text(stringResource(R.string.mcp_hint), style = MaterialTheme.typography.bodySmall)
    if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
    val active = version.let { keys.get(Keys.MCP_URL).trim() }
    Connectors.all.forEach { service ->
        val signed = version.let { McpSignIn.signedIn(keys, service.url) }
        val inUse = signed && active == service.url
        Text(
            service.name + if (inUse) " · " + stringResource(R.string.mcp_in_use) else "",
            style = MaterialTheme.typography.titleSmall,
        )
        if (signed && !inUse) OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                McpSignIn.use(keys, service.url)
                version++
                changed()
            }
        ) { Text(stringResource(R.string.mcp_use)) }
        OutlinedButton(
            enabled = busy.isEmpty(),
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (signed) {
                    McpSignIn.signOut(keys, service.url)
                    message = ""
                    version++
                    changed()
                } else if (!keys.flag(Keys.ONLINE)) {
                    message = needsOnline
                } else {
                    busy = service.url
                    message = ""
                    val app = context.applicationContext
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                McpSignIn.signIn(keys, HttpsTransport(), service.url) { address ->
                                    app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            }
                        }
                        busy = ""
                        message = result.fold({ "${service.name}: $done" }, { "${service.name}: $failed ${it.message.orEmpty()}" })
                        version++
                        changed()
                    }
                }
            }
        ) { Text(stringResource(if (busy == service.url) R.string.mcp_waiting else if (signed) R.string.mcp_sign_out else R.string.mcp_sign_in)) }
    }
}
