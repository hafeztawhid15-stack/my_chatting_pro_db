package com.mychattingpro.features.messages

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import android.os.Build
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.R
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.localization.DateTimeFormatters
import com.mychattingpro.core.network.NetworkModule
import com.mychattingpro.core.theme.IncomingBubbleDark
import com.mychattingpro.core.theme.IncomingBubbleLight
import com.mychattingpro.core.theme.OnlineGreen
import com.mychattingpro.core.theme.OutgoingBubbleDark
import com.mychattingpro.core.theme.OutgoingBubbleLight
import com.mychattingpro.core.theme.ReadTickCyan
import com.mychattingpro.domain.models.CallHistoryItem
import com.mychattingpro.domain.models.Message
import com.mychattingpro.domain.models.MessageStatus
import com.mychattingpro.domain.models.MessageType
import com.mychattingpro.features.common.ConversationActionModals
import com.mychattingpro.features.common.ConversationActionsDropdownMenu
import com.mychattingpro.features.common.ConversationMenuCallbacks
import com.mychattingpro.features.common.DialPhoneConfirmDialog
import com.mychattingpro.features.common.InteractiveMessageText
import com.mychattingpro.features.common.LinkAndPhoneSafetyHelper
import com.mychattingpro.features.common.LinkOpenWarningDialog
import com.mychattingpro.features.common.LinkSafetyLevel
import com.mychattingpro.features.common.LinkSafetyResult
import com.mychattingpro.features.common.NetworkStatusBanner
import com.mychattingpro.features.common.UserAvatar
import com.mychattingpro.features.common.rememberConversationMenuController
import com.mychattingpro.features.media.MediaUploadHelper
import java.io.File
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    viewModel: ChatDetailViewModel,
    initialPeerName: String,
    networkModule: NetworkModule,
    onBack: () -> Unit,
    onStartAudioCall: () -> Unit,
    onStartVideoCall: () -> Unit,
    onOpenMediaViewer: (messageId: String?, mediaId: String, mimeType: String, filename: String, isVideo: Boolean, isMine: Boolean) -> Unit,
    onPrivateLockedOut: () -> Unit = {}
) {
    val conversation by viewModel.conversation.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val timelineItems by viewModel.timelineItems.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val socketState by viewModel.socketState.collectAsStateWithLifecycle()
    val isPrivateUnlocked by viewModel.isPrivateUnlocked.collectAsStateWithLifecycle()

    BackHandler(onBack = onBack)
    if (uiState.selectedCallIds.isNotEmpty()) {
        BackHandler { viewModel.exitCallSelectionMode() }
    }

    LaunchedEffect(uiState.conversationDeleted) {
        if (uiState.conversationDeleted) {
            onBack()
        }
    }

    if (viewModel.isPrivate) {
        LaunchedEffect(isPrivateUnlocked) {
            if (!isPrivateUnlocked) {
                onPrivateLockedOut()
            }
        }
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val listState = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    val composerFocusRequester = remember { FocusRequester() }
    val menuController = rememberConversationMenuController()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshConversationState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var selectedMessageForDetails by remember { mutableStateOf<Message?>(null) }
    var messagePendingReport by remember { mutableStateOf<Message?>(null) }
    var dangerousFileConfirmMessage by remember { mutableStateOf<Message?>(null) }
    var suspiciousLinkWarning by remember { mutableStateOf<LinkSafetyResult?>(null) }
    var dialPhoneConfirm by remember { mutableStateOf<String?>(null) }
    var selectedCallForActions by remember { mutableStateOf<CallHistoryItem?>(null) }
    var callConfirmDeleteOne by remember { mutableStateOf<CallHistoryItem?>(null) }
    var showConfirmDeleteSelectedCalls by remember { mutableStateOf(false) }
    var showConfirmClearAllCalls by remember { mutableStateOf(false) }
    var showAttachmentMenu by remember { mutableStateOf(false) }
    var showConversationMenu by remember { mutableStateOf(false) }
    var showMicRationale by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeSearchMatchIndex by remember { mutableStateOf(0) }
    var showSharedMediaGallery by remember { mutableStateOf(false) }
    var showWallpaperPicker by remember { mutableStateOf(false) }
    var showDisappearingDialog by remember { mutableStateOf(false) }
    var previewCaption by remember { mutableStateOf("") }
    var pendingGallerySaveMessage by remember { mutableStateOf<Message?>(null) }
    val messagesById = remember(messages) { messages.associateBy { it.id } }
    val reversedTimeline = remember(timelineItems) { timelineItems.asReversed() }
    val messageIndexById = remember(reversedTimeline) {
        reversedTimeline.mapIndexedNotNull { index, item ->
            (item as? ChatTimelineItem.MessageEntry)?.let { it.message.id to index }
        }.toMap()
    }
    val activeWallpaper = remember(uiState.sharedSettings.wallpaperId) {
        ChatWallpaperCatalog.findById(uiState.sharedSettings.wallpaperId)
    }
    val activeLocalWallpaperPath = remember(
        uiState.sharedSettings.wallpaperId,
        uiState.activeWallpaperLocalPath
    ) {
        uiState.activeWallpaperLocalPath?.takeIf { path ->
            (uiState.sharedSettings.isLocalPhotoWallpaper || uiState.sharedSettings.isRemotePhotoWallpaper) &&
                File(path).let { it.exists() && it.length() > 1024L }
        }
    }
    val activeRemoteWallpaperUrl = remember(
        uiState.sharedSettings.wallpaperId,
        uiState.sharedSettings.wallpaperImageUrl
    ) {
        uiState.sharedSettings.wallpaperImageUrl.takeIf {
            uiState.sharedSettings.isRemotePhotoWallpaper && it.startsWith("https://")
        }
    }
    val hasActiveWallpaper = activeWallpaper != null || activeLocalWallpaperPath != null || activeRemoteWallpaperUrl != null
    val activeWallpaperLabel = when {
        uiState.sharedSettings.isLocalPhotoWallpaper && activeLocalWallpaperPath != null ->
            uiState.sharedSettings.wallpaperTitle.ifBlank { stringResource(R.string.wallpaper_local_label) }
        activeRemoteWallpaperUrl != null -> uiState.sharedSettings.wallpaperTitle.ifBlank {
            stringResource(R.string.wallpaper_photo_label)
        }
        activeWallpaper != null -> stringResource(activeWallpaper.nameRes)
        else -> null
    }
    val activeDisappearingLabel = if (uiState.sharedSettings.disappearingSeconds > 0) {
        ChatSharedSettings.timerLabel(context, uiState.sharedSettings.disappearingSeconds)
    } else {
        null
    }
    val searchMatchIds = remember(reversedTimeline, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else reversedTimeline.mapNotNull { item ->
            val msg = (item as? ChatTimelineItem.MessageEntry)?.message ?: return@mapNotNull null
            if (msg.deletedForAllAtMs != null) return@mapNotNull null
            val haystack = listOfNotNull(msg.bodyText, msg.media?.originalFilename).joinToString(" ")
            if (haystack.contains(q, ignoreCase = true)) msg.id else null
        }
    }
    val clampedMatchIndex = if (searchMatchIds.isEmpty()) 0 else activeSearchMatchIndex.coerceIn(0, searchMatchIds.lastIndex)
    val highlightedMessageId = if (showSearchBar) searchMatchIds.getOrNull(clampedMatchIndex) else null

    LaunchedEffect(searchMatchIds, clampedMatchIndex, showSearchBar) {
        if (showSearchBar && searchMatchIds.isNotEmpty()) {
            val targetId = searchMatchIds[clampedMatchIndex]
            val targetIdx = messageIndexById[targetId]
            if (targetIdx != null) {
                listState.animateScrollToItem(targetIdx)
            }
        }
    }

    val exportChatLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            val exportPeer = conversation?.peerDisplayName ?: initialPeerName
            val text = ChatExportHelper.buildPlainTextExport(
                context = context,
                peerName = exportPeer,
                myUserId = viewModel.myUserId,
                messages = messages,
                language = language
            )
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(text.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                Toast.makeText(context, context.getString(R.string.export_chat_success), Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, context.getString(R.string.export_chat_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    BackHandler(enabled = showSearchBar) {
        showSearchBar = false
        searchQuery = ""
        activeSearchMatchIndex = 0
    }

    val menuCallbacks = remember(viewModel, activeWallpaperLabel, activeDisappearingLabel) {
        ConversationMenuCallbacks(
            onViewPeerProfile = { viewModel.viewPeerProfile() },
            onSetMute = { _, untilMs -> viewModel.setMutedUntil(untilMs) },
            onSetCustomSound = { _, uri, label -> viewModel.setCustomSound(uri, label) },
            onTogglePin = { conv -> viewModel.togglePin(conv.isPinned) },
            onToggleMarkUnread = { conv -> viewModel.toggleMarkUnread(conv.unreadCount > 0 || conv.markedUnread) },
            onToggleArchive = { conv -> viewModel.toggleArchive(conv.isArchived) },
            onClearChat = { viewModel.clearChat() },
            onToggleBlock = { conv -> viewModel.toggleBlockPeer(conv.isBlockedByMe) },
            onReportUser = { _, reason, details -> viewModel.report(null, reason, details) },
            onDeleteChat = { viewModel.deleteChat() },
            onMoveToPrivateChat = if (!viewModel.isPrivate) {
                { viewModel.moveToPrivateChat() }
            } else null,
            onMoveToRegularChat = if (viewModel.isPrivate) {
                { viewModel.moveToRegularChat() }
            } else null,
            onOpenSearchInChat = {
                showSearchBar = true
                activeSearchMatchIndex = 0
            },
            onOpenSharedMedia = { showSharedMediaGallery = true },
            onOpenWallpaperPicker = { showWallpaperPicker = true },
            onOpenDisappearingMessages = { showDisappearingDialog = true },
            onExportChat = {
                val safeName = (conversation?.peerDisplayName ?: initialPeerName)
                    .replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
                    .trim()
                    .replace(" ", "_")
                    .ifBlank { "chat" }
                exportChatLauncher.launch("${safeName}_history.txt")
            },
            activeWallpaperLabel = activeWallpaperLabel,
            activeDisappearingLabel = activeDisappearingLabel
        )
    }

    ConversationActionModals(
        controller = menuController,
        callbacks = menuCallbacks,
        peerProfileState = uiState.peerProfileModal,
        onDismissPeerProfile = viewModel::dismissPeerProfile,
        networkModule = networkModule,
        language = language
    )

    // Zero-permission Android Photo Picker for Images & Videos
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { viewModel.showMediaPreview(it, isVideo = false) }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { viewModel.showMediaPreview(it, isVideo = true) }
    }

    val wallpaperPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.setLocalGalleryWallpaper(uri)
            showWallpaperPicker = false
        }
    }

    // Zero-permission Storage Access Framework document/file picker (PDF, ZIP, APK, DOC/DOCX, Audio)
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { selectedUri ->
            val mime = context.contentResolver.getType(selectedUri).orEmpty()
            val isAudio = mime.startsWith("audio/")
            viewModel.sendMediaUri(
                uri = selectedUri,
                messageType = if (isAudio) MessageType.AUDIO else MessageType.FILE,
                category = if (isAudio) "audio" else "file"
            )
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.voiceRecorder.startRecording()
        } else {
            Toast.makeText(context, context.getString(R.string.perm_denied), Toast.LENGTH_LONG).show()
        }
    }

    val galleryWritePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pendingMsg = pendingGallerySaveMessage
        pendingGallerySaveMessage = null
        if (granted && pendingMsg != null) {
            viewModel.saveMediaToGallery(pendingMsg)
        } else if (!granted) {
            Toast.makeText(context, context.getString(R.string.perm_denied), Toast.LENGTH_LONG).show()
        }
    }

    fun triggerSaveToGallery(targetMessage: Message) {
        if (MediaUploadHelper.hasGalleryWritePermission(context)) {
            viewModel.saveMediaToGallery(targetMessage)
        } else {
            pendingGallerySaveMessage = targetMessage
            galleryWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    // Keep pinned to the very bottom (index 0 in reverseLayout) on open, when I send, or when near bottom
    val newestItemId = reversedTimeline.firstOrNull()?.timelineId
    val newestSenderId = (reversedTimeline.firstOrNull() as? ChatTimelineItem.MessageEntry)?.message?.senderId
    LaunchedEffect(newestItemId) {
        if (newestItemId != null && !uiState.isLoadingOlder) {
            val sentByMe = newestSenderId == viewModel.myUserId
            if (sentByMe || listState.firstVisibleItemIndex <= 3) {
                listState.scrollToItem(0)
            }
        }
    }

    // Trigger cursor pagination when user scrolls up toward the oldest messages
    val shouldLoadOlder by remember {
        derivedStateOf {
            val totalCount = listState.layoutInfo.totalItemsCount
            val lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalCount > 0 &&
                lastVisibleIndex >= (totalCount - 3).coerceAtLeast(0) &&
                messages.isNotEmpty() &&
                uiState.hasMoreOlder &&
                !uiState.isLoadingOlder
        }
    }
    LaunchedEffect(shouldLoadOlder) {
        if (shouldLoadOlder) {
            viewModel.loadOlderMessages()
        }
    }

    LaunchedEffect(uiState.infoToast) {
        uiState.infoToast?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }

    if (showMicRationale) {
        AlertDialog(
            onDismissRequest = { showMicRationale = false },
            title = { Text(stringResource(R.string.attach_voice)) },
            text = { Text(stringResource(R.string.perm_mic_rationale)) },
            confirmButton = {
                TextButton(onClick = {
                    showMicRationale = false
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) {
                    Text(stringResource(R.string.action_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicRationale = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    uiState.pendingMediaPreviewUri?.let { previewUri ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissMediaPreview() },
            title = {
                Text(
                    if (uiState.pendingMediaIsVideo) stringResource(R.string.attach_video)
                    else stringResource(R.string.attach_image)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val videoPreviewThumb by produceState<File?>(
                        initialValue = null,
                        key1 = previewUri,
                        key2 = uiState.pendingMediaIsVideo
                    ) {
                        value = if (uiState.pendingMediaIsVideo) {
                            MediaUploadHelper.getOrExtractVideoThumbnailFromUri(context, previewUri)
                        } else {
                            null
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 150.dp, max = 280.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (uiState.pendingMediaIsVideo) Color.Black.copy(alpha = 0.88f)
                                else Color.Transparent
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!uiState.pendingMediaIsVideo) {
                            AsyncImage(
                                model = previewUri,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            if (videoPreviewThumb != null) {
                                AsyncImage(
                                    model = videoPreviewThumb,
                                    contentDescription = stringResource(R.string.attach_video),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = Color.White.copy(alpha = 0.7f),
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.6f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.attach_video),
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = previewCaption,
                        onValueChange = { previewCaption = it },
                        placeholder = { Text(stringResource(R.string.hint_type_message)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cap = previewCaption
                    previewCaption = ""
                    viewModel.confirmAndSendPendingMedia(cap)
                }) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    previewCaption = ""
                    viewModel.dismissMediaPreview()
                }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    dangerousFileConfirmMessage?.let { msg ->
        val filename = msg.media?.originalFilename ?: "file"
        val isApk = MediaUploadHelper.isApkFile(filename, msg.media?.mimeType)
        val ext = filename.substringAfterLast('.', "").uppercase()
        AlertDialog(
            onDismissRequest = { dangerousFileConfirmMessage = null },
            title = { Text(stringResource(R.string.dangerous_file_title)) },
            text = { Text(stringResource(R.string.dangerous_file_warning, filename, ext)) },
            confirmButton = {
                TextButton(onClick = {
                    dangerousFileConfirmMessage = null
                    viewModel.downloadAndOpenFile(msg)
                }) {
                    Text(
                        stringResource(
                            if (isApk) R.string.action_download_apk else R.string.action_download_open
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { dangerousFileConfirmMessage = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    suspiciousLinkWarning?.let { warningResult ->
        LinkOpenWarningDialog(
            result = warningResult,
            onConfirmOpen = {
                val targetUrl = warningResult.normalizedUrl
                suspiciousLinkWarning = null
                LinkAndPhoneSafetyHelper.openSafeBrowser(context, targetUrl)
            },
            onDismiss = { suspiciousLinkWarning = null }
        )
    }

    dialPhoneConfirm?.let { phoneNumber ->
        DialPhoneConfirmDialog(
            phoneNumber = phoneNumber,
            onConfirm = {
                dialPhoneConfirm = null
                LinkAndPhoneSafetyHelper.openDialPad(context, phoneNumber)
            },
            onDismiss = { dialPhoneConfirm = null }
        )
    }

    if (showSharedMediaGallery) {
        SharedMediaGalleryDialog(
            messages = messages,
            networkModule = networkModule,
            language = language,
            onOpenMedia = { msg ->
                val media = msg.media ?: return@SharedMediaGalleryDialog
                onOpenMediaViewer(
                    msg.id,
                    media.id,
                    media.mimeType,
                    media.originalFilename,
                    msg.type == MessageType.VIDEO,
                    msg.senderId == viewModel.myUserId
                )
            },
            onOpenFile = { msg ->
                val media = msg.media ?: return@SharedMediaGalleryDialog
                if (MediaUploadHelper.isDangerousFile(media.originalFilename)) {
                    dangerousFileConfirmMessage = msg
                } else {
                    viewModel.downloadAndOpenFile(msg)
                }
            },
            onOpenUrl = { clickedUrl ->
                val checked = LinkAndPhoneSafetyHelper.analyzeUrl(
                    clickedUrl,
                    isBengali = language == AppLanguage.BENGALI
                )
                if (checked.level == LinkSafetyLevel.SAFE && checked.isValidWebUrl) {
                    LinkAndPhoneSafetyHelper.openSafeBrowser(context, checked.normalizedUrl)
                } else {
                    suspiciousLinkWarning = checked
                }
            },
            onDismiss = { showSharedMediaGallery = false }
        )
    }

    if (showWallpaperPicker) {
        val savedOfflineWallpapers = remember(uiState.activeWallpaperLocalPath, uiState.sharedSettings.wallpaperId) {
            viewModel.getSavedOfflineWallpapers()
        }
        ChatWallpaperPickerDialog(
            selectedWallpaperId = uiState.sharedSettings.wallpaperId,
            currentDim = uiState.sharedSettings.wallpaperDim,
            currentBlurDp = uiState.sharedSettings.wallpaperBlurDp,
            isOnline = isOnline,
            isSaving = uiState.isSavingWallpaper,
            savedOfflineWallpapers = savedOfflineWallpapers,
            networkModule = networkModule,
            onFetchCategories = viewModel::fetchNexWallCategories,
            onFetchWallpapers = viewModel::fetchNexWallWallpapers,
            onDimChange = viewModel::setWallpaperDim,
            onBlurChange = viewModel::setWallpaperBlur,
            onPickFromLocalStorage = {
                wallpaperPhotoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onApplySystemWallpaper = { selection, target, onDone ->
                viewModel.applySystemWallpaper(selection, target, onDone)
            },
            onDownloadWallpaper = { selection, target, onDone ->
                viewModel.downloadWallpaper(selection, target, onDone)
            },
            onSelectWallpaper = { wallpaperId, imageUrl, title ->
                viewModel.setSharedWallpaper(wallpaperId, imageUrl, title)
                showWallpaperPicker = false
            },
            onDismiss = { showWallpaperPicker = false }
        )
    }

    if (showDisappearingDialog) {
        DisappearingMessagesDialog(
            currentSeconds = uiState.sharedSettings.disappearingSeconds,
            onSelectSeconds = { seconds -> viewModel.setLocalDisappearingSeconds(seconds) },
            onDismiss = { showDisappearingDialog = false }
        )
    }

    selectedMessageForDetails?.let { msg ->
        val saveHandler: (() -> Unit)? = when {
            (msg.type == MessageType.IMAGE || msg.type == MessageType.VIDEO) && msg.deletedForAllAtMs == null -> {
                { triggerSaveToGallery(msg) }
            }
            msg.media != null && msg.type != MessageType.VOICE && msg.type != MessageType.AUDIO && msg.deletedForAllAtMs == null -> {
                {
                    if (MediaUploadHelper.isDangerousFile(msg.media.originalFilename)) {
                        dangerousFileConfirmMessage = msg
                    } else {
                        viewModel.downloadAndOpenFile(msg)
                    }
                }
            }
            else -> null
        }
        MessageDetailsSheet(
            message = msg,
            isMine = msg.senderId == viewModel.myUserId,
            language = language,
            onReply = { viewModel.startReply(msg) },
            onCopy = { viewModel.copyMessage(msg) },
            onShare = { viewModel.shareMessage(msg) },
            onSaveMedia = saveHandler,
            onRetry = { viewModel.retryMessage(msg) },
            onDeleteForMe = { viewModel.deleteMessageForMe(msg.id) },
            onDeleteForEveryone = { viewModel.deleteMessageForEveryone(msg.id) },
            onReportClick = { messagePendingReport = msg },
            onDismiss = { selectedMessageForDetails = null }
        )
    }

    messagePendingReport?.let { msg ->
        ReportMessageDialog(
            messageId = msg.id,
            onDismiss = { messagePendingReport = null },
            onSubmit = { reason, details ->
                messagePendingReport = null
                viewModel.report(msg.id, reason, details)
            }
        )
    }

    selectedCallForActions?.let { call ->
        val blocked = conversation?.isBlockedByMe == true || conversation?.hasBlockedMe == true
        AlertDialog(
            onDismissRequest = { selectedCallForActions = null },
            title = { Text(stringResource(R.string.call_history_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!blocked) {
                        TextButton(
                            onClick = {
                                selectedCallForActions = null
                                if (call.isVideo) onStartVideoCall() else onStartAudioCall()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("call_option_callback")
                        ) {
                            Text(
                                text = stringResource(R.string.call_timeline_callback),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            selectedCallForActions = null
                            viewModel.toggleCallSelection(call.callId)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call_option_select_multiple")
                    ) {
                        Text(
                            text = stringResource(R.string.call_select_multiple),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    HorizontalDivider()
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            selectedCallForActions = null
                            callConfirmDeleteOne = call
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call_option_delete_one")
                    ) {
                        Text(
                            text = stringResource(R.string.call_delete_one),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            selectedCallForActions = null
                            showConfirmClearAllCalls = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call_option_clear_all")
                    ) {
                        Text(
                            text = stringResource(R.string.call_clear_all),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { selectedCallForActions = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    callConfirmDeleteOne?.let { targetCall ->
        AlertDialog(
            onDismissRequest = { callConfirmDeleteOne = null },
            title = { Text(stringResource(R.string.call_delete_one_confirm_title)) },
            text = { Text(stringResource(R.string.call_delete_one_confirm_body)) },
            confirmButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        callConfirmDeleteOne = null
                        viewModel.deleteCallRecord(targetCall.callId)
                    },
                    modifier = Modifier.testTag("confirm_delete_call_one_button")
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { callConfirmDeleteOne = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showConfirmDeleteSelectedCalls) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteSelectedCalls = false },
            title = { Text(stringResource(R.string.call_delete_batch_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.call_delete_batch_confirm_body,
                        uiState.selectedCallIds.size
                    )
                )
            },
            confirmButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showConfirmDeleteSelectedCalls = false
                        viewModel.deleteSelectedCallRecords()
                    },
                    modifier = Modifier.testTag("confirm_delete_call_batch_button")
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteSelectedCalls = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showConfirmClearAllCalls) {
        AlertDialog(
            onDismissRequest = { showConfirmClearAllCalls = false },
            title = { Text(stringResource(R.string.call_clear_all_confirm_title)) },
            text = { Text(stringResource(R.string.call_clear_all_confirm_body)) },
            confirmButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showConfirmClearAllCalls = false
                        viewModel.clearAllCallHistory()
                    },
                    modifier = Modifier.testTag("confirm_clear_all_calls_button")
                ) {
                    Text(stringResource(R.string.call_clear_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmClearAllCalls = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val peerName = conversation?.peerDisplayName ?: initialPeerName
    val isBlockedByMe = conversation?.isBlockedByMe == true
    val hasBlockedMe = conversation?.hasBlockedMe == true

    Scaffold(
        modifier = Modifier.pointerInput(viewModel.isPrivate) {
            if (viewModel.isPrivate) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                        viewModel.touchPrivateActivity()
                    }
                }
            }
        },
        topBar = {
            if (showSearchBar) {
                ChatSearchTopBar(
                    query = searchQuery,
                    matchCount = searchMatchIds.size,
                    activeMatchIndex = clampedMatchIndex,
                    onQueryChange = {
                        searchQuery = it
                        activeSearchMatchIndex = 0
                    },
                    onPrevMatch = {
                        if (searchMatchIds.isNotEmpty()) {
                            activeSearchMatchIndex = if (clampedMatchIndex + 1 >= searchMatchIds.size) 0 else clampedMatchIndex + 1
                        }
                    },
                    onNextMatch = {
                        if (searchMatchIds.isNotEmpty()) {
                            activeSearchMatchIndex = if (clampedMatchIndex - 1 < 0) searchMatchIds.lastIndex else clampedMatchIndex - 1
                        }
                    },
                    onClose = {
                        showSearchBar = false
                        searchQuery = ""
                        activeSearchMatchIndex = 0
                    }
                )
            } else if (uiState.selectedCallIds.isNotEmpty()) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = { viewModel.exitCallSelectionMode() },
                            modifier = Modifier.testTag("chat_call_selection_close")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_cancel)
                            )
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(
                                R.string.call_selected_count,
                                uiState.selectedCallIds.size
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.selectAllPeerCalls() },
                            modifier = Modifier.testTag("chat_call_select_all")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SelectAll,
                                contentDescription = stringResource(R.string.call_select_all)
                            )
                        }
                        IconButton(
                            onClick = { showConfirmDeleteSelectedCalls = true },
                            modifier = Modifier.testTag("chat_call_delete_selected")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.call_delete_selected),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                        IconButton(
                            onClick = { showConfirmClearAllCalls = true },
                            modifier = Modifier.testTag("chat_call_clear_all")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = stringResource(R.string.call_clear_all),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                )
            } else {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_detail_back")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(
                            displayName = peerName,
                            avatarMediaId = conversation?.peerAvatarMediaId,
                            networkModule = networkModule,
                            size = 38.dp,
                            isOnline = conversation?.peerIsOnline == true,
                            showOfflineDot = conversation != null
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (viewModel.isPrivate) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = stringResource(R.string.private_chat_title),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Text(
                                    text = peerName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val peerIsOnline = conversation?.peerIsOnline == true
                            val subtitle = when {
                                uiState.isPeerTyping -> stringResource(R.string.status_typing)
                                peerIsOnline -> stringResource(R.string.status_online)
                                conversation?.peerLastSeenMs != null -> stringResource(
                                    R.string.status_user_offline_last_seen,
                                    DateTimeFormatters.formatChatListTime(
                                        context,
                                        conversation!!.peerLastSeenMs!!,
                                        language
                                    )
                                )
                                conversation != null -> stringResource(R.string.status_user_offline)
                                else -> ""
                            }
                            if (subtitle.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (!uiState.isPeerTyping && conversation != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (peerIsOnline) OnlineGreen
                                                    else MaterialTheme.colorScheme.outline
                                                )
                                        )
                                    }
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (uiState.isPeerTyping || peerIsOnline) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Normal
                                        },
                                        color = when {
                                            uiState.isPeerTyping -> MaterialTheme.colorScheme.primary
                                            peerIsOnline -> OnlineGreen
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    if (!viewModel.isPrivate) {
                        IconButton(
                            onClick = onStartAudioCall,
                            enabled = !isBlockedByMe && !hasBlockedMe,
                            modifier = Modifier.testTag("chat_audio_call_button")
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = stringResource(R.string.call_audio))
                        }
                        IconButton(
                            onClick = onStartVideoCall,
                            enabled = !isBlockedByMe && !hasBlockedMe,
                            modifier = Modifier.testTag("chat_video_call_button")
                        ) {
                            Icon(Icons.Rounded.Videocam, contentDescription = stringResource(R.string.call_video))
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showConversationMenu = true },
                            modifier = Modifier.testTag("chat_safety_menu_button")
                        ) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.chat_options_desc))
                        }
                        val activeConv = conversation ?: com.mychattingpro.domain.models.Conversation(
                            id = viewModel.conversationId,
                            type = "direct",
                            peerUserId = viewModel.peerUserId,
                            peerDisplayName = peerName,
                            peerAvatarMediaId = null,
                            peerAbout = "",
                            peerIsOnline = false,
                            peerLastSeenMs = null,
                            isBlockedByMe = false,
                            hasBlockedMe = false,
                            lastMessageId = null,
                            lastMessagePreview = null,
                            lastMessageType = null,
                            lastMessageSenderId = null,
                            lastMessageAtMs = null,
                            unreadCount = 0,
                            updatedAtMs = 0L,
                            isPrivate = viewModel.isPrivate
                        )
                        ConversationActionsDropdownMenu(
                            expanded = showConversationMenu,
                            conversation = activeConv,
                            controller = menuController,
                            callbacks = menuCallbacks,
                            onDismiss = { showConversationMenu = false },
                            isPrivate = viewModel.isPrivate
                        )
                    }
                }
            )
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                val activeErrorMessage = uiState.error?.toLocalizedMessage(context) ?: voiceState.error
                if (activeErrorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = activeErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = viewModel::clearError, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                if (isBlockedByMe || hasBlockedMe) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isBlockedByMe) {
                                stringResource(R.string.blocked_banner)
                            } else {
                                stringResource(R.string.blocked_interaction_unavailable)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    uiState.replyingToMessage?.let { replyTarget ->
                        ReplyComposerPreviewBar(
                            target = replyTarget,
                            isMineTarget = replyTarget.senderId == viewModel.myUserId,
                            peerName = peerName,
                            onCancel = viewModel::cancelReply
                        )
                    }
                    if (voiceState.isRecording || voiceState.recordedFile != null) {
                        VoiceRecordingBar(
                            isRecording = voiceState.isRecording,
                            elapsedMs = voiceState.elapsedMs,
                            isPlayingPreview = voiceState.isPreviewPlaying,
                            onStop = { viewModel.voiceRecorder.stopRecording() },
                            onCancel = { viewModel.voiceRecorder.cancelRecording() },
                            onTogglePreview = { viewModel.voiceRecorder.togglePreviewPlayback() },
                            onSend = { viewModel.sendRecordedVoiceNote() }
                        )
                    } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box {
                            IconButton(
                                onClick = { showAttachmentMenu = true },
                                modifier = Modifier.testTag("chat_attach_button")
                            ) {
                                Icon(Icons.Rounded.AttachFile, contentDescription = stringResource(R.string.attach_file))
                            }
                            com.mychattingpro.features.common.ReliableMenuDialog(
                                expanded = showAttachmentMenu,
                                onDismissRequest = { showAttachmentMenu = false },
                                alignment = Alignment.BottomStart,
                                outerPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 76.dp, top = 48.dp)
                            ) {
                                com.mychattingpro.features.common.ReliableMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                                    text = { Text(stringResource(R.string.attach_image)) },
                                    onClick = {
                                        showAttachmentMenu = false
                                        imagePicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                                com.mychattingpro.features.common.ReliableMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Videocam, contentDescription = null) },
                                    text = { Text(stringResource(R.string.attach_video)) },
                                    onClick = {
                                        showAttachmentMenu = false
                                        videoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                        )
                                    }
                                )
                                com.mychattingpro.features.common.ReliableMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.InsertDriveFile, contentDescription = null) },
                                    text = { Text(stringResource(R.string.attach_file)) },
                                    onClick = {
                                        showAttachmentMenu = false
                                        filePicker.launch(arrayOf("*/*"))
                                    }
                                )
                                com.mychattingpro.features.common.ReliableMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Android, contentDescription = null) },
                                    text = { Text(stringResource(R.string.attach_apk)) },
                                    onClick = {
                                        showAttachmentMenu = false
                                        filePicker.launch(
                                            arrayOf(
                                                "application/vnd.android.package-archive",
                                                "application/octet-stream",
                                                "*/*"
                                            )
                                        )
                                    }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = uiState.composerText,
                            onValueChange = viewModel::updateComposerText,
                            placeholder = { Text(stringResource(R.string.hint_type_message)) },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(composerFocusRequester)
                                .testTag("chat_message_input")
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        if (uiState.composerText.isNotBlank()) {
                            FilledIconButton(
                                onClick = viewModel::sendTextMessage,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("chat_send_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.action_send))
                            }
                        } else {
                            FilledIconButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        viewModel.voiceRecorder.startRecording()
                                    } else {
                                        showMicRationale = true
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("chat_voice_record_button")
                            ) {
                                Icon(Icons.Rounded.Mic, contentDescription = stringResource(R.string.attach_voice))
                            }
                        }
                    }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NetworkStatusBanner(isOnline = isOnline, socketState = socketState)

            if (uiState.sharedSettings.disappearingSeconds > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                R.string.disappearing_active_banner,
                                ChatSharedSettings.timerLabel(context, uiState.sharedSettings.disappearingSeconds)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
            ) {
                val blurDp = uiState.sharedSettings.wallpaperBlurDp.coerceIn(0f, 18f)
                val wallpaperBlurModifier = if (blurDp > 0.25f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Modifier.blur(
                        radius = blurDp.dp,
                        edgeTreatment = BlurredEdgeTreatment.Rectangle
                    )
                } else {
                    Modifier
                }
                val offlineFallbackVeil = if (blurDp > 0.25f && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    (blurDp / 18f) * 0.24f
                } else {
                    0f
                }
                val localWallpaperFile = remember(uiState.activeWallpaperLocalPath) {
                    uiState.activeWallpaperLocalPath
                        ?.let { File(it) }
                        ?.takeIf { it.exists() && it.length() > 1024L }
                }
                val effectivePhotoSource: Any? = localWallpaperFile ?: activeRemoteWallpaperUrl

                if (effectivePhotoSource != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(effectivePhotoSource)
                            .crossfade(true)
                            .build(),
                        imageLoader = networkModule.imageLoader,
                        contentDescription = activeWallpaperLabel,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(wallpaperBlurModifier)
                    )
                    val dimAlpha = (uiState.sharedSettings.wallpaperDim + offlineFallbackVeil).coerceIn(0f, 0.62f)
                    if (dimAlpha > 0.005f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = dimAlpha))
                        )
                    }
                } else if (activeWallpaper != null) {
                    ChatWallpaperBackground(
                        wallpaper = activeWallpaper,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(wallpaperBlurModifier)
                    )
                    val dimAlpha = ((uiState.sharedSettings.wallpaperDim - 0.08f).coerceAtLeast(0f) + offlineFallbackVeil)
                        .coerceIn(0f, 0.50f)
                    if (dimAlpha > 0.005f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = dimAlpha))
                        )
                    }
                }

                if (uiState.isLoadingInitial && timelineItems.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 10.dp,
                            bottom = if (uiState.undoDeleteMessageId != null) 72.dp else 10.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                    itemsIndexed(reversedTimeline, key = { _, item -> item.timelineId }) { index, item ->
                        val prevDay = reversedTimeline.getOrNull(index + 1)?.let {
                            DateTimeFormatters.dayBucketKey(it.timestampMs)
                        }
                        val currentDay = DateTimeFormatters.dayBucketKey(item.timestampMs)

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (prevDay != currentDay) {
                                DateSeparatorPill(
                                    label = DateTimeFormatters.formatDateSeparator(
                                        context,
                                        item.timestampMs,
                                        language
                                    ),
                                    hasWallpaper = hasActiveWallpaper
                                )
                            }

                            when (item) {
                                is ChatTimelineItem.CallEntry -> {
                                    ChatCallTimelineCard(
                                        call = item.call,
                                        isBlocked = isBlockedByMe || hasBlockedMe,
                                        isSelectionMode = uiState.selectedCallIds.isNotEmpty(),
                                        isSelected = item.call.callId in uiState.selectedCallIds,
                                        hasWallpaper = hasActiveWallpaper,
                                        language = language,
                                        onCallback = {
                                            if (item.call.isVideo) onStartVideoCall() else onStartAudioCall()
                                        },
                                        onToggleSelect = {
                                            viewModel.toggleCallSelection(item.call.callId)
                                        },
                                        onLongPress = {
                                            selectedCallForActions = item.call
                                        }
                                    )
                                }
                                is ChatTimelineItem.MessageEntry -> {
                                    val msg = item.message
                                    val isMine = msg.senderId == viewModel.myUserId
                                    val uploadProgress = uiState.uploadProgressByClientId[msg.clientMessageId]
                                    val repliedMessage = msg.replyToMessageId?.let { messagesById[it] }
                                    val isAudioActive = uiState.activeAudioMessageId == msg.id
                                    val isAudioPlaying = isAudioActive && uiState.isAudioPlaying
                                    val isAudioLoading = isAudioActive && uiState.isAudioLoading
                                    val audioPositionMs = if (isAudioActive) uiState.audioPositionMs else 0L
                                    val audioDurationMs = if (isAudioActive && uiState.audioDurationMs > 0L) {
                                        uiState.audioDurationMs
                                    } else {
                                        msg.media?.durationMs ?: 0L
                                    }
                                    val hasAudioError = uiState.audioErrorMessageId == msg.id
                                    MessageBubble(
                                        message = msg,
                                        repliedMessage = repliedMessage,
                                        myUserId = viewModel.myUserId,
                                        peerName = peerName,
                                        peerAvatarMediaId = conversation?.peerAvatarMediaId,
                                        isMine = isMine,
                                        isPhoneOnline = isOnline,
                                        canSwipeToReply = msg.deletedForAllAtMs == null && !isBlockedByMe && !hasBlockedMe,
                                        language = language,
                                        networkModule = networkModule,
                                        uploadProgress = uploadProgress,
                                        isAudioActive = isAudioActive,
                                        isAudioPlaying = isAudioPlaying,
                                        isAudioLoading = isAudioLoading,
                                        audioPositionMs = audioPositionMs,
                                        audioDurationMs = audioDurationMs,
                                        audioPlaybackSpeed = uiState.audioPlaybackSpeed,
                                        hasAudioError = hasAudioError,
                                        isHighlighted = highlightedMessageId == msg.id,
                                        hasWallpaper = hasActiveWallpaper,
                                        isDownloading = uiState.downloadingMessageId == msg.id,
                                        onCycleAudioSpeed = viewModel::cycleAudioPlaybackSpeed,
                                        onLongPress = { selectedMessageForDetails = msg },
                                        onSwipeReply = {
                                            viewModel.startReply(msg)
                                            if (!voiceState.isRecording && voiceState.recordedFile == null) {
                                                runCatching { composerFocusRequester.requestFocus() }
                                            }
                                        },
                                        onClickQuotedReply = {
                                            val targetIdx = msg.replyToMessageId?.let { messageIndexById[it] }
                                            if (targetIdx != null) {
                                                scrollScope.launch { listState.animateScrollToItem(targetIdx) }
                                            }
                                        },
                                        onRetry = { viewModel.retryMessage(msg) },
                                        onCancelUpload = { viewModel.cancelUpload(msg.clientMessageId) },
                                        onSeekAudio = { posMs -> viewModel.seekVoiceMessage(msg.id, posMs) },
                                        onLoadVideoThumbnail = { videoMsg -> viewModel.loadVideoThumbnail(videoMsg) },
                                        onOpenMedia = {
                                            if (msg.type == MessageType.VOICE || msg.type == MessageType.AUDIO) {
                                                viewModel.toggleVoiceMessagePlayback(msg)
                                                return@MessageBubble
                                            }
                                            val media = msg.media ?: return@MessageBubble
                                            if (msg.type == MessageType.IMAGE || msg.type == MessageType.VIDEO) {
                                                onOpenMediaViewer(
                                                    msg.id,
                                                    media.id,
                                                    media.mimeType,
                                                    media.originalFilename,
                                                    msg.type == MessageType.VIDEO,
                                                    isMine
                                                )
                                            } else {
                                                if (MediaUploadHelper.isDangerousFile(media.originalFilename)) {
                                                    dangerousFileConfirmMessage = msg
                                                } else {
                                                    viewModel.downloadAndOpenFile(msg)
                                                }
                                            }
                                        },
                                        onUrlClick = { clickedUrl ->
                                            val checked = LinkAndPhoneSafetyHelper.analyzeUrl(
                                                clickedUrl,
                                                isBengali = language == AppLanguage.BENGALI
                                            )
                                            if (checked.level == LinkSafetyLevel.SAFE && checked.isValidWebUrl) {
                                                LinkAndPhoneSafetyHelper.openSafeBrowser(context, checked.normalizedUrl)
                                            } else {
                                                suspiciousLinkWarning = checked
                                            }
                                        },
                                        onPhoneClick = { phoneNumber ->
                                            dialPhoneConfirm = phoneNumber
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.isLoadingOlder) {
                        item(key = "loading_older") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                    }
                }

                if (uiState.undoDeleteMessageId != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.inverseSurface,
                        shape = RoundedCornerShape(14.dp),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .fillMaxWidth()
                            .widthIn(max = 460.dp)
                            .testTag("undo_delete_bar")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.msg_deleted_undo_prompt),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = viewModel::undoPendingDeleteForMe,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("undo_delete_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.action_undo),
                                    color = MaterialTheme.colorScheme.inversePrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatCallTimelineCard(
    call: CallHistoryItem,
    isBlocked: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    hasWallpaper: Boolean = false,
    language: AppLanguage,
    onCallback: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit
) {
    val isMissedOrRejected = call.status == "missed" || call.status == "rejected" || call.status == "ringing"
    val isIncoming = call.direction == "incoming"
    val alignEnd = !isIncoming

    val titleRes = when {
        call.status == "missed" || (isIncoming && call.status == "ringing") ->
            if (call.isVideo) R.string.call_timeline_missed_video else R.string.call_timeline_missed_audio
        isIncoming ->
            if (call.isVideo) R.string.call_timeline_incoming_video else R.string.call_timeline_incoming_audio
        else ->
            if (call.isVideo) R.string.call_timeline_outgoing_video else R.string.call_timeline_outgoing_audio
    }

    val statusText = when {
        call.durationSeconds > 0 -> DateTimeFormatters.formatDuration(call.durationSeconds.toLong())
        call.status == "rejected" -> stringResource(R.string.call_timeline_declined)
        call.status == "missed" || call.status == "ringing" -> stringResource(R.string.call_timeline_no_answer)
        else -> stringResource(R.string.call_ended)
    }

    val directionIcon = when {
        call.status == "missed" || (isIncoming && call.status == "ringing") -> Icons.AutoMirrored.Rounded.CallMissed
        call.status == "rejected" -> Icons.Rounded.CallEnd
        isIncoming -> Icons.AutoMirrored.Rounded.CallReceived
        else -> Icons.AutoMirrored.Rounded.CallMade
    }

    val accentColor = if (isMissedOrRejected) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (hasWallpaper) 0.68f else 0.72f)
        isMissedOrRejected -> MaterialTheme.colorScheme.errorContainer.copy(alpha = if (hasWallpaper) 0.62f else 0.52f)
        hasWallpaper -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.70f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = containerColor,
            shape = RoundedCornerShape(18.dp),
            border = when {
                isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                hasWallpaper -> BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f))
                else -> null
            },
            tonalElevation = if (hasWallpaper) 0.dp else 1.dp,
            modifier = Modifier
                .widthIn(min = 210.dp, max = 300.dp)
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(
                    enabled = isSelectionMode || !isBlocked,
                    onClick = {
                        if (isSelectionMode) onToggleSelect() else onCallback()
                    },
                    onLongClick = {
                        if (isSelectionMode) onToggleSelect() else onLongPress()
                    }
                )
                .testTag("chat_call_log_${call.callId}")
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = accentColor.copy(alpha = 0.14f),
                    shape = CircleShape,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = directionIcon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isMissedOrRejected) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$statusText • ${DateTimeFormatters.formatExactDateTime(call.startedAtMs, language)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isSelectionMode) {
                    IconButton(
                        onClick = onToggleSelect,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_call_log_select_${call.callId}")
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = stringResource(R.string.call_select_multiple),
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    IconButton(
                        onClick = onCallback,
                        enabled = !isBlocked,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_call_log_callback_${call.callId}")
                    ) {
                        Icon(
                            imageVector = if (call.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                            contentDescription = stringResource(R.string.call_timeline_callback),
                            tint = accentColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DateSeparatorPill(
    label: String,
    hasWallpaper: Boolean = false
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = if (hasWallpaper) {
                Color.Black.copy(alpha = 0.36f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
            },
            shape = RoundedCornerShape(50),
            border = if (hasWallpaper) BorderStroke(0.5.dp, Color.White.copy(alpha = 0.18f)) else null
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (hasWallpaper) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: Message,
    repliedMessage: Message?,
    myUserId: String?,
    peerName: String,
    peerAvatarMediaId: String?,
    isMine: Boolean,
    isPhoneOnline: Boolean,
    canSwipeToReply: Boolean,
    language: AppLanguage,
    networkModule: NetworkModule,
    uploadProgress: Float?,
    isAudioActive: Boolean,
    isAudioPlaying: Boolean,
    isAudioLoading: Boolean,
    audioPositionMs: Long,
    audioDurationMs: Long,
    audioPlaybackSpeed: Float = 1.0f,
    hasAudioError: Boolean,
    isHighlighted: Boolean = false,
    hasWallpaper: Boolean = false,
    isDownloading: Boolean,
    onCycleAudioSpeed: () -> Unit = {},
    onLongPress: () -> Unit,
    onSwipeReply: () -> Unit,
    onClickQuotedReply: () -> Unit,
    onRetry: () -> Unit,
    onCancelUpload: () -> Unit,
    onSeekAudio: (Long) -> Unit,
    onLoadVideoThumbnail: suspend (Message) -> File?,
    onOpenMedia: () -> Unit,
    onUrlClick: (String) -> Unit = {},
    onPhoneClick: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val isPureMedia = (message.type == MessageType.IMAGE || message.type == MessageType.VIDEO) &&
        message.deletedForAllAtMs == null
    val hasCaption = !message.bodyText.isNullOrBlank()
    val rawBubbleColor = when {
        isMine -> if (isDark) OutgoingBubbleDark else OutgoingBubbleLight
        else -> if (isDark) IncomingBubbleDark else IncomingBubbleLight
    }
    val bubbleColor = if (hasWallpaper) {
        val alpha = when {
            isPureMedia && !hasCaption -> 0.28f
            isPureMedia -> 0.64f
            isMine -> 0.78f
            else -> 0.76f
        }
        rawBubbleColor.copy(alpha = alpha)
    } else {
        rawBubbleColor
    }
    val bubbleContentPadding = if (hasWallpaper && isPureMedia && !hasCaption) {
        PaddingValues(horizontal = 4.dp, vertical = 4.dp)
    } else if (hasWallpaper && isPureMedia) {
        PaddingValues(start = 5.dp, end = 5.dp, top = 5.dp, bottom = 7.dp)
    } else {
        PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    }
    val contentColor = if (isMine) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurface
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val swipeScope = rememberCoroutineScope()
    val swipeOffset = remember(message.id) { Animatable(0f) }
    var triggeredHaptic by remember(message.id) { mutableStateOf(false) }

    val triggerDistancePx = with(density) { 52.dp.toPx() }
    val maxSwipePx = with(density) { 78.dp.toPx() }
    val replyProgress = (swipeOffset.value / triggerDistancePx).coerceIn(0f, 1f)
    val isReplyReady = swipeOffset.value >= triggerDistancePx

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .draggable(
                orientation = Orientation.Horizontal,
                enabled = canSwipeToReply,
                state = rememberDraggableState { delta ->
                    val current = swipeOffset.value
                    val nextRaw = if (delta > 0f && current >= triggerDistancePx) {
                        current + delta * 0.35f
                    } else {
                        current + delta
                    }
                    val clamped = nextRaw.coerceIn(0f, maxSwipePx)
                    if (clamped >= triggerDistancePx && !triggeredHaptic) {
                        triggeredHaptic = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    } else if (clamped < triggerDistancePx * 0.85f) {
                        triggeredHaptic = false
                    }
                    swipeScope.launch { swipeOffset.snapTo(clamped) }
                },
                onDragStopped = {
                    val shouldReply = swipeOffset.value >= triggerDistancePx
                    triggeredHaptic = false
                    if (shouldReply) {
                        onSwipeReply()
                    }
                    swipeScope.launch {
                        swipeOffset.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                }
            )
    ) {
        if (replyProgress > 0.04f) {
            Box(
                modifier = Modifier
                    .align(AbsoluteAlignment.CenterLeft)
                    .padding(start = 6.dp)
                    .size(34.dp)
                    .graphicsLayer {
                        val scale = 0.55f + 0.45f * replyProgress + if (isReplyReady) 0.1f else 0f
                        scaleX = scale
                        scaleY = scale
                        alpha = replyProgress
                    }
                    .clip(CircleShape)
                    .background(
                        if (isReplyReady) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Reply,
                    contentDescription = stringResource(R.string.msg_swipe_reply_cd),
                    tint = if (isReplyReady) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = swipeOffset.value },
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = if (isMine) Arrangement.End else Arrangement.spacedBy(8.dp)
            ) {
                if (!isMine) {
                    UserAvatar(
                        displayName = peerName,
                        avatarMediaId = peerAvatarMediaId,
                        networkModule = networkModule,
                        size = 30.dp,
                        isOnline = false,
                        showOfflineDot = false,
                        enablePreviewOnTap = false
                    )
                }
                Surface(
                    color = bubbleColor,
                    shape = RoundedCornerShape(
                        topStart = if (isMine) 18.dp else 4.dp,
                        topEnd = 18.dp,
                        bottomStart = 18.dp,
                        bottomEnd = if (isMine) 4.dp else 18.dp
                    ),
                    tonalElevation = if (isMine || hasWallpaper) 0.dp else 2.dp,
                    shadowElevation = if (hasWallpaper) 0.dp else 1.dp,
                    border = when {
                        isHighlighted -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        hasWallpaper && !(isPureMedia && !hasCaption) -> BorderStroke(
                            0.75.dp,
                            Color.White.copy(alpha = if (isMine) 0.22f else 0.30f)
                        )
                        else -> null
                    },
                    modifier = Modifier
                        .widthIn(max = if (isMine) 310.dp else 274.dp)
                        .combinedClickable(
                            onClick = {
                                val canPlayLocalAudio =
                                    (message.type == MessageType.VOICE || message.type == MessageType.AUDIO) &&
                                        !message.localUri.isNullOrBlank()
                                if ((message.media != null || canPlayLocalAudio) && message.deletedForAllAtMs == null) {
                                    onOpenMedia()
                                }
                            },
                            onLongClick = onLongPress
                        )
                        .testTag("message_bubble_${message.id}")
                ) {
            Column(modifier = Modifier.padding(bubbleContentPadding)) {
                if (message.deletedForAllAtMs != null) {
                    Text(
                        text = stringResource(R.string.msg_deleted_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.7f)
                    )
                } else {
                    if (message.replyToMessageId != null) {
                        val quotedSender = when {
                            repliedMessage == null -> peerName
                            repliedMessage.senderId == myUserId -> stringResource(R.string.reply_to_you)
                            else -> peerName
                        }
                        val quotedPreview = when {
                            repliedMessage == null -> stringResource(R.string.reply_original_unavailable)
                            repliedMessage.deletedForAllAtMs != null -> stringResource(R.string.msg_deleted_placeholder)
                            !repliedMessage.bodyText.isNullOrBlank() -> repliedMessage.bodyText
                            repliedMessage.type == MessageType.IMAGE -> stringResource(R.string.reply_quoted_photo)
                            repliedMessage.type == MessageType.VIDEO -> stringResource(R.string.reply_quoted_video)
                            repliedMessage.type == MessageType.VOICE -> stringResource(R.string.reply_quoted_voice)
                            repliedMessage.type == MessageType.AUDIO -> stringResource(R.string.reply_quoted_audio)
                            repliedMessage.type == MessageType.FILE -> repliedMessage.media?.originalFilename ?: stringResource(R.string.reply_quoted_file)
                            else -> stringResource(R.string.reply_original_unavailable)
                        }
                        Surface(
                            color = if (isMine) {
                                androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .combinedClickable(
                                    onClick = { if (repliedMessage != null) onClickQuotedReply() },
                                    onLongClick = onLongPress
                                )
                                .testTag("quoted_reply_${message.id}")
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (isMine) ReadTickCyan else MaterialTheme.colorScheme.primary
                                        )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = quotedSender,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isMine) ReadTickCyan else MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = quotedPreview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = contentColor.copy(alpha = 0.85f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    when (message.type) {
                        MessageType.IMAGE -> {
                            val mediaId = message.media?.id
                            val localImageFile = remember(mediaId, message.localUri) {
                                com.mychattingpro.core.common.OfflineMediaCache.findImageFile(
                                    context = context,
                                    mediaId = mediaId,
                                    localUri = message.localUri
                                )
                            }
                            val imageModel: Any? = localImageFile
                                ?: mediaId?.let { networkModule.mediaContentUrl(it) }
                                ?: message.localUri
                            val aspectRatio = MediaUploadHelper.computeBubbleAspectRatio(
                                message.media?.width,
                                message.media?.height
                            )
                            val imageModifier = if (aspectRatio != null) {
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(aspectRatio)
                                    .clip(RoundedCornerShape(12.dp))
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 320.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            }
                            if (imageModel != null) {
                                val stableKey = mediaId?.let { "media_$it" }
                                SubcomposeAsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(imageModel)
                                        .apply {
                                            if (stableKey != null && localImageFile == null) {
                                                diskCacheKey(stableKey)
                                                memoryCacheKey(stableKey)
                                            }
                                        }
                                        .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                                        .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                                        .crossfade(true)
                                        .build(),
                                    imageLoader = networkModule.imageLoader,
                                    contentDescription = message.media?.originalFilename ?: stringResource(R.string.reply_quoted_photo),
                                    contentScale = ContentScale.Fit,
                                    loading = {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(160.dp)
                                                .background(Color.Black.copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                color = contentColor,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    },
                                    error = {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(130.dp)
                                                .background(Color.Black.copy(alpha = 0.18f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ErrorOutline,
                                                    contentDescription = null,
                                                    tint = contentColor.copy(alpha = 0.85f)
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = stringResource(R.string.media_load_error),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = contentColor.copy(alpha = 0.85f)
                                                )
                                            }
                                        }
                                    },
                                    modifier = imageModifier
                                )
                            }
                            if (!message.bodyText.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                InteractiveMessageText(
                                    text = message.bodyText,
                                    color = contentColor,
                                    linkColor = if (isMine) ReadTickCyan else MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    onUrlClick = onUrlClick,
                                    onPhoneClick = onPhoneClick,
                                    onLongClick = onLongPress
                                )
                            }
                        }

                        MessageType.VIDEO -> {
                            val thumbFile by produceState<File?>(
                                initialValue = null,
                                key1 = message.id,
                                key2 = message.media?.id,
                                key3 = message.localUri
                            ) {
                                value = onLoadVideoThumbnail(message)
                            }
                            val aspectRatio = MediaUploadHelper.computeBubbleAspectRatio(
                                message.media?.width,
                                message.media?.height
                            ) ?: (16f / 9f)
                            val durationLabel = message.media?.durationMs
                                ?.takeIf { it > 0L }
                                ?.let { DateTimeFormatters.formatDuration(it / 1000L) }
                            val sizeLabel = message.media?.sizeBytes?.let { MediaUploadHelper.formatFileSize(it) }
                            val metaText = listOfNotNull(durationLabel, sizeLabel).joinToString(" • ")

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(aspectRatio)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.85f))
                            ) {
                                if (thumbFile != null) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(thumbFile)
                                            .crossfade(true)
                                            .build(),
                                        imageLoader = networkModule.imageLoader,
                                        contentDescription = message.media?.originalFilename
                                            ?: stringResource(R.string.attach_video),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color.Transparent,
                                                    Color.Black.copy(alpha = 0.72f)
                                                )
                                            )
                                        )
                                )
                                Surface(
                                    color = Color.Black.copy(alpha = 0.6f),
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .size(52.dp)
                                        .align(Alignment.Center)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = stringResource(R.string.attach_video),
                                            tint = Color.White,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Videocam,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.9f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = metaText.ifBlank {
                                            message.media?.originalFilename ?: stringResource(R.string.attach_video)
                                        },
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (!message.bodyText.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                InteractiveMessageText(
                                    text = message.bodyText,
                                    color = contentColor,
                                    linkColor = if (isMine) ReadTickCyan else MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    onUrlClick = onUrlClick,
                                    onPhoneClick = onPhoneClick,
                                    onLongClick = onLongPress
                                )
                            }
                        }

                        MessageType.VOICE, MessageType.AUDIO -> {
                            val totalMs = audioDurationMs.coerceAtLeast(0L)
                            val posMs = if (isAudioActive) audioPositionMs.coerceIn(0L, totalMs.coerceAtLeast(1L)) else 0L
                            val sliderMax = totalMs.coerceAtLeast(1L).toFloat()
                            val sliderValue = posMs.toFloat().coerceIn(0f, sliderMax)
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                ) {
                                    IconButton(
                                        onClick = onOpenMedia,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .testTag("voice_play_button_${message.id}")
                                    ) {
                                        if (isAudioLoading) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.dp,
                                                color = contentColor
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (isAudioPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = stringResource(R.string.attach_voice),
                                                tint = contentColor
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (message.type == MessageType.VOICE) stringResource(R.string.attach_voice)
                                            else (message.media?.originalFilename ?: stringResource(R.string.reply_quoted_audio)),
                                            color = contentColor,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Slider(
                                            value = sliderValue,
                                            onValueChange = { nextPos -> onSeekAudio(nextPos.toLong()) },
                                            valueRange = 0f..sliderMax,
                                            enabled = isAudioActive && !isAudioLoading && totalMs > 0L,
                                            colors = SliderDefaults.colors(
                                                thumbColor = contentColor,
                                                activeTrackColor = contentColor,
                                                inactiveTrackColor = contentColor.copy(alpha = 0.28f),
                                                disabledThumbColor = contentColor.copy(alpha = 0.65f),
                                                disabledActiveTrackColor = contentColor.copy(alpha = 0.55f),
                                                disabledInactiveTrackColor = contentColor.copy(alpha = 0.22f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(26.dp)
                                                .testTag("voice_seek_slider_${message.id}")
                                        )
                                        val timeLabel = when {
                                            isAudioLoading -> stringResource(R.string.voice_loading)
                                            totalMs > 0L -> "${DateTimeFormatters.formatDuration(posMs / 1000L)} / ${DateTimeFormatters.formatDuration(totalMs / 1000L)}"
                                            else -> DateTimeFormatters.formatDuration(posMs / 1000L)
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = if (hasAudioError) stringResource(R.string.voice_play_error) else timeLabel,
                                                color = if (hasAudioError) MaterialTheme.colorScheme.errorContainer else contentColor.copy(alpha = 0.8f),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                            val speedLabel = when {
                                                audioPlaybackSpeed < 1.25f -> "1x"
                                                audioPlaybackSpeed < 1.75f -> "1.5x"
                                                else -> "2x"
                                            }
                                            Surface(
                                                color = contentColor.copy(alpha = 0.16f),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable(onClick = onCycleAudioSpeed)
                                                    .testTag("voice_speed_button_${message.id}")
                                            ) {
                                                Text(
                                                    text = speedLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = contentColor,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        MessageType.FILE -> {
                            val media = message.media
                            val isApk = media != null && MediaUploadHelper.isApkFile(media.originalFilename, media.mimeType)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(vertical = 4.dp)
                            ) {
                                Surface(
                                    color = if (isApk) {
                                        OnlineGreen.copy(alpha = if (isMine) 0.25f else 0.16f)
                                    } else {
                                        contentColor.copy(alpha = 0.12f)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isApk) Icons.Rounded.Android else Icons.Rounded.InsertDriveFile,
                                            contentDescription = null,
                                            tint = if (isApk && !isMine) OnlineGreen else contentColor,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = media?.originalFilename ?: stringResource(R.string.reply_quoted_file),
                                        color = contentColor,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sizeLabel = media?.sizeBytes?.let { MediaUploadHelper.formatFileSize(it) }.orEmpty()
                                    val extLabel = media?.originalFilename?.substringAfterLast('.', "")?.uppercase().orEmpty()
                                        .ifBlank { if (isApk) "APK" else "" }
                                    Text(
                                        text = listOf(extLabel, sizeLabel).filter { it.isNotBlank() }.joinToString(" • "),
                                        color = contentColor.copy(alpha = 0.78f),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                if (isDownloading) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = contentColor)
                                } else {
                                    Icon(Icons.Rounded.Download, contentDescription = null, tint = contentColor)
                                }
                            }
                        }

                        else -> {
                            InteractiveMessageText(
                                text = message.bodyText.orEmpty(),
                                color = contentColor,
                                linkColor = if (isMine) ReadTickCyan else MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodyLarge,
                                onUrlClick = onUrlClick,
                                onPhoneClick = onPhoneClick,
                                onLongClick = onLongPress
                            )
                        }
                    }

                    if (uploadProgress != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LinearProgressIndicator(
                                progress = { uploadProgress },
                                modifier = Modifier.weight(1f),
                                color = contentColor
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            IconButton(onClick = onCancelUpload, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel), tint = contentColor, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                val useMediaMetaPill = hasWallpaper && isPureMedia && !hasCaption
                val metaTextColor = if (useMediaMetaPill) Color.White else contentColor.copy(alpha = 0.78f)
                Surface(
                    color = if (useMediaMetaPill) Color.Black.copy(alpha = 0.45f) else Color.Transparent,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(end = if (useMediaMetaPill) 4.dp else 0.dp, bottom = if (useMediaMetaPill) 2.dp else 0.dp)
                ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (useMediaMetaPill) 7.dp else 0.dp,
                        vertical = if (useMediaMetaPill) 2.dp else 0.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = DateTimeFormatters.formatExactDateTime(message.createdAtMs, language),
                        style = MaterialTheme.typography.labelSmall,
                        color = metaTextColor
                    )
                    if (isMine) {
                        when {
                            message.status == MessageStatus.SENDING ||
                                (message.status == MessageStatus.FAILED && !isPhoneOnline) -> Icon(
                                Icons.Rounded.Schedule,
                                contentDescription = stringResource(R.string.msg_status_sending),
                                modifier = Modifier.size(15.dp),
                                tint = metaTextColor
                            )
                            message.status == MessageStatus.SENT -> Icon(
                                Icons.Rounded.Done,
                                contentDescription = stringResource(R.string.msg_status_sent),
                                modifier = Modifier.size(15.dp),
                                tint = metaTextColor
                            )
                            message.status == MessageStatus.DELIVERED -> Icon(
                                Icons.Rounded.DoneAll,
                                contentDescription = stringResource(R.string.msg_status_delivered),
                                modifier = Modifier.size(15.dp),
                                tint = metaTextColor
                            )
                            message.status == MessageStatus.READ -> Icon(
                                Icons.Rounded.DoneAll,
                                contentDescription = stringResource(R.string.msg_status_read),
                                modifier = Modifier.size(15.dp),
                                tint = ReadTickCyan
                            )
                            else -> Icon(
                                Icons.Rounded.ErrorOutline,
                                contentDescription = stringResource(R.string.msg_status_failed),
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.errorContainer
                            )
                        }
                    }
                }
                }
            }
            }
        }

        if (message.status == MessageStatus.FAILED && isMine && isPhoneOnline) {
            TextButton(
                onClick = onRetry,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.testTag("retry_message_${message.id}")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.action_retry), style = MaterialTheme.typography.labelMedium)
            }
        }
        }
    }
}

@Composable
private fun VoiceRecordingBar(
    isRecording: Boolean,
    elapsedMs: Long,
    isPlayingPreview: Boolean,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    onTogglePreview: () -> Unit,
    onSend: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCancel) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
            }
            Text(
                text = if (isRecording) {
                    "${stringResource(R.string.recording_voice)} ${DateTimeFormatters.formatDuration(elapsedMs / 1000L)}"
                } else {
                    "${stringResource(R.string.attach_voice)} • ${DateTimeFormatters.formatDuration(elapsedMs / 1000L)}"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (isRecording) {
                FilledIconButton(
                    onClick = onStop,
                    modifier = Modifier.testTag("voice_stop_button")
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.action_stop))
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledIconButton(
                    onClick = onSend,
                    modifier = Modifier.testTag("voice_send_now_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.action_send))
                }
            } else {
                IconButton(
                    onClick = onTogglePreview,
                    modifier = Modifier.testTag("voice_preview_button")
                ) {
                    Icon(
                        if (isPlayingPreview) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.action_preview)
                    )
                }
                FilledIconButton(
                    onClick = onSend,
                    modifier = Modifier.testTag("voice_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.action_send))
                }
            }
        }
    }
}

@Composable
private fun ReplyComposerPreviewBar(
    target: Message,
    isMineTarget: Boolean,
    peerName: String,
    onCancel: () -> Unit
) {
    val senderLabel = if (isMineTarget) stringResource(R.string.reply_to_you) else peerName
    val previewText = when {
        !target.bodyText.isNullOrBlank() -> target.bodyText
        target.type == MessageType.IMAGE -> stringResource(R.string.reply_quoted_photo)
        target.type == MessageType.VIDEO -> stringResource(R.string.reply_quoted_video)
        target.type == MessageType.VOICE -> stringResource(R.string.reply_quoted_voice)
        target.type == MessageType.AUDIO -> stringResource(R.string.reply_quoted_audio)
        target.type == MessageType.FILE -> target.media?.originalFilename ?: stringResource(R.string.reply_quoted_file)
        else -> ""
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reply_composer_preview")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Reply,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.msg_replying_to, senderLabel),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("cancel_reply_button")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
            }
        }
    }
}
