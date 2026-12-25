package com.personal.assistant.ui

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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.personal.assistant.BuildConfig
import com.personal.assistant.R
import com.personal.assistant.net.HttpsTransport
import com.personal.assistant.net.Updates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A button, never automatic. It opens the release page; Anvo installs nothing itself. */
@Composable
fun UpdateCheck() {
    // Builds made outside GitHub Actions do not know their repository.
    if (!Updates.usable(BuildConfig.ANVO_REPO)) return
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Updates.Result?>(null) }

    OutlinedButton(
        onClick = {
            busy = true
            scope.launch {
                result = withContext(Dispatchers.IO) {
                    Updates.check(HttpsTransport(), BuildConfig.ANVO_REPO, BuildConfig.VERSION_NAME)
                }
                busy = false
            }
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth()
    ) { Text(stringResource(if (busy) R.string.update_checking else R.string.update_check)) }
    Text(stringResource(R.string.update_note), style = MaterialTheme.typography.bodySmall)

    when (val r = result) {
        is Updates.Result.Newer -> {
            Text(stringResource(R.string.update_newer, r.release.version), style = MaterialTheme.typography.titleSmall)
            if (r.release.notes.isNotBlank()) Text(r.release.notes, style = MaterialTheme.typography.bodySmall)
            if (BuildConfig.DEBUG_KEY) Text(stringResource(R.string.update_debug), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = { runCatching { uri.openUri(r.release.url) } }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.update_open))
            }
        }
        Updates.Result.Current -> Text(stringResource(R.string.update_current))
        Updates.Result.NoRelease -> Text(stringResource(R.string.update_none))
        Updates.Result.Failed -> Text(stringResource(R.string.update_failed))
        null -> Unit
    }
}
