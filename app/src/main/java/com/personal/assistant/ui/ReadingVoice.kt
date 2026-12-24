package com.personal.assistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.voice.SpeechOutput

private val RATES = listOf(0.75f, 1f, 1.25f, 1.5f)

/** Reading speed and voice; a tap on a voice button moves to the next one and reads a sample. */
@Composable
fun ReadingVoice(settings: SettingsStore) {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    val speech = remember { SpeechOutput(context) { ready = true } }
    DisposableEffect(speech) { onDispose { speech.shutdown() } }
    var rate by remember { mutableStateOf(settings.speechRate) }

    Text(stringResource(R.string.setting_speech_rate))
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        RATES.forEach { r ->
            if (r == rate) OutlinedButton(onClick = {}) { Text("${r}×") }
            else TextButton(onClick = { rate = r; settings.speechRate = r }) { Text("${r}×") }
        }
    }
    listOf("ar" to R.string.voice_of_arabic, "en" to R.string.voice_of_english).forEach { (lang, label) ->
        val voices = remember(ready) { speech.voices(lang) }
        var chosen by remember { mutableStateOf(settings.voiceName(lang)) }
        val sample = if (lang == "ar") "هذا مثال على صوت القراءة." else "This is a sample of the reading voice."
        val number = voices.indexOf(chosen) + 1
        OutlinedButton(
            enabled = voices.isNotEmpty(),
            onClick = {
                chosen = voices[number % voices.size]
                settings.setVoiceName(lang, chosen)
                speech.speak(sample, lang)
            }
        ) {
            val which = if (number == 0) stringResource(R.string.voice_default) else "$number / ${voices.size}"
            Text(stringResource(label, which))
        }
    }
}
