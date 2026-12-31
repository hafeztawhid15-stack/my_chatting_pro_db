package com.mychattingpro.features.ai

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Man
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Woman
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.localization.DateTimeFormatters
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GtsacmAiSettingsSheet(
    sessions: List<AiChatSession>,
    activeSessionId: String?,
    selectedLanguage: AiLanguageOption,
    selectedVoiceGender: AiVoiceGender = AiVoiceGender.FEMALE,
    appLanguage: AppLanguage = AppLanguage.BENGALI,
    initialTab: Int = 0,
    onSelectLanguage: (String) -> Unit,
    onSelectVoiceGender: (AiVoiceGender) -> Unit = {},
    onDismiss: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSession: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onRequestClearAll: () -> Unit,
    onSynthesizeSpeech: (suspend (String, AiVoiceGender) -> ByteArray?)? = null
) {
    val context = LocalContext.current
    // 0 = Voice & Language (Male/Female call voice + Auto + 25), 1 = History, 2 = Info
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var currentSelectedCode by remember(selectedLanguage.code) { mutableStateOf(selectedLanguage.code) }
    var currentVoiceGender by remember(selectedVoiceGender) { mutableStateOf(selectedVoiceGender) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    val activeLang = remember(currentSelectedCode) { AiLanguageOption.fromCode(currentSelectedCode) }

    val latestSynthesizeSpeech by rememberUpdatedState(onSynthesizeSpeech)
    val previewSpeechHelper = remember(context) {
        GtsacmAiSpeechHelper(
            context = context,
            neuralTtsFetcher = { text, gender -> latestSynthesizeSpeech?.invoke(text, gender) }
        ) {
            isPreviewPlaying = false
        }
    }

    DisposableEffect(previewSpeechHelper) {
        onDispose { previewSpeechHelper.release() }
    }

    var historyQuery by remember { mutableStateOf("") }
    var languageQuery by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<AiChatSession?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<AiChatSession?>(null) }

    fun chooseVoiceGender(gender: AiVoiceGender) {
        currentVoiceGender = gender
        onSelectVoiceGender(gender)
        previewSpeechHelper.stop()
        isPreviewPlaying = false
        val label = context.getString(
            if (gender == AiVoiceGender.MALE) R.string.gtsacm_ai_voice_male
            else R.string.gtsacm_ai_voice_female
        )
        Toast.makeText(
            context,
            context.getString(R.string.gtsacm_ai_voice_changed_toast, label),
            Toast.LENGTH_SHORT
        ).show()
    }

    fun toggleVoicePreview() {
        if (isPreviewPlaying) {
            previewSpeechHelper.stop()
            isPreviewPlaying = false
            return
        }
        val sampleText = if (!activeLang.isAuto && activeLang.callGreeting.isNotBlank()) {
            activeLang.callGreeting
        } else {
            context.getString(R.string.gtsacm_ai_voice_preview_sample)
        }
        isPreviewPlaying = true
        previewSpeechHelper.speak(
            text = sampleText,
            style = AiVoiceStyle.VIDEO_CALL,
            preferredLocale = activeLang.toLocaleOrNull(),
            gender = currentVoiceGender
        )
    }

    fun chooseLanguage(option: AiLanguageOption) {
        currentSelectedCode = option.code
        onSelectLanguage(option.code)
        val label = if (option.isAuto) {
            "${option.flagEmoji} ${context.getString(R.string.gtsacm_ai_lang_auto_title)}"
        } else {
            "${option.flagEmoji} ${option.nativeName}"
        }
        Toast.makeText(
            context,
            context.getString(R.string.gtsacm_ai_lang_changed_toast, label),
            Toast.LENGTH_SHORT
        ).show()
    }

    val filteredSessions = remember(sessions, historyQuery) {
        val q = historyQuery.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) {
            sessions
        } else {
            sessions.filter { session ->
                session.title.lowercase(Locale.ROOT).contains(q) ||
                    session.messages.any { it.text.lowercase(Locale.ROOT).contains(q) }
            }
        }
    }

    val filteredLanguages = remember(languageQuery) {
        val q = languageQuery.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) {
            AiLanguageOption.LANGUAGES
        } else {
            AiLanguageOption.LANGUAGES.filter { option ->
                option.nativeName.lowercase(Locale.ROOT).contains(q) ||
                    option.englishName.lowercase(Locale.ROOT).contains(q) ||
                    option.countryName.lowercase(Locale.ROOT).contains(q) ||
                    option.code.lowercase(Locale.ROOT).contains(q)
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.gtsacm_ai_rename_chat)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { if (it.length <= 60) renameText = it },
                    label = { Text(stringResource(R.string.gtsacm_ai_rename_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gtsacm_ai_settings_rename_input")
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        onRenameSession(target.id, renameText)
                        renameTarget = null
                    },
                    modifier = Modifier.testTag("gtsacm_ai_settings_rename_confirm")
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.gtsacm_ai_delete_chat_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.gtsacm_ai_delete_chat_desc,
                        target.title.ifBlank { stringResource(R.string.gtsacm_ai_new_chat) }
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSession(target.id)
                        deleteTarget = null
                    },
                    modifier = Modifier.testTag("gtsacm_ai_settings_delete_confirm")
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .testTag("gtsacm_ai_settings_sheet"),
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("gtsacm_ai_settings_close")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = stringResource(R.string.gtsacm_ai_settings_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val voiceLabel = stringResource(
                                if (currentVoiceGender == AiVoiceGender.MALE) R.string.gtsacm_ai_voice_male
                                else R.string.gtsacm_ai_voice_female
                            )
                            Text(
                                text = if (activeLang.isAuto) {
                                    "${activeLang.flagEmoji} ${stringResource(R.string.gtsacm_ai_lang_auto_title)} • $voiceLabel"
                                } else {
                                    "${activeLang.flagEmoji} ${activeLang.nativeName} • $voiceLabel"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Section switcher chips — Language FIRST so all 25 languages are immediately visible!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.gtsacm_ai_settings_tab_language),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("gtsacm_ai_settings_tab_language")
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (sessions.isNotEmpty()) {
                                    "${stringResource(R.string.gtsacm_ai_settings_tab_history)} (${sessions.size})"
                                } else {
                                    stringResource(R.string.gtsacm_ai_settings_tab_history)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("gtsacm_ai_settings_tab_history")
                    )
                    FilterChip(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.gtsacm_ai_settings_tab_info),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("gtsacm_ai_settings_tab_info")
                    )
                }

                HorizontalDivider()

                when (selectedTab) {
                    0 -> {
                        // CALL VOICE (Male / Female) + LANGUAGE SELECTOR (Auto + 25)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            AiCallVoiceSelectorCard(
                                selectedGender = currentVoiceGender,
                                isPreviewPlaying = isPreviewPlaying,
                                onSelectGender = ::chooseVoiceGender,
                                onTogglePreview = ::toggleVoicePreview
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            val isAutoSelected = activeLang.isAuto
                            Surface(
                                onClick = { chooseLanguage(AiLanguageOption.AUTO) },
                                color = if (isAutoSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = if (isAutoSelected) {
                                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                } else {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gtsacm_ai_lang_auto")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = if (isAutoSelected) {
                                            MaterialTheme.colorScheme.surface
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = AiLanguageOption.AUTO.flagEmoji,
                                                fontSize = 22.sp
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.gtsacm_ai_lang_auto_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = stringResource(R.string.gtsacm_ai_lang_auto_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = if (isAutoSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (isAutoSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            OutlinedTextField(
                                value = languageQuery,
                                onValueChange = { languageQuery = it },
                                placeholder = { Text(stringResource(R.string.gtsacm_ai_lang_search_hint)) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (languageQuery.isNotBlank()) {
                                        IconButton(onClick = { languageQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gtsacm_ai_lang_search")
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = stringResource(R.string.gtsacm_ai_lang_list_header),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )

                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(top = 6.dp, bottom = 18.dp)
                            ) {
                                items(filteredLanguages, key = { it.code }) { option ->
                                    val isSelected = activeLang.code == option.code
                                    Surface(
                                        onClick = { chooseLanguage(option) },
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                        border = if (isSelected) {
                                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                        } else {
                                            BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                        },
                                        shape = RoundedCornerShape(15.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("gtsacm_ai_lang_${option.code}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.surface
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                                },
                                                shape = CircleShape,
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = option.flagEmoji,
                                                        fontSize = 23.sp
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = option.nativeName,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${option.englishName} • ${option.countryName}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Icon(
                                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                contentDescription = null,
                                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        // ALL CONVERSATIONS & CALL HISTORY
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        onNewChat()
                                        onDismiss()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("gtsacm_ai_settings_new_chat")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AddComment,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.gtsacm_ai_new_chat))
                                }
                                if (sessions.isNotEmpty()) {
                                    TextButton(
                                        onClick = {
                                            onDismiss()
                                            onRequestClearAll()
                                        },
                                        modifier = Modifier.testTag("gtsacm_ai_settings_clear_all")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteSweep,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.gtsacm_ai_clear_all_short),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }

                            if (sessions.size >= 2 || historyQuery.isNotBlank()) {
                                OutlinedTextField(
                                    value = historyQuery,
                                    onValueChange = { historyQuery = it },
                                    placeholder = { Text(stringResource(R.string.gtsacm_ai_history_search_hint)) },
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                    trailingIcon = {
                                        if (historyQuery.isNotBlank()) {
                                            IconButton(onClick = { historyQuery = "" }) {
                                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                        .testTag("gtsacm_ai_settings_history_search")
                                )
                            }

                            if (filteredSessions.isEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 24.dp, vertical = 38.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = stringResource(R.string.gtsacm_ai_history_empty),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(filteredSessions, key = { it.id }) { session ->
                                        val isActive = session.id == activeSessionId
                                        val lastMsgText = session.messages.lastOrNull()?.text?.trim().orEmpty()
                                        val timeText = remember(session.updatedAtMs, appLanguage) {
                                            DateTimeFormatters.formatExactDateTime(session.updatedAtMs, appLanguage)
                                        }

                                        Surface(
                                            onClick = {
                                                onOpenSession(session.id)
                                                onDismiss()
                                            },
                                            color = if (isActive) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerLow
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("gtsacm_ai_settings_session_${session.id}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Surface(
                                                    color = if (session.isCallSession) {
                                                        MaterialTheme.colorScheme.tertiaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.secondaryContainer
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.size(38.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = when {
                                                            session.isVideoCall -> Icons.Rounded.Videocam
                                                            session.isCallSession -> Icons.Rounded.Call
                                                            else -> Icons.Rounded.ChatBubbleOutline
                                                        },
                                                        contentDescription = null,
                                                        tint = if (session.isCallSession) {
                                                            MaterialTheme.colorScheme.onTertiaryContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onSecondaryContainer
                                                        },
                                                        modifier = Modifier
                                                            .padding(9.dp)
                                                            .size(20.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        if (isActive) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.CheckCircle,
                                                                contentDescription = stringResource(R.string.gtsacm_ai_active_badge),
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(15.dp)
                                                            )
                                                        }
                                                        Text(
                                                            text = session.title.ifBlank { stringResource(R.string.gtsacm_ai_new_chat) },
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    if (lastMsgText.isNotBlank()) {
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        Text(
                                                            text = lastMsgText,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(3.dp))
                                                    val typeTag = stringResource(
                                                        when {
                                                            session.isVideoCall -> R.string.gtsacm_ai_video_call_title
                                                            session.isCallSession -> R.string.gtsacm_ai_audio_call_title
                                                            else -> R.string.gtsacm_ai_session_chat_badge
                                                        }
                                                    )
                                                    Text(
                                                        text = "$typeTag • ${stringResource(R.string.gtsacm_ai_history_count, session.messages.size)} • $timeText",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        renameTarget = session
                                                        renameText = session.title
                                                    }
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Edit,
                                                        contentDescription = stringResource(R.string.gtsacm_ai_rename_chat),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(onClick = { deleteTarget = session }) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.DeleteOutline,
                                                        contentDescription = stringResource(R.string.gtsacm_ai_delete_chat_title),
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        // AI OVERVIEW / INFO
                        val totalMessages = remember(sessions) { sessions.sumOf { it.messages.size } }
                        val callCount = remember(sessions) { sessions.count { it.isCallSession } }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.RecordVoiceOver,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Column {
                                        Text(
                                            text = stringResource(R.string.gtsacm_ai_voice_only_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = stringResource(R.string.gtsacm_ai_voice_only_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.gtsacm_ai_settings_stats_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.gtsacm_ai_settings_stats_body,
                                            sessions.size,
                                            callCount,
                                            totalMessages
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.gtsacm_ai_name),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = stringResource(R.string.gtsacm_ai_creator_credit),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiCallVoiceSelectorCard(
    selectedGender: AiVoiceGender,
    isPreviewPlaying: Boolean,
    onSelectGender: (AiVoiceGender) -> Unit,
    onTogglePreview: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gtsacm_ai_voice_selector_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    shape = CircleShape,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.RecordVoiceOver,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.gtsacm_ai_voice_section_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.gtsacm_ai_voice_section_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onTogglePreview,
                    modifier = Modifier.testTag("gtsacm_ai_voice_preview")
                ) {
                    Icon(
                        imageVector = if (isPreviewPlaying) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                        contentDescription = stringResource(R.string.gtsacm_ai_voice_preview_cd),
                        tint = if (isPreviewPlaying) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VoiceGenderOptionCard(
                    label = stringResource(R.string.gtsacm_ai_voice_male),
                    icon = Icons.Rounded.Man,
                    selected = selectedGender == AiVoiceGender.MALE,
                    onClick = { onSelectGender(AiVoiceGender.MALE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gtsacm_ai_voice_male")
                )
                VoiceGenderOptionCard(
                    label = stringResource(R.string.gtsacm_ai_voice_female),
                    icon = Icons.Rounded.Woman,
                    selected = selectedGender == AiVoiceGender.FEMALE,
                    onClick = { onSelectGender(AiVoiceGender.FEMALE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gtsacm_ai_voice_female")
                )
            }
        }
    }
}

@Composable
private fun VoiceGenderOptionCard(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (selected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

