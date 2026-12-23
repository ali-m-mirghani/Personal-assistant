package com.personal.assistant.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.personal.assistant.R
import com.personal.assistant.data.Conversations
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.local.LocalModels

@Composable
fun SettingsScreen(
    settings: SettingsStore,
    onBack: () -> Unit,
    onLanguageChanged: () -> Unit,
    onOpenAssistantSetup: () -> Unit,
    models: LocalModels,
    onOpenDiagnostics: () -> Unit,
    log: Conversations,
    onRestored: () -> Unit,
    onOpenPersona: () -> Unit
) {
    var name by remember { mutableStateOf(settings.userName) }
    var selfNumber by remember { mutableStateOf(settings.selfNumber) }
    var country by remember { mutableStateOf(settings.countryCode) }
    var language by remember { mutableStateOf(settings.uiLanguage) }
    var speak by remember { mutableStateOf(settings.speakReplies) }
    var modelEnabled by remember { mutableStateOf(settings.modelEnabled) }
    var directCall by remember { mutableStateOf(settings.directCall) }
    var tier by remember { mutableStateOf(settings.memoryTier) }
    var saveHistory by remember { mutableStateOf(settings.saveHistory) }
    val colors = MaterialTheme.colorScheme
    var minds by rememberSaveable { mutableStateOf(false) }

    if (minds) {
        BackHandler { minds = false }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IconSlot(stringResource(R.string.back), { minds = false }) { BackIcon(colors.onBackground) }
            Section(R.string.section_model) {
                ModelSection(settings, models, onOpenDiagnostics)
                SpeechModelSection(settings, models)
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconSlot(stringResource(R.string.back), onBack) { BackIcon(colors.onBackground) }
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif)
            )
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Section(R.string.section_appearance) { AppearanceSection() }
            Section(R.string.section_profile) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; settings.userName = it },
                label = { Text(stringResource(R.string.setting_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = selfNumber,
                onValueChange = { selfNumber = it; settings.selfNumber = it },
                label = { Text(stringResource(R.string.setting_self_number)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = country,
                onValueChange = { country = it; settings.countryCode = it },
                label = { Text(stringResource(R.string.setting_country_code)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )

            }

            Section(R.string.section_general) {
            OutlinedButton(onClick = onOpenAssistantSetup, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.setting_assistant))
            }

            Text(stringResource(R.string.setting_language), style = MaterialTheme.typography.titleSmall)
            OptionRow(language == "system", R.string.lang_system) {
                language = "system"; settings.uiLanguage = "system"; onLanguageChanged()
            }
            OptionRow(language == "en", R.string.lang_en) {
                language = "en"; settings.uiLanguage = "en"; onLanguageChanged()
            }
            OptionRow(language == "ar", R.string.lang_ar) {
                language = "ar"; settings.uiLanguage = "ar"; onLanguageChanged()
            }

            }

            Section(R.string.section_voice) {
            SwitchRow(R.string.setting_speak, speak) { speak = it; settings.speakReplies = it }
            SwitchRow(R.string.setting_direct_call, directCall) { directCall = it; settings.directCall = it }
            }

            Section(R.string.section_online) { OnlineSettings() }

            Section(R.string.section_persona) {
            Text(stringResource(R.string.persona_hint), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onOpenPersona, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.persona_open))
            }
            }

            Section(R.string.section_history) {
            SwitchRow(R.string.setting_save_history, saveHistory) {
                saveHistory = it; settings.saveHistory = it
                if (!it) log.clearAll() // switching it off removes what was kept
            }
            if (saveHistory) {
                OutlinedButton(onClick = { log.clearAll() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.setting_clear_history))
                }
            }
            }

            Section(R.string.section_model) {
            SwitchRow(R.string.setting_model_enabled, modelEnabled) { modelEnabled = it; settings.modelEnabled = it }

            Text(stringResource(R.string.setting_memory_tier), style = MaterialTheme.typography.titleSmall)
            OptionRow(tier == "auto", R.string.tier_auto) { tier = "auto"; settings.memoryTier = "auto" }
            OptionRow(tier == "S", R.string.tier_s) { tier = "S"; settings.memoryTier = "S" }
            OptionRow(tier == "M", R.string.tier_m) { tier = "M"; settings.memoryTier = "M" }
            OptionRow(tier == "L", R.string.tier_l) { tier = "L"; settings.memoryTier = "L" }

            OutlinedButton(onClick = { minds = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.minds_title))
            }
            PrivacySection(settings, onRestored)
            }
        }
    }
}

/** A titled card, so related settings read as one group. */
@Composable
private fun Section(titleRes: Int, content: @Composable ColumnScope.() -> Unit) {
    Text(
        stringResource(titleRes),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.padding(start = 8.dp, top = 8.dp)
    )
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun SwitchRow(labelRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(labelRes), modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun OptionRow(selected: Boolean, labelRes: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(labelRes))
    }
}
