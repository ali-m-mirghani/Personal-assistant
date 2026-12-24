package com.personal.assistant.ui

import com.personal.assistant.features.Usage
import kotlin.math.roundToInt
import androidx.compose.material3.Slider
import com.personal.assistant.net.AndroidKeys
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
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
import com.personal.assistant.ai.Profile
import com.personal.assistant.ai.WritingStyle
import com.personal.assistant.data.ChatLimit
import com.personal.assistant.data.Conversations
import com.personal.assistant.data.SettingsStore
import com.personal.assistant.features.SettingsSearch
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
    var nickname by remember { mutableStateOf(settings.nickname) }
    var job by remember { mutableStateOf(settings.job) }
    var instructions by remember { mutableStateOf(settings.replyInstructions) }
    var style by remember { mutableStateOf(WritingStyle.of(settings.writingStyle)) }
    var voiceConfirm by remember { mutableStateOf(settings.voiceConfirm) }
    var voiceWhenLocked by remember { mutableStateOf(settings.voiceWhenLocked) }
    var holdToTalk by remember { mutableStateOf(settings.holdToTalk) }
    var bargeIn by remember { mutableStateOf(settings.bargeIn) }
    var continuousVoice by remember { mutableStateOf(settings.continuousVoice) }
    var quiet by remember { mutableStateOf(settings.quietHours) }
    var quietFrom by remember { mutableStateOf(settings.quietFrom) }
    var quietTo by remember { mutableStateOf(settings.quietTo) }
    var breakReminder by remember { mutableStateOf(settings.breakReminder) }
    var breakMinutes by remember { mutableStateOf(settings.breakMinutes) }
    var learnButtons by remember { mutableStateOf(settings.learnButtons) }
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
    var page by rememberSaveable { mutableStateOf("") }
    var haptics by remember { mutableStateOf(settings.haptics) }
    // Which destructive question is open: "", "off" (stop saving) or "clear".
    var ask by remember { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var savedCount by remember { mutableStateOf(log.totalCount()) }
    var activeCount by remember { mutableStateOf(log.activeCount()) }
    var chatLimit by remember { mutableStateOf(log.limit) }
    // A limit below what is saved, waiting for a yes.
    var lowerTo by remember { mutableStateOf(0) }
    val context = LocalContext.current
    val keysUnencrypted = remember { AndroidKeys.get(context); AndroidKeys.unencrypted }

    // Titles in both languages, so either one finds a section whatever the interface language is.
    val titles = remember(context) {
        val both = listOf("ar", "en").map { LocaleContext.forLanguage(context, it) }
        SECTION_TITLES.mapValues { (_, ids) -> both.flatMap { c -> ids.map { c.getString(it) } } }
    }
    fun shown(section: String) = SettingsSearch.matches(query, titles.getValue(section))

    fun setSaving(on: Boolean) {
        saveHistory = on
        settings.saveHistory = on
    }

    fun deleteHistory() {
        log.clearAll()
        java.io.File(context.cacheDir, "export").deleteRecursively()
        savedCount = 0
        activeCount = 0
        onRestored()
    }

    fun setLimit(value: Int) {
        log.limit = value
        chatLimit = value
    }

    if (lowerTo != 0) {
        AlertDialog(
            onDismissRequest = { lowerTo = 0 },
            title = { Text(stringResource(R.string.chats_lower_title)) },
            text = { Text(stringResource(R.string.chats_lower_body, activeCount, lowerTo)) },
            confirmButton = {
                TextButton(onClick = { setLimit(lowerTo); lowerTo = 0 }) { Text(stringResource(R.string.drawer_save)) }
            },
            dismissButton = { TextButton(onClick = { lowerTo = 0 }) { Text(stringResource(R.string.card_cancel)) } }
        )
    }

    if (page.isNotEmpty()) {
        BackHandler { page = "" }
        when (page) {
            "about" -> AboutScreen { page = "" }
            "check" -> SelfCheckScreen(settings, models) { page = "" }
            else -> PermissionsScreen { page = "" }
        }
        return
    }

    if (ask.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { ask = "" },
            title = { Text(stringResource(if (ask == "off") R.string.history_off_title else R.string.history_clear_title)) },
            text = { Text(stringResource(if (ask == "off") R.string.history_off_body else R.string.history_clear_body, savedCount)) },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (ask == "off") {
                        TextButton(onClick = { ask = ""; setSaving(false) }) { Text(stringResource(R.string.history_keep)) }
                    }
                    TextButton(onClick = {
                        if (ask == "off") setSaving(false)
                        ask = ""
                        deleteHistory()
                    }) { Text(stringResource(R.string.history_delete), color = colors.error) }
                    TextButton(onClick = { ask = "" }) { Text(stringResource(R.string.card_cancel)) }
                }
            }
        )
    }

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
            if (!settings.encrypted || keysUnencrypted) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.warning_unencrypted),
                        color = colors.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.settings_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (titles.keys.none { shown(it) }) Text(stringResource(R.string.settings_search_none))
            if (shown("appearance")) Section(R.string.section_appearance) { AppearanceSection() }
            if (shown("profile")) Section(R.string.section_profile) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; settings.userName = it },
                label = { Text(stringResource(R.string.setting_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = nickname,
                onValueChange = { nickname = it.take(Profile.MAX_NAME); settings.nickname = nickname },
                label = { Text(stringResource(R.string.setting_nickname)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = job,
                onValueChange = { job = it.take(Profile.MAX_JOB); settings.job = job },
                label = { Text(stringResource(R.string.setting_job)) },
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

            if (shown("reply")) Section(R.string.section_reply_style) {
            Text(stringResource(R.string.reply_style_hint), style = MaterialTheme.typography.bodySmall)
            WritingStyle.entries.forEach { option ->
                OptionRow(style == option, styleLabel(option)) { style = option; settings.writingStyle = option.id }
            }
            OutlinedTextField(
                value = instructions,
                onValueChange = { instructions = it.take(Profile.MAX_INSTRUCTIONS); settings.replyInstructions = instructions },
                label = { Text(stringResource(R.string.setting_instructions)) },
                supportingText = { Text("${instructions.length}/${Profile.MAX_INSTRUCTIONS}") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            }

            if (shown("general")) Section(R.string.section_general) {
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

            if (shown("voice")) Section(R.string.section_voice) {
            SwitchRow(R.string.setting_speak, speak) { speak = it; settings.speakReplies = it }
            SwitchRow(R.string.setting_direct_call, directCall) { directCall = it; settings.directCall = it }
            SwitchRow(R.string.setting_hold_to_talk, holdToTalk) { holdToTalk = it; settings.holdToTalk = it }
            SwitchRow(R.string.setting_continuous_voice, continuousVoice) { continuousVoice = it; settings.continuousVoice = it }
            SwitchRow(R.string.setting_barge_in, bargeIn) { bargeIn = it; settings.bargeIn = it }
            SwitchRow(R.string.setting_voice_confirm, voiceConfirm) { voiceConfirm = it; settings.voiceConfirm = it }
            if (voiceConfirm) {
                Text(stringResource(R.string.voice_confirm_hint), style = MaterialTheme.typography.bodySmall)
                SwitchRow(R.string.setting_voice_locked, voiceWhenLocked) { voiceWhenLocked = it; settings.voiceWhenLocked = it }
            }
            ReadingVoice(settings)
            SwitchRow(R.string.setting_haptics, haptics) { haptics = it; settings.haptics = it }
            }

            if (shown("comfort")) Section(R.string.section_comfort) {
            SwitchRow(R.string.setting_learn_buttons, learnButtons) {
                learnButtons = it
                settings.learnButtons = it
                if (!it) Usage(context.filesDir).clear()
            }
            SwitchRow(R.string.setting_quiet, quiet) { quiet = it; settings.quietHours = it }
            if (quiet) {
                Text(stringResource(R.string.quiet_hint), style = MaterialTheme.typography.bodySmall)
                NumberRow(R.string.quiet_from, quietFrom, 0, 23) { quietFrom = it; settings.quietFrom = it }
                NumberRow(R.string.quiet_to, quietTo, 0, 23) { quietTo = it; settings.quietTo = it }
            }
            SwitchRow(R.string.setting_break, breakReminder) { breakReminder = it; settings.breakReminder = it }
            if (breakReminder) {
                NumberRow(R.string.break_minutes, breakMinutes, 10, 90) { breakMinutes = it; settings.breakMinutes = it }
            }
            }

            if (shown("occasions")) Section(R.string.section_occasions) { OccasionsSettings(settings) }

            if (shown("notifications")) Section(R.string.section_notifications) { NotificationsSettings(settings) }

            if (shown("online")) Section(R.string.section_online) { OnlineSettings() }

            if (shown("persona")) Section(R.string.section_persona) {
            Text(stringResource(R.string.persona_hint), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onOpenPersona, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.persona_open))
            }
            }

            if (shown("files")) Section(R.string.section_files) { FileAccessSettings() }

            if (shown("skills")) Section(R.string.section_skills) { SkillsSettings() }

            if (shown("history")) Section(R.string.section_history) {
            SwitchRow(R.string.setting_save_history, saveHistory) { on ->
                savedCount = log.totalCount()
                if (!on && savedCount > 0) ask = "off" else setSaving(on)
            }
            if (savedCount > 0) {
                OutlinedButton(onClick = { savedCount = log.totalCount(); ask = "clear" }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.setting_clear_history))
                }
            }
            Text(stringResource(R.string.setting_chat_limit), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.chats_count, activeCount, chatLimit), style = MaterialTheme.typography.bodySmall)
            ChatLimit.OPTIONS.forEach { option ->
                OptionRow(chatLimit == option, option.toString()) {
                    if (option < chatLimit && activeCount > option) lowerTo = option else setLimit(option)
                }
            }
            Text(stringResource(R.string.chat_limit_hint), style = MaterialTheme.typography.bodySmall)
            }

            if (shown("privacy")) Section(R.string.section_privacy) { PrivacySection(settings, onRestored) }

            if (shown("model")) Section(R.string.section_model) {
            SwitchRow(R.string.setting_model_enabled, modelEnabled) { modelEnabled = it; settings.modelEnabled = it }

            Text(stringResource(R.string.setting_memory_tier), style = MaterialTheme.typography.titleSmall)
            OptionRow(tier == "auto", R.string.tier_auto) { tier = "auto"; settings.memoryTier = "auto" }
            OptionRow(tier == "S", R.string.tier_s) { tier = "S"; settings.memoryTier = "S" }
            OptionRow(tier == "M", R.string.tier_m) { tier = "M"; settings.memoryTier = "M" }
            OptionRow(tier == "L", R.string.tier_l) { tier = "L"; settings.memoryTier = "L" }

            OutlinedButton(onClick = { minds = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.minds_title))
            }
            }

            if (shown("check")) OutlinedButton(onClick = { page = "check" }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.check_title))
            }
            if (shown("permissions")) OutlinedButton(onClick = { page = "permissions" }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.permissions_title))
            }
            if (shown("about")) OutlinedButton(onClick = { page = "about" }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.about_title))
            }
        }
    }
}

