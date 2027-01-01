package com.personal.assistant.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.personal.assistant.R
import com.personal.assistant.net.Keys
import com.personal.assistant.net.Pairing

/** Nothing is saved from a code until the user has seen the address and agreed. */
@Composable
fun PairDialog(pairing: Pairing, keys: Keys, onDone: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onDone(false) },
        title = { Text(stringResource(R.string.pair_title)) },
        text = { Text(stringResource(R.string.pair_text, pairing.url)) },
        confirmButton = {
            TextButton(onClick = { pairing.saveTo(keys); onDone(true) }) { Text(stringResource(R.string.pair_yes)) }
        },
        dismissButton = { TextButton(onClick = { onDone(false) }) { Text(stringResource(R.string.pair_no)) } }
    )
}
