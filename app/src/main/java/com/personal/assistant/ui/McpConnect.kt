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
import com.personal.assistant.net.HttpsTransport
import com.personal.assistant.net.Keys
import com.personal.assistant.net.McpSignIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Canva sign-in button. [changed] makes the fields beside it read the saved values again. */
@Composable
internal fun McpConnect(keys: Keys, changed: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var signed by remember { mutableStateOf(McpSignIn.signedIn(keys)) }
    var message by remember { mutableStateOf("") }
    val needsOnline = stringResource(R.string.mcp_online_first)
    val done = stringResource(R.string.mcp_done)
    val failed = stringResource(R.string.mcp_failed)

    Text(stringResource(R.string.mcp_hint), style = MaterialTheme.typography.bodySmall)
    OutlinedButton(
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            if (signed) {
                McpSignIn.signOut(keys)
                signed = false
                message = ""
                changed()
            } else if (!keys.flag(Keys.ONLINE)) {
                message = needsOnline
            } else {
                busy = true
                message = ""
                val app = context.applicationContext
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            McpSignIn.signIn(keys, HttpsTransport(), McpSignIn.CANVA) { address ->
                                app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    }
                    busy = false
                    signed = McpSignIn.signedIn(keys)
                    message = result.fold({ done }, { "$failed ${it.message.orEmpty()}" })
                    changed()
                }
            }
        }
    ) { Text(stringResource(if (busy) R.string.mcp_waiting else if (signed) R.string.mcp_disconnect else R.string.mcp_connect)) }
    if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
}