/** What the search box looks through: each section's title and the titles of its settings. */
private val SECTION_TITLES: Map<String, List<Int>> = mapOf(
    "appearance" to listOf(
        R.string.section_appearance, R.string.search_words_appearance, R.string.color_mode, R.string.font_style, R.string.response_font,
        R.string.font_latin, R.string.font_arabic, R.string.look_advanced, R.string.look_accent,
        R.string.look_background, R.string.look_bubble, R.string.look_text_size, R.string.look_line_spacing,
        R.string.look_corner, R.string.look_spacing, R.string.look_user_bubble, R.string.look_reset
    ),
    "profile" to listOf(
        R.string.section_profile, R.string.setting_name, R.string.setting_nickname, R.string.setting_job,
        R.string.setting_self_number, R.string.setting_country_code
    ),
    "reply" to listOf(R.string.section_reply_style, R.string.setting_instructions),
    "skills" to listOf(R.string.section_skills),
    "general" to listOf(R.string.section_general, R.string.setting_assistant, R.string.setting_language),
    "voice" to listOf(
        R.string.section_voice, R.string.setting_speak, R.string.setting_direct_call, R.string.setting_hold_to_talk, R.string.setting_continuous_voice, R.string.setting_barge_in,
        R.string.setting_voice_confirm, R.string.setting_speech_rate, R.string.setting_haptics
    ),
    "comfort" to listOf(
        R.string.section_comfort, R.string.setting_learn_buttons, R.string.setting_quiet, R.string.setting_break
    ),
    "occasions" to listOf(R.string.section_occasions, R.string.setting_birthdays, R.string.setting_adhan),
    "notifications" to listOf(
        R.string.section_notifications, R.string.setting_exact_reminders, R.string.setting_morning_digest,
        R.string.setting_weekly_digest, R.string.setting_monthly_digest, R.string.battery_open,
        R.string.channel_summaries, R.string.channel_tasks, R.string.channel_watches,
        R.string.channel_watches_quiet, R.string.channel_download, R.string.channel_adhan, R.string.channel_birthdays,
        R.string.channel_done, R.string.setting_notify_done
    ),
    "online" to listOf(
        R.string.section_online, R.string.setting_online, R.string.setting_search_key, R.string.setting_cloud,
        R.string.setting_cloud_key, R.string.setting_token, R.string.setting_server
    ),
    "persona" to listOf(R.string.section_persona, R.string.persona_open),
    "files" to listOf(R.string.section_files, R.string.files_folders, R.string.files_access_all, R.string.files_stop),
    "history" to listOf(
        R.string.section_history, R.string.setting_save_history, R.string.setting_clear_history, R.string.setting_chat_limit
    ),
    "privacy" to listOf(
        R.string.section_privacy, R.string.search_words_privacy, R.string.lock_section, R.string.lock_app, R.string.lock_memory,
        R.string.backup_section, R.string.backup_export, R.string.backup_import, R.string.erase_title
    ),
    "model" to listOf(
        R.string.section_model, R.string.setting_model_enabled, R.string.setting_memory_tier, R.string.minds_title,
        R.string.model_section, R.string.speech_section, R.string.model_mobile_data, R.string.model_diagnostics
    ),
    "check" to listOf(R.string.check_title),
    "permissions" to listOf(R.string.permissions_title),
    "about" to listOf(R.string.about_title)
)

private fun styleLabel(style: WritingStyle): Int = when (style) {
    WritingStyle.DEFAULT -> R.string.style_default
    WritingStyle.BRIEF -> R.string.style_brief
    WritingStyle.FRIENDLY -> R.string.style_friendly
    WritingStyle.FORMAL -> R.string.style_formal
    WritingStyle.SIMPLE -> R.string.style_simple
}

@Composable
private fun NumberRow(labelRes: Int, value: Int, from: Int, to: Int, onChange: (Int) -> Unit) {
    Text(stringResource(labelRes, value))
    Slider(value = value.toFloat(), onValueChange = { onChange(it.roundToInt()) }, valueRange = from.toFloat()..to.toFloat())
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
internal fun SwitchRow(labelRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    SwitchRow(stringResource(labelRes), checked, onChange)
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun OptionRow(selected: Boolean, labelRes: Int, onClick: () -> Unit) {
    OptionRow(selected, stringResource(labelRes), onClick)
}

@Composable
private fun OptionRow(selected: Boolean, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}
