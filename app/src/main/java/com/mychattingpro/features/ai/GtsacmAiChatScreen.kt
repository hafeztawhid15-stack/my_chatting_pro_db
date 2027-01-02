package com.mychattingpro.features.ai

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.localization.DateTimeFormatters
import com.mychattingpro.core.theme.ReadTickCyan
import com.mychattingpro.features.media.VoiceRecorderManager
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GtsacmAiChatScreen(
    viewModel: GtsacmAiViewModel,
    onBack: () -> Unit,
    onStartAudioCall: () -> Unit,
    onStartVideoCall: () -> Unit
) {
    val context = LocalContext.current
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
    val activeSessionTitle by viewModel.activeSessionTitle.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val stagedMedia by viewModel.stagedMedia.collectAsStateWithLifecycle()
    val isSending by viewModel.isSending.collectAsStateWithLifecycle()
    val thinkingStatus by viewModel.thinkingStatus.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val selectedAiLanguage by viewModel.selectedAiLanguage.collectAsStateWithLifecycle()
    val selectedVoiceGender by viewModel.selectedVoiceGender.collectAsStateWithLifecycle()
    val selectedModel by viewModel.selectedModel.collectAsStateWithLifecycle()
    val isPhoneOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val videoProgressSeconds by viewModel.videoProgressSeconds.collectAsStateWithLifecycle()
    val activeEditProject by viewModel.activeEditProject.collectAsStateWithLifecycle()
    val quotaStatus by viewModel.quotaStatus.collectAsStateWithLifecycle()
    val appLanguage = viewModel.appLanguage()

    var inputText by rememberSaveable { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showClearCurrentDialog by remember { mutableStateOf(false) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var speakingMessageId by remember { mutableStateOf<String?>(null) }
    var activeWorkspace by remember { mutableStateOf<AiWorkspaceRequest?>(null) }

    val latestProject = remember(messages) {
        messages.asReversed().firstNotNullOfOrNull { msg ->
            if (msg.isUser) null
            else (msg.projectBundle ?: GtsacmAiProjectHelper.extractProjectFromReply(msg.text).second)
                ?.let { GtsacmAiProjectHelper.ensureMultiFileBundle(it) }
        }
    }
    val isBengaliUi = appLanguage == AppLanguage.BENGALI

    val speechHelper = remember(context) {
        GtsacmAiSpeechHelper(
            context = context,
            neuralTtsFetcher = viewModel::synthesizeAiSpeech
        ) { finishedId ->
            if (speakingMessageId == finishedId) {
                speakingMessageId = null
            }
        }
    }

    val voiceRecorder = remember(context) {
        VoiceRecorderManager(context.applicationContext)
    }
    val voiceState by voiceRecorder.state.collectAsStateWithLifecycle()

    DisposableEffect(speechHelper, voiceRecorder) {
        onDispose {
            speechHelper.release()
            voiceRecorder.release()
        }
    }

    LaunchedEffect(voiceState.error) {
        val err = voiceState.error ?: return@LaunchedEffect
        val displayMsg = if (err.contains("too short", ignoreCase = true)) {
            context.getString(R.string.gtsacm_ai_voice_recording_short)
        } else {
            err
        }
        Toast.makeText(context, displayMsg, Toast.LENGTH_SHORT).show()
        voiceRecorder.clearError()
    }

    BackHandler {
        speechHelper.stop()
        voiceRecorder.stopPlayback()
        onBack()
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri)
            viewModel.stageMedia(uri, mime)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            speechHelper.stop()
            speakingMessageId = null
            voiceRecorder.startRecording()
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.perm_mic_rationale),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun startVoiceNoteCapture() {
        if (isSending) return
        speechHelper.stop()
        speakingMessageId = null
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            voiceRecorder.startRecording()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun sendRecordedVoiceNote() {
        if (isSending) return
        val result = voiceRecorder.stopRecording()
        if (result == null) {
            return
        }
        val (file, durationMs) = result
        voiceRecorder.clearRecordedStateWithoutDeleting()
        viewModel.sendVoiceNote(file, durationMs)
    }

    var pendingLocationMessage by remember { mutableStateOf<String?>(null) }
    var askedLocationThisSession by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val queued = pendingLocationMessage
        pendingLocationMessage = null
        if (!queued.isNullOrBlank()) {
            viewModel.sendChatMessage(queued)
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, isSending) {
        val targetIndex = messages.size + if (isSending) 1 else 0
        if (targetIndex > 0) {
            listState.animateScrollToItem(targetIndex - 1)
        }
    }

    activeWorkspace?.let { req ->
        AiProjectWorkspaceDialog(
            bundle = req.bundle,
            initialTab = req.initialTab,
            initialFileIndex = req.initialFileIndex,
            isBengali = isBengaliUi,
            onDismiss = { activeWorkspace = null }
        )
    }

    if (showSettingsSheet) {
        GtsacmAiSettingsSheet(
            sessions = sessions,
            activeSessionId = activeSessionId,
            selectedLanguage = selectedAiLanguage,
            selectedVoiceGender = selectedVoiceGender,
            appLanguage = appLanguage,
            initialTab = 0,
            onSelectLanguage = { code ->
                viewModel.setAiLanguage(code)
            },
            onSelectVoiceGender = { gender ->
                viewModel.setAiVoiceGender(gender)
            },
            onSynthesizeSpeech = viewModel::synthesizeAiSpeech,
            onDismiss = { showSettingsSheet = false },
            onNewChat = {
                speechHelper.stop()
                speakingMessageId = null
                inputText = ""
                viewModel.startNewChat()
                Toast.makeText(
                    context,
                    context.getString(R.string.gtsacm_ai_new_chat_started),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onOpenSession = { id ->
                speechHelper.stop()
                speakingMessageId = null
                inputText = ""
                viewModel.openSession(id)
            },
            onRenameSession = viewModel::renameSession,
            onDeleteSession = { id ->
                speechHelper.stop()
                speakingMessageId = null
                viewModel.deleteSession(id)
            },
            onRequestClearAll = { showClearAllDialog = true }
        )
    }

    if (showHistorySheet) {
        GtsacmAiHistorySheet(
            sessions = sessions,
            activeSessionId = activeSessionId,
            appLanguage = appLanguage,
            onDismiss = { showHistorySheet = false },
            onNewChat = {
                speechHelper.stop()
                speakingMessageId = null
                inputText = ""
                viewModel.startNewChat()
                Toast.makeText(
                    context,
                    context.getString(R.string.gtsacm_ai_new_chat_started),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onOpenSession = { id ->
                speechHelper.stop()
                speakingMessageId = null
                inputText = ""
                viewModel.openSession(id)
            },
            onRenameSession = viewModel::renameSession,
            onDeleteSession = { id ->
                speechHelper.stop()
                speakingMessageId = null
                viewModel.deleteSession(id)
            },
            onRequestClearAll = { showClearAllDialog = true }
        )
    }

    if (showClearCurrentDialog) {
        AlertDialog(
            onDismissRequest = { showClearCurrentDialog = false },
            title = { Text(stringResource(R.string.gtsacm_ai_clear_current_title)) },
            text = { Text(stringResource(R.string.gtsacm_ai_clear_current_desc)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearCurrentDialog = false
                        speechHelper.stop()
                        speakingMessageId = null
                        inputText = ""
                        viewModel.clearCurrentChat()
                    },
                    modifier = Modifier.testTag("gtsacm_ai_confirm_clear_current")
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCurrentDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            title = { Text(stringResource(R.string.gtsacm_ai_clear_all_title)) },
            text = { Text(stringResource(R.string.gtsacm_ai_clear_all_desc)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearAllDialog = false
                        speechHelper.stop()
                        speakingMessageId = null
                        inputText = ""
                        viewModel.clearAllHistory()
                        Toast.makeText(
                            context,
                            context.getString(R.string.gtsacm_ai_history_cleared),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.testTag("gtsacm_ai_confirm_clear_all")
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            speechHelper.stop()
                            onBack()
                        },
                        modifier = Modifier.testTag("gtsacm_ai_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GtsacmAiOrb(size = 42.dp, pulsing = isSending)
                        Column {
                            Text(
                                text = stringResource(R.string.gtsacm_ai_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    isSending && thinkingStatus == AiThinkingStatus.GENERATING_VIDEO ->
                                        if (videoProgressSeconds > 0) {
                                            "${stringResource(R.string.gtsacm_ai_generating_video)} (${videoProgressSeconds}s)"
                                        } else {
                                            stringResource(R.string.gtsacm_ai_generating_video)
                                        }
                                    isSending && thinkingStatus == AiThinkingStatus.GENERATING_IMAGE ->
                                        stringResource(R.string.gtsacm_ai_generating_image)
                                    isSending && thinkingStatus == AiThinkingStatus.BUILDING_PROJECT ->
                                        stringResource(R.string.gtsacm_ai_building_project)
                                    isSending && thinkingStatus == AiThinkingStatus.CONNECTING_MAPS ->
                                        stringResource(R.string.gtsacm_ai_connecting_maps)
                                    isSending && thinkingStatus == AiThinkingStatus.SEARCHING_WEB ->
                                        stringResource(R.string.gtsacm_ai_searching_web)
                                    isSending && thinkingStatus == AiThinkingStatus.SOLVING_MATH ->
                                        stringResource(R.string.gtsacm_ai_solving_math)
                                    isSending && thinkingStatus == AiThinkingStatus.WRITING_CODE ->
                                        stringResource(R.string.gtsacm_ai_writing_code)
                                    isSending ->
                                        stringResource(R.string.gtsacm_ai_thinking)
                                    activeSessionTitle.isNotBlank() -> activeSessionTitle
                                    else -> stringResource(R.string.gtsacm_ai_subtitle)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            speechHelper.stop()
                            speakingMessageId = null
                            onStartAudioCall()
                        },
                        modifier = Modifier.testTag("gtsacm_ai_audio_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = stringResource(R.string.gtsacm_ai_audio_call_cd),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = {
                            speechHelper.stop()
                            speakingMessageId = null
                            onStartVideoCall()
                        },
                        modifier = Modifier.testTag("gtsacm_ai_video_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = stringResource(R.string.gtsacm_ai_video_call_cd),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("gtsacm_ai_three_dot_menu")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.gtsacm_ai_menu_cd)
                            )
                        }
                        com.mychattingpro.features.common.ReliableMenuDialog(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            alignment = Alignment.TopEnd,
                            modifier = Modifier.testTag("gtsacm_ai_dropdown_menu")
                        ) {
                            com.mychattingpro.features.common.ReliableMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.AddComment,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                text = { Text(stringResource(R.string.gtsacm_ai_new_chat)) },
                                onClick = {
                                    menuExpanded = false
                                    speechHelper.stop()
                                    speakingMessageId = null
                                    inputText = ""
                                    viewModel.startNewChat()
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.gtsacm_ai_new_chat_started),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier.testTag("gtsacm_ai_menu_new_chat")
                            )
                            com.mychattingpro.features.common.ReliableMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                text = {
                                    val label = if (sessions.isNotEmpty()) {
                                        "${stringResource(R.string.gtsacm_ai_history)} (${sessions.size})"
                                    } else {
                                        stringResource(R.string.gtsacm_ai_history)
                                    }
                                    Text(label)
                                },
                                onClick = {
                                    menuExpanded = false
                                    showHistorySheet = true
                                },
                                modifier = Modifier.testTag("gtsacm_ai_menu_history")
                            )
                            com.mychattingpro.features.common.ReliableMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                text = {
                                    val langTag = if (selectedAiLanguage.isAuto) {
                                        "${selectedAiLanguage.flagEmoji} ${stringResource(R.string.gtsacm_ai_lang_auto_short)}"
                                    } else {
                                        "${selectedAiLanguage.flagEmoji} ${selectedAiLanguage.nativeName}"
                                    }
                                    Column {
                                        Text(
                                            text = stringResource(R.string.gtsacm_ai_settings_title),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = langTag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                onClick = {
                                    menuExpanded = false
                                    showSettingsSheet = true
                                },
                                modifier = Modifier.testTag("gtsacm_ai_menu_settings")
                            )
                            if (messages.isNotEmpty() || sessions.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            }
                            if (messages.isNotEmpty()) {
                                com.mychattingpro.features.common.ReliableMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = null
                                        )
                                    },
                                    text = { Text(stringResource(R.string.gtsacm_ai_clear_current_title)) },
                                    onClick = {
                                        menuExpanded = false
                                        showClearCurrentDialog = true
                                    },
                                    modifier = Modifier.testTag("gtsacm_ai_menu_clear_current")
                                )
                            }
                            if (sessions.isNotEmpty()) {
                                com.mychattingpro.features.common.ReliableMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteSweep,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    text = {
                                        Text(
                                            text = stringResource(R.string.gtsacm_ai_clear_all_title),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        showClearAllDialog = true
                                    },
                                    modifier = Modifier.testTag("gtsacm_ai_menu_clear_all")
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding()
        ) {
            AnimatedVisibility(visible = quotaStatus != null) {
                quotaStatus?.let { status ->
                    AiQuotaExhaustedBox(
                        status = status,
                        appLanguage = appLanguage,
                        onDismiss = viewModel::dismissQuotaStatus,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            AnimatedVisibility(visible = errorMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = viewModel::clearError) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (messages.isEmpty() && !isSending) {
                    GtsacmAiEmptyState()
                } else {
                    val hasTopRightPreview = latestProject != null && !isSending
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = if (hasTopRightPreview) 62.dp else 14.dp,
                            bottom = 14.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(messages, key = { _, it -> it.id }) { index, msg ->
                            val showDateHeader = index == 0 ||
                                DateTimeFormatters.dayBucketKey(messages[index - 1].timestampMs) !=
                                DateTimeFormatters.dayBucketKey(msg.timestampMs)
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (showDateHeader) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = if (index == 0) 2.dp else 8.dp, bottom = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = DateTimeFormatters.formatDateSeparator(
                                                    context = context,
                                                    utcMillis = msg.timestampMs,
                                                    language = appLanguage
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                                AiMessageBubble(
                                    message = msg,
                                    appLanguage = appLanguage,
                                    isPhoneOnline = isPhoneOnline,
                                    isSpeaking = speakingMessageId == msg.id,
                                    onSaveImage = viewModel::saveGeneratedImageToGallery,
                                    onSaveVideo = viewModel::saveGeneratedVideoToGallery,
                                    onOpenWorkspace = { bundle, tab, fileIdx ->
                                        activeWorkspace = AiWorkspaceRequest(
                                            bundle = bundle,
                                            initialTab = tab,
                                            initialFileIndex = fileIdx
                                        )
                                    },
                                    onEditProject = { bundle ->
                                        viewModel.selectProjectForEditing(bundle)
                                    },
                                    onToggleSpeak = {
                                        if (speakingMessageId == msg.id) {
                                            speechHelper.stop()
                                            speakingMessageId = null
                                        } else {
                                            speakingMessageId = msg.id
                                            speechHelper.speak(
                                                text = msg.text,
                                                utteranceId = msg.id,
                                                preferredLocale = selectedAiLanguage.toLocaleOrNull() ?: Locale("bn", "BD"),
                                                gender = selectedVoiceGender
                                            )
                                        }
                                    }
                                )
                            }
                        }
                        if (isSending) {
                            item(key = "thinking_indicator") {
                                AiThinkingBubble(
                                    thinkingStatus = thinkingStatus,
                                    videoProgressSeconds = videoProgressSeconds
                                )
                            }
                        }
                    }

                    // Top-right corner Preview / Project pill (appears cleanly once build finishes)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = hasTopRightPreview,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 12.dp)
                    ) {
                        latestProject?.let { proj ->
                            val canPreview = remember(proj) { GtsacmAiProjectHelper.hasWebPreview(proj) }
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(999.dp),
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        activeWorkspace = AiWorkspaceRequest(
                                            bundle = proj,
                                            initialTab = if (canPreview) AiWorkspaceTab.PREVIEW else AiWorkspaceTab.CODE,
                                            initialFileIndex = 0
                                        )
                                    }
                                    .testTag("gtsacm_ai_top_right_preview_btn")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (canPreview) Icons.Rounded.Visibility else Icons.Rounded.Code,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(
                                            if (canPreview) R.string.gtsacm_ai_project_top_preview_btn
                                            else R.string.gtsacm_ai_project_top_workspace_btn
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Staged media strip
            AnimatedVisibility(visible = stagedMedia != null) {
                stagedMedia?.let { media ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                if (media.isVideo) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayCircleOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(30.dp)
                                    )
                                } else {
                                    AsyncImage(
                                        model = media.uri,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Text(
                                text = stringResource(
                                    if (media.isVideo) R.string.gtsacm_ai_video_attached
                                    else R.string.gtsacm_ai_image_attached
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = viewModel::clearStagedMedia,
                                modifier = Modifier.testTag("gtsacm_ai_remove_media")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_cancel)
                                )
                            }
                        }
                    }
                }
            }

            // Active project iterative edit chip (photo/voice/text updates the ZIP)
            AnimatedVisibility(visible = activeEditProject != null && !isSending) {
                activeEditProject?.let { editing ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .testTag("gtsacm_ai_edit_mode_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.gtsacm_ai_edit_mode_title, editing.name),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.gtsacm_ai_edit_mode_hint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = viewModel::dismissEditProject,
                                modifier = Modifier.testTag("gtsacm_ai_edit_mode_close")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.gtsacm_ai_edit_mode_exit_cd),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // Composer bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (voiceState.isRecording || voiceState.recordedFile != null) {
                    GtsacmAiVoiceRecordingBar(
                        isRecording = voiceState.isRecording,
                        elapsedMs = voiceState.elapsedMs,
                        amplitude = voiceState.amplitude,
                        isPlayingPreview = voiceState.isPreviewPlaying,
                        isSending = isSending,
                        onStop = { voiceRecorder.stopRecording() },
                        onCancel = { voiceRecorder.cancelRecording() },
                        onTogglePreview = { voiceRecorder.togglePreviewPlayback() },
                        onSend = ::sendRecordedVoiceNote
                    )
                } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            mediaPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        modifier = Modifier.testTag("gtsacm_ai_pick_media")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PermMedia,
                            contentDescription = stringResource(R.string.gtsacm_ai_attach_cd),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Compact 6-model selector right beside the chat input (minimal: model name only)
                    Box(
                        modifier = Modifier.align(Alignment.CenterVertically)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            onClick = { modelMenuExpanded = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("gtsacm_ai_model_selector")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)
                            ) {
                                Text(
                                    text = stringResource(selectedModel.shortLabelRes),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDropDown,
                                    contentDescription = stringResource(selectedModel.displayNameRes),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        com.mychattingpro.features.common.ReliableMenuDialog(
                            expanded = modelMenuExpanded,
                            onDismissRequest = { modelMenuExpanded = false },
                            alignment = Alignment.BottomStart,
                            outerPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 76.dp, top = 48.dp),
                            minWidth = 240.dp,
                            modifier = Modifier.testTag("gtsacm_ai_model_menu")
                        ) {
                            AiModelOption.ALL_MODELS.forEach { option ->
                                val isActive = option.id == selectedModel.id
                                com.mychattingpro.features.common.ReliableMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = stringResource(option.displayNameRes),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isActive) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1
                                            )
                                            Text(
                                                text = stringResource(option.descriptionRes),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    },
                                    trailingIcon = if (isActive) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        modelMenuExpanded = false
                                        viewModel.setAiModel(option.id)
                                    },
                                    modifier = Modifier.testTag("gtsacm_ai_model_option_${option.id}")
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.gtsacm_ai_input_hint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        shape = RoundedCornerShape(24.dp),
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("gtsacm_ai_input_field")
                    )

                    val canSend = (inputText.isNotBlank() || stagedMedia != null) && !isSending
                    if (canSend) {
                        FilledIconButton(
                            onClick = {
                                val toSend = inputText
                                inputText = ""
                                if (!askedLocationThisSession && viewModel.needsLocationPermissionFor(toSend)) {
                                    askedLocationThisSession = true
                                    pendingLocationMessage = toSend
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                } else {
                                    viewModel.sendChatMessage(toSend)
                                }
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("gtsacm_ai_send_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(R.string.action_send)
                            )
                        }
                    } else {
                        FilledIconButton(
                            onClick = ::startVoiceNoteCapture,
                            enabled = !isSending,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier.testTag("gtsacm_ai_voice_input_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = stringResource(R.string.attach_voice)
                            )
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun GtsacmAiVoiceRecordingBar(
    isRecording: Boolean,
    elapsedMs: Long,
    amplitude: Float,
    isPlayingPreview: Boolean,
    isSending: Boolean,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    onTogglePreview: () -> Unit,
    onSend: () -> Unit
) {
    val pulseTransition = rememberInfiniteTransition(label = "ai_voice_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ai_voice_dot_scale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IconButton(
            onClick = onCancel,
            modifier = Modifier.testTag("gtsacm_ai_voice_cancel_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.action_cancel),
                tint = MaterialTheme.colorScheme.error
            )
        }
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(
                1.dp,
                if (isRecording) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
            ),
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isRecording) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = DateTimeFormatters.formatDuration(elapsedMs / 1000L),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (isRecording) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val barFactors = listOf(0.4f, 0.7f, 1.0f, 0.65f, 0.85f, 0.5f, 0.9f, 0.6f, 0.75f, 0.45f)
                        barFactors.forEachIndexed { idx, factor ->
                            val dynamicLevel = (0.18f + (amplitude * factor * 0.82f) + ((idx % 3) * 0.06f)).coerceIn(0.18f, 1f)
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height((6 + (16 * dynamicLevel)).dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.attach_voice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (isRecording) {
            FilledIconButton(
                onClick = onStop,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                modifier = Modifier.testTag("gtsacm_ai_voice_stop_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = stringResource(R.string.action_stop)
                )
            }
        } else {
            IconButton(
                onClick = onTogglePreview,
                modifier = Modifier.testTag("gtsacm_ai_voice_preview_button")
            ) {
                Icon(
                    imageVector = if (isPlayingPreview) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.action_preview),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        FilledIconButton(
            onClick = onSend,
            enabled = !isSending,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier.testTag("gtsacm_ai_voice_send_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Send,
                contentDescription = stringResource(R.string.action_send)
            )
        }
    }
}

@Composable
private fun GtsacmAiEmptyState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        GtsacmAiOrb(size = 172.dp, pulsing = true)
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.gtsacm_ai_welcome_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.gtsacm_ai_welcome_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp)
        )
    }
}

@Composable
private fun AiMessageBubble(
    message: AiChatMessage,
    appLanguage: AppLanguage,
    isPhoneOnline: Boolean,
    isSpeaking: Boolean,
    onSaveImage: suspend (String) -> Boolean,
    onSaveVideo: suspend (String) -> Boolean,
    onOpenWorkspace: (AiProjectBundle, AiWorkspaceTab, Int) -> Unit,
    onEditProject: (AiProjectBundle) -> Unit,
    onToggleSpeak: () -> Unit
) {
    val isUser = message.isUser
    val bubbleContext = LocalContext.current
    val scope = rememberCoroutineScope()
    var previewImagePath by remember(message.id) { mutableStateOf<String?>(null) }
    var previewVideoPath by remember(message.id) { mutableStateOf<String?>(null) }
    var justCopied by remember(message.id) { mutableStateOf(false) }
    LaunchedEffect(justCopied) {
        if (justCopied) {
            kotlinx.coroutines.delay(1_500L)
            justCopied = false
        }
    }
    val resolvedMessageParts = remember(message.id, message.text, message.projectBundle) {
        if (!isUser) {
            val extracted = if (message.projectBundle == null || message.text.contains("```") || message.text.contains("<html", ignoreCase = true)) {
                GtsacmAiProjectHelper.extractProjectFromReply(message.text)
            } else {
                message.text to message.projectBundle
            }
            val bundle = message.projectBundle ?: extracted.second
            val cleanedText = if (bundle != null) {
                GtsacmAiProjectHelper.stripResidualCodeForProjectChat(extracted.first)
            } else {
                extracted.first
            }
            cleanedText to bundle
        } else {
            message.text to message.projectBundle
        }
    }
    val fallbackProjectSummary = stringResource(R.string.gtsacm_ai_project_fallback_summary)
    val effectiveProject = remember(resolvedMessageParts.second) {
        resolvedMessageParts.second?.let { GtsacmAiProjectHelper.ensureMultiFileBundle(it) }
    }
    val displayText = if (!isUser && effectiveProject != null && resolvedMessageParts.first.isBlank()) {
        fallbackProjectSummary
    } else {
        resolvedMessageParts.first
    }
    val copyActionLabel = stringResource(R.string.action_copy)
    val copiedToastText = stringResource(R.string.msg_copied)
    fun copyMessageText() {
        val clipboard = bubbleContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard != null && displayText.isNotBlank()) {
            clipboard.setPrimaryClip(ClipData.newPlainText("gtsacm_ai_message", displayText))
            justCopied = true
            Toast.makeText(bubbleContext, copiedToastText, Toast.LENGTH_SHORT).show()
        }
    }
    val localThumbBitmap = remember(message.thumbnailPath) {
        message.thumbnailPath?.let { path ->
            val file = File(path)
            if (file.exists()) runCatching { BitmapFactory.decodeFile(path) }.getOrNull() else null
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!isUser) {
            GtsacmAiOrb(size = 34.dp, pulsing = isSpeaking)
            Spacer(modifier = Modifier.width(8.dp))
        }
        Surface(
            color = if (isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 18.dp
            ),
            tonalElevation = if (isUser) 0.dp else 1.dp,
            modifier = Modifier.widthIn(max = if (effectiveProject != null) 340.dp else 300.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                if (localThumbBitmap != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(12.dp))
                    ) {
                        Image(
                            bitmap = localThumbBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (message.isVideo) {
                            Surface(
                                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f),
                                shape = CircleShape,
                                modifier = Modifier.align(Alignment.Center)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayCircleOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .size(28.dp)
                                )
                            }
                        }
                    }
                    if (message.text.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                if (message.audioPath != null) {
                    AiVoiceNoteBubble(
                        audioPath = message.audioPath,
                        durationMs = message.audioDurationMs,
                        isUser = isUser
                    )
                    if (message.text.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                if (!isUser && message.generatedVideoPaths.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        message.generatedVideoPaths.forEach { videoPath ->
                            GeneratedVideoCard(
                                videoPath = videoPath,
                                onPlay = { previewVideoPath = videoPath },
                                onSave = {
                                    scope.launch {
                                        val ok = onSaveVideo(videoPath)
                                        Toast.makeText(
                                            bubbleContext,
                                            bubbleContext.getString(
                                                if (ok) R.string.gtsacm_ai_video_saved
                                                else R.string.gtsacm_ai_video_save_failed
                                            ),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }
                    }
                    if (message.text.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                if (!isUser && message.generatedImagePaths.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        message.generatedImagePaths.forEach { imagePath ->
                            GeneratedImageCard(
                                imagePath = imagePath,
                                onPreview = { previewImagePath = imagePath },
                                onSave = {
                                    scope.launch {
                                        val ok = onSaveImage(imagePath)
                                        Toast.makeText(
                                            bubbleContext,
                                            bubbleContext.getString(
                                                if (ok) R.string.gtsacm_ai_image_saved
                                                else R.string.gtsacm_ai_image_save_failed
                                            ),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }
                    }
                    if (message.text.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                if (displayText.isNotBlank()) {
                    val primaryTextColor = if (isUser) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    if (isUser) {
                        SelectionContainer {
                            Text(
                                text = displayText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = primaryTextColor
                            )
                        }
                    } else {
                        AiFormattedMessageText(
                            text = displayText,
                            textColor = primaryTextColor
                        )
                    }
                }
                if (!isUser && effectiveProject != null) {
                    if (displayText.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    AiProjectCard(
                        bundle = effectiveProject,
                        isBengali = appLanguage == AppLanguage.BENGALI,
                        onOpenWorkspace = { tab, fileIdx ->
                            onOpenWorkspace(effectiveProject, tab, fileIdx)
                        },
                        onEditProject = onEditProject
                    )
                }
                if (!isUser && effectiveProject == null && message.sources.isNotEmpty()) {
                    val linkContext = LocalContext.current
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        message.sources.take(6).forEach { source ->
                            val isMapLink = source.url.contains("google.com/maps", ignoreCase = true) ||
                                source.url.contains("maps.google.com", ignoreCase = true) ||
                                source.url.contains("maps.app.goo.gl", ignoreCase = true) ||
                                source.url.contains("goo.gl/maps", ignoreCase = true)
                            Surface(
                                color = if (isMapLink) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        val primaryIntent = Intent(
                                            Intent.ACTION_VIEW,
                                            android.net.Uri.parse(source.url)
                                        ).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        val opened = runCatching {
                                            linkContext.startActivity(primaryIntent)
                                        }.isSuccess
                                        if (!opened) {
                                            Toast.makeText(
                                                linkContext,
                                                linkContext.getString(R.string.err_no_browser),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                    .testTag(if (isMapLink) "gtsacm_ai_map_pin_card" else "gtsacm_ai_web_source_card")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Surface(
                                        color = if (isMapLink) {
                                            MaterialTheme.colorScheme.errorContainer
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isMapLink) Icons.Rounded.LocationOn else Icons.Rounded.Public,
                                                contentDescription = null,
                                                tint = if (isMapLink) {
                                                    MaterialTheme.colorScheme.onErrorContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                },
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = source.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isMapLink) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isMapLink) {
                                            Text(
                                                text = "Google Maps",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = if (isMapLink) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                        } else {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                                        },
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                if (displayText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    val actionTint = if (isUser) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f)
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!isUser) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onToggleSpeak)
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                    contentDescription = stringResource(
                                        if (isSpeaking) R.string.gtsacm_ai_stop_speaking
                                        else R.string.gtsacm_ai_speak_reply
                                    ),
                                    tint = actionTint,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (isSpeaking) R.string.gtsacm_ai_stop_speaking
                                        else R.string.gtsacm_ai_speak_reply
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = actionTint,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = ::copyMessageText)
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .testTag("gtsacm_ai_copy_message_${message.id}")
                        ) {
                            Icon(
                                imageVector = if (justCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = copyActionLabel,
                                tint = actionTint,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = copyActionLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = actionTint,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = DateTimeFormatters.formatExactDateTime(message.timestampMs, appLanguage),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                        }
                    )
                    if (isUser) {
                        val normalizedStatus = message.deliveryStatus.uppercase()
                        when {
                            normalizedStatus == "SENDING" ||
                                (normalizedStatus == "FAILED" && !isPhoneOnline) -> Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = stringResource(R.string.msg_status_sending),
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                            )
                            normalizedStatus == "SENT" -> Icon(
                                imageVector = Icons.Rounded.Done,
                                contentDescription = stringResource(R.string.msg_status_sent),
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                            normalizedStatus == "DELIVERED" -> Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = stringResource(R.string.msg_status_delivered),
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                            normalizedStatus == "FAILED" -> Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = stringResource(R.string.msg_status_failed),
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.error
                            )
                            else -> Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = stringResource(R.string.msg_status_read),
                                modifier = Modifier.size(15.dp),
                                tint = ReadTickCyan
                            )
                        }
                    }
                }
            }
        }
    }

    previewImagePath?.let { path ->
        GeneratedImagePreviewDialog(
            imagePath = path,
            onDismiss = { previewImagePath = null },
            onSave = {
                scope.launch {
                    val ok = onSaveImage(path)
                    Toast.makeText(
                        bubbleContext,
                        bubbleContext.getString(
                            if (ok) R.string.gtsacm_ai_image_saved
                            else R.string.gtsacm_ai_image_save_failed
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    previewVideoPath?.let { path ->
        GeneratedVideoPlayerDialog(
            videoPath = path,
            onDismiss = { previewVideoPath = null },
            onSave = {
                scope.launch {
                    val ok = onSaveVideo(path)
                    Toast.makeText(
                        bubbleContext,
                        bubbleContext.getString(
                            if (ok) R.string.gtsacm_ai_video_saved
                            else R.string.gtsacm_ai_video_save_failed
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }
}

@Composable
private fun GeneratedVideoCard(
    videoPath: String,
    onPlay: () -> Unit,
    onSave: () -> Unit
) {
    var previewBitmap by remember(videoPath) { mutableStateOf<Bitmap?>(null) }
    var durationMs by remember(videoPath) { mutableStateOf(0L) }

    LaunchedEffect(videoPath) {
        val (frame, dur) = GtsacmAiMediaHelper.loadVideoPreviewFrameAndDuration(videoPath)
        previewBitmap = frame
        durationMs = dur
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 190.dp, max = 300.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .clickable(onClick = onPlay)
                .testTag("gtsacm_ai_generated_video_card"),
            contentAlignment = Alignment.Center
        ) {
            val bmp = previewBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.gtsacm_ai_video_preview_cd),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 190.dp, max = 300.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = stringResource(R.string.gtsacm_ai_video_preview_cd),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                    modifier = Modifier.size(48.dp)
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.62f),
                shape = CircleShape,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircleOutline,
                        contentDescription = stringResource(R.string.gtsacm_ai_video_play_cd),
                        tint = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }
            if (durationMs > 0L) {
                val totalSec = (durationMs / 1000L).toInt().coerceAtLeast(1)
                val formatted = String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
                Surface(
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = formatted,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            shape = RoundedCornerShape(12.dp),
            onClick = onSave,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("gtsacm_ai_save_video_btn")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = stringResource(R.string.gtsacm_ai_video_save),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.gtsacm_ai_video_save),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun GeneratedVideoPlayerDialog(
    videoPath: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    val file = remember(videoPath) { File(videoPath) }
    if (!file.exists()) {
        LaunchedEffect(videoPath) { onDismiss() }
        return
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim)
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setVideoPath(videoPath)
                        setOnPreparedListener { mp ->
                            mp.isLooping = true
                            start()
                        }
                    }
                },
                onRelease = { view ->
                    runCatching { view.stopPlayback() }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 72.dp, bottom = 24.dp)
                    .align(Alignment.Center)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = onDismiss,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.24f),
                        contentColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier.testTag("gtsacm_ai_video_preview_close")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(24.dp),
                    onClick = onSave,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("gtsacm_ai_video_preview_save")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.gtsacm_ai_video_save),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GeneratedImageCard(
    imagePath: String,
    onPreview: () -> Unit,
    onSave: () -> Unit
) {
    val bitmap = remember(imagePath) {
        val file = File(imagePath)
        if (file.exists()) runCatching { BitmapFactory.decodeFile(imagePath) }.getOrNull() else null
    }
    if (bitmap == null) return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = 300.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .clickable(onClick = onPreview)
                .testTag("gtsacm_ai_generated_image_card")
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.gtsacm_ai_image_preview_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 300.dp)
            )
        }
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            shape = RoundedCornerShape(12.dp),
            onClick = onSave,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("gtsacm_ai_save_image_btn")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = stringResource(R.string.gtsacm_ai_image_save),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.gtsacm_ai_image_save),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun GeneratedImagePreviewDialog(
    imagePath: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    val bitmap = remember(imagePath) {
        val file = File(imagePath)
        if (file.exists()) runCatching { BitmapFactory.decodeFile(imagePath) }.getOrNull() else null
    }
    if (bitmap == null) {
        LaunchedEffect(imagePath) { onDismiss() }
        return
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss)
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.gtsacm_ai_image_preview_cd),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 72.dp)
                    .align(Alignment.Center)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = onDismiss,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.24f),
                        contentColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier.testTag("gtsacm_ai_image_preview_close")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(24.dp),
                    onClick = onSave,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("gtsacm_ai_image_preview_save")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.gtsacm_ai_image_save),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}

private sealed class AiTextSegment {
    data class Prose(val text: String) : AiTextSegment()
    data class CodeBlock(val language: String, val code: String) : AiTextSegment()
}

private fun parseAiMessageSegments(raw: String): List<AiTextSegment> {
    if (!raw.contains("```")) return listOf(AiTextSegment.Prose(raw))
    val segments = mutableListOf<AiTextSegment>()
    val regex = Regex("```([a-zA-Z0-9_+#.-]*)\\r?\\n([\\s\\S]*?)```")
    var lastEnd = 0
    for (match in regex.findAll(raw)) {
        if (match.range.first > lastEnd) {
            val before = raw.substring(lastEnd, match.range.first).trim()
            if (before.isNotEmpty()) segments.add(AiTextSegment.Prose(before))
        }
        val lang = match.groupValues[1].trim()
        val code = match.groupValues[2].trimEnd('\r', '\n')
        if (code.isNotBlank()) {
            segments.add(AiTextSegment.CodeBlock(lang, code))
        }
        lastEnd = match.range.last + 1
    }
    if (lastEnd < raw.length) {
        val tail = raw.substring(lastEnd).trim()
        if (tail.isNotEmpty()) segments.add(AiTextSegment.Prose(tail))
    }
    return if (segments.isEmpty()) listOf(AiTextSegment.Prose(raw)) else segments
}

private fun buildBoldFormattedText(text: String) = buildAnnotatedString {
    val boldRegex = Regex("\\*\\*(.+?)\\*\\*")
    var cursor = 0
    for (match in boldRegex.findAll(text)) {
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
            append(match.groupValues[1])
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}

@Composable
private fun AiFormattedMessageText(
    text: String,
    textColor: Color
) {
    val context = LocalContext.current
    val segments = remember(text) { parseAiMessageSegments(text) }
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val codeBg = if (isDarkSurface) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else {
        MaterialTheme.colorScheme.inverseSurface
    }
    val codeHeaderBg = if (isDarkSurface) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f)
    }
    val codeFg = if (isDarkSurface) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.inverseOnSurface
    }
    val codeMuted = codeFg.copy(alpha = 0.72f)
    val copyCodeLabel = stringResource(R.string.gtsacm_ai_copy_code)
    val copiedCodeToast = stringResource(R.string.gtsacm_ai_code_copied)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        segments.forEach { segment ->
            when (segment) {
                is AiTextSegment.Prose -> {
                    val annotated = remember(segment.text) { buildBoldFormattedText(segment.text) }
                    SelectionContainer {
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor
                        )
                    }
                }
                is AiTextSegment.CodeBlock -> {
                    Surface(
                        color = codeBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gtsacm_ai_code_block")
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(codeHeaderBg)
                                    .padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = segment.language.ifBlank { "code" }.lowercase(Locale.ROOT),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = codeMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            clipboard?.setPrimaryClip(
                                                ClipData.newPlainText("gtsacm_ai_code", segment.code)
                                            )
                                            Toast.makeText(context, copiedCodeToast, Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .testTag("gtsacm_ai_copy_code_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = copyCodeLabel,
                                        tint = codeFg,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = copyCodeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = codeFg
                                    )
                                }
                            }
                            SelectionContainer {
                                Text(
                                    text = segment.code,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = codeFg,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiThinkingBubble(
    thinkingStatus: AiThinkingStatus,
    videoProgressSeconds: Int = 0
) {
    if (thinkingStatus == AiThinkingStatus.BUILDING_PROJECT) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.Top
        ) {
            GtsacmAiOrb(size = 34.dp, pulsing = true)
            Spacer(modifier = Modifier.width(8.dp))
            AiProjectBuildProgressCard()
        }
        return
    }
    val isSpecial = thinkingStatus != AiThinkingStatus.PREPARING
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        GtsacmAiOrb(size = 34.dp, pulsing = true)
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            color = if (isSpecial) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 1.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                when (thinkingStatus) {
                    AiThinkingStatus.GENERATING_VIDEO -> Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    AiThinkingStatus.GENERATING_IMAGE -> Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    AiThinkingStatus.BUILDING_PROJECT -> Icon(
                        imageVector = Icons.Rounded.FolderZip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    AiThinkingStatus.CONNECTING_MAPS -> Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    AiThinkingStatus.SEARCHING_WEB -> Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    AiThinkingStatus.SOLVING_MATH -> Icon(
                        imageVector = Icons.Rounded.Calculate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    AiThinkingStatus.WRITING_CODE -> Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    AiThinkingStatus.PREPARING -> Unit
                }
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                val statusBase = stringResource(
                    when (thinkingStatus) {
                        AiThinkingStatus.GENERATING_VIDEO -> R.string.gtsacm_ai_generating_video
                        AiThinkingStatus.GENERATING_IMAGE -> R.string.gtsacm_ai_generating_image
                        AiThinkingStatus.BUILDING_PROJECT -> R.string.gtsacm_ai_building_project
                        AiThinkingStatus.CONNECTING_MAPS -> R.string.gtsacm_ai_connecting_maps
                        AiThinkingStatus.SEARCHING_WEB -> R.string.gtsacm_ai_searching_web
                        AiThinkingStatus.SOLVING_MATH -> R.string.gtsacm_ai_solving_math
                        AiThinkingStatus.WRITING_CODE -> R.string.gtsacm_ai_writing_code
                        AiThinkingStatus.PREPARING -> R.string.gtsacm_ai_thinking
                    }
                )
                val statusLabel = if (thinkingStatus == AiThinkingStatus.GENERATING_VIDEO && videoProgressSeconds > 0) {
                    "$statusBase (${videoProgressSeconds}s)"
                } else {
                    statusBase
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (isSpecial) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@Composable
fun GtsacmAiOrb(
    size: Dp,
    pulsing: Boolean = false,
    modifier: Modifier = Modifier
) {
    val scale = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "gtsacm_orb")
        val animated by transition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orb_scale"
        )
        animated
    } else {
        1f
    }

    val shape = RoundedCornerShape(size * 0.20f)
    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .clip(shape),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.gtsacm_ai_logo),
            contentDescription = stringResource(R.string.gtsacm_ai_name),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun AiQuotaExhaustedBox(
    status: AiQuotaStatus,
    appLanguage: AppLanguage,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var nowMs by remember(status.resetAtMs) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(status.resetAtMs) {
        while (nowMs < status.resetAtMs) {
            kotlinx.coroutines.delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    val remainingSec = ((status.resetAtMs - nowMs).coerceAtLeast(0L) + 999L) / 1_000L
    val isReady = remainingSec <= 0L
    val countdownText = remember(remainingSec) {
        val hours = remainingSec / 3600L
        val mins = (remainingSec % 3600L) / 60L
        val secs = remainingSec % 60L
        if (hours > 0L) {
            String.format(Locale.ROOT, "%02d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", mins, secs)
        }
    }
    val endedAtText = remember(status.exhaustedAtMs, appLanguage) {
        DateTimeFormatters.formatExactDateTime(status.exhaustedAtMs, appLanguage)
    }
    val resetAtText = remember(status.resetAtMs, appLanguage) {
        DateTimeFormatters.formatExactDateTime(status.resetAtMs, appLanguage)
    }

    val containerColor = if (isReady) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (isReady) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    val borderColor = if (isReady) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp,
        modifier = modifier.testTag("gtsacm_ai_quota_exhausted_box")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = contentColor.copy(alpha = 0.14f),
                    shape = CircleShape,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isReady) Icons.Rounded.Check else Icons.Rounded.HourglassEmpty,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.gtsacm_ai_quota_box_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                    Text(
                        text = stringResource(
                            if (status.isDaily) R.string.gtsacm_ai_quota_scope_daily
                            else R.string.gtsacm_ai_quota_scope_minute
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.82f)
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("gtsacm_ai_quota_dismiss_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.gtsacm_ai_quota_dismiss_cd),
                        tint = contentColor
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.gtsacm_ai_quota_ended_at_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = endedAtText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.gtsacm_ai_quota_reset_at_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = resetAtText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(end = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isReady) {
                        stringResource(R.string.gtsacm_ai_quota_ready_now)
                    } else {
                        stringResource(R.string.gtsacm_ai_quota_countdown_label, countdownText)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
            }
        }
    }
}

@Composable
private fun AiVoiceNoteBubble(
    audioPath: String,
    durationMs: Long,
    isUser: Boolean
) {
    val context = LocalContext.current
    var isPlaying by remember(audioPath) { mutableStateOf(false) }
    var progress by remember(audioPath) { mutableStateOf(0f) }
    var playerRef by remember(audioPath) { mutableStateOf<MediaPlayer?>(null) }

    fun releasePlayer() {
        runCatching {
            if (playerRef?.isPlaying == true) playerRef?.stop()
            playerRef?.release()
        }
        playerRef = null
        isPlaying = false
        progress = 0f
    }

    DisposableEffect(audioPath) {
        onDispose { releasePlayer() }
    }

    LaunchedEffect(isPlaying, playerRef) {
        while (isPlaying && playerRef != null) {
            val mp = playerRef
            if (mp != null) {
                val total = runCatching { mp.duration }.getOrDefault(0)
                val pos = runCatching { mp.currentPosition }.getOrDefault(0)
                if (total > 0) {
                    progress = (pos.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                }
            }
            kotlinx.coroutines.delay(100L)
        }
    }

    fun togglePlay() {
        if (isPlaying) {
            releasePlayer()
            return
        }
        val file = File(audioPath)
        if (!file.exists()) {
            Toast.makeText(
                context,
                context.getString(R.string.gtsacm_ai_voice_note_unsupported),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                FileInputStream(file).use { fis -> setDataSource(fis.fd) }
                setVolume(1.0f, 1.0f)
                prepare()
                setOnCompletionListener { releasePlayer() }
                setOnErrorListener { _, _, _ ->
                    releasePlayer()
                    true
                }
                start()
            }
            playerRef = mp
            isPlaying = true
        }.onFailure {
            releasePlayer()
        }
    }

    val fgColor = if (isUser) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val accentColor = MaterialTheme.colorScheme.primary
    val trackBg = fgColor.copy(alpha = 0.22f)
    val bars = remember { listOf(0.35f, 0.65f, 0.9f, 0.55f, 0.8f, 0.45f, 0.95f, 0.6f, 0.75f, 0.4f, 0.85f, 0.5f) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .widthIn(min = 190.dp, max = 250.dp)
            .testTag("gtsacm_ai_voice_note_bubble")
    ) {
        FilledIconButton(
            onClick = ::togglePlay,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = accentColor,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier.testTag("gtsacm_ai_voice_note_play_button")
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(
                    if (isPlaying) R.string.gtsacm_ai_voice_pause_cd
                    else R.string.gtsacm_ai_voice_play_cd
                )
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
            ) {
                bars.forEachIndexed { idx, heightFraction ->
                    val threshold = idx.toFloat() / bars.size.toFloat()
                    val isPlayed = isPlaying && threshold <= progress
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height((6 + (16 * heightFraction)).dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (isPlayed) accentColor else trackBg)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = fgColor.copy(alpha = 0.72f),
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "${stringResource(R.string.attach_voice)} • ${DateTimeFormatters.formatDuration((durationMs.coerceAtLeast(1000L)) / 1000L)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = fgColor.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
