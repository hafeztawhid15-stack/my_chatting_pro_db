package com.mychattingpro.features.messages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.R
import com.mychattingpro.core.common.AppError
import com.mychattingpro.core.datastore.AppPreferencesDataStore
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.localization.LocaleManager
import com.mychattingpro.core.network.NetworkMonitor
import com.mychattingpro.core.network.RealtimeEvent
import com.mychattingpro.core.network.RealtimeSocketManager
import com.mychattingpro.core.network.SocketConnectionState
import com.mychattingpro.core.security.EncryptedTokenStore
import com.mychattingpro.data.repository.AppException
import com.mychattingpro.domain.models.CallHistoryFilter
import com.mychattingpro.domain.models.CallHistoryItem
import com.mychattingpro.domain.models.Conversation
import com.mychattingpro.domain.models.Message
import com.mychattingpro.domain.models.MessageType
import com.mychattingpro.domain.repository.CallRepository
import com.mychattingpro.domain.repository.ChatRepository
import com.mychattingpro.domain.repository.MessageRepository
import com.mychattingpro.domain.repository.PrivateChatRepository
import com.mychattingpro.domain.repository.SafetyRepository
import com.mychattingpro.features.common.PeerProfileModalState
import com.mychattingpro.features.media.MediaUploadHelper
import com.mychattingpro.features.media.VoiceRecorderManager
import com.mychattingpro.features.media.VoiceRecordingState
import com.mychattingpro.features.notifications.AppNotificationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class ChatDetailUiState(
    val composerText: String = "",
    val replyingToMessage: Message? = null,
    val isLoadingInitial: Boolean = true,
    val isLoadingOlder: Boolean = false,
    val hasMoreOlder: Boolean = true,
    val isPeerTyping: Boolean = false,
    val uploadProgressByClientId: Map<String, Float> = emptyMap(),
    val activeAudioMessageId: String? = null,
    val isAudioPlaying: Boolean = false,
    val isAudioPaused: Boolean = false,
    val isAudioLoading: Boolean = false,
    val audioPositionMs: Long = 0L,
    val audioDurationMs: Long = 0L,
    val audioPlaybackSpeed: Float = 1.0f,
    val audioErrorMessageId: String? = null,
    val pendingMediaPreviewUri: Uri? = null,
    val pendingMediaIsVideo: Boolean = false,
    val downloadingMessageId: String? = null,
    val isSharingMessage: Boolean = false,
    val peerProfileModal: PeerProfileModalState? = null,
    val selectedCallIds: Set<String> = emptySet(),
    val conversationDeleted: Boolean = false,
    val sharedSettings: ChatSharedSettings = ChatSharedSettings(),
    val activeWallpaperLocalPath: String? = null,
    val isSavingWallpaper: Boolean = false,
    val undoDeleteMessageId: String? = null,
    val error: AppError? = null,
    val infoToast: String? = null
)

sealed interface ChatTimelineItem {
    val timelineId: String
    val timestampMs: Long

    data class MessageEntry(val message: Message) : ChatTimelineItem {
        override val timelineId: String = "msg_${message.id}"
        override val timestampMs: Long = message.createdAtMs
    }

    data class CallEntry(val call: CallHistoryItem) : ChatTimelineItem {
        override val timelineId: String = "call_${call.callId}"
        override val timestampMs: Long = call.startedAtMs
    }

    companion object {
        fun buildTimeline(
            messages: List<Message>,
            calls: List<CallHistoryItem>
        ): List<ChatTimelineItem> {
            val items = ArrayList<ChatTimelineItem>(messages.size + calls.size)
            messages.forEach { items.add(MessageEntry(it)) }
            calls.forEach { items.add(CallEntry(it)) }
            return items.sortedWith(
                compareBy<ChatTimelineItem>(
                    { it.timestampMs },
                    { it is CallEntry },
                    { it.timelineId }
                )
            )
        }
    }
}

class ChatDetailViewModel(
    private val context: Context,
    val conversationId: String,
    val peerUserId: String,
    private val chatRepository: ChatRepository,
    private val messageRepository: MessageRepository,
    private val safetyRepository: SafetyRepository,
    private val tokenStore: EncryptedTokenStore,
    private val prefsStore: AppPreferencesDataStore,
    private val socketManager: RealtimeSocketManager,
    private val okHttpClient: OkHttpClient,
    private val networkMonitor: NetworkMonitor,
    val isPrivate: Boolean = false,
    private val privateChatRepository: PrivateChatRepository? = null,
    private val callRepository: CallRepository? = null,
    private val baseUrl: String = BuildConfig.CLOUDFLARE_API_BASE_URL
        .ifBlank { "https://my-chatting-pro-api.workers.dev" }
        .trimEnd('/') + "/",
    private val notificationManager: AppNotificationManager? = null
) : ViewModel() {

    val voiceRecorder = VoiceRecorderManager(context)
    val voiceState: StateFlow<VoiceRecordingState> = voiceRecorder.state

    val isPrivateUnlocked: StateFlow<Boolean> =
        privateChatRepository?.isUnlocked ?: MutableStateFlow(true)

    val conversation: StateFlow<Conversation?> =
        if (isPrivate && privateChatRepository != null) {
            privateChatRepository.observePrivateConversation(conversationId)
        } else {
            chatRepository.observeConversation(conversationId)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val messages: StateFlow<List<Message>> =
        if (isPrivate && privateChatRepository != null) {
            privateChatRepository.observePrivateMessages(conversationId)
        } else {
            messageRepository.observeMessages(conversationId)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val peerCalls: StateFlow<List<CallHistoryItem>> =
        if (!isPrivate && callRepository != null) {
            callRepository.observeCallsForPeer(conversationId, peerUserId)
        } else {
            flowOf(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _hiddenMessageIds = MutableStateFlow<Set<String>>(emptySet())
    private val autoDeletedIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private var pendingUndoDeleteJob: Job? = null
    private var pendingUndoDeleteId: String? = null

    val timelineItems: StateFlow<List<ChatTimelineItem>> =
        combine(messages, peerCalls, _hiddenMessageIds) { msgs, calls, hidden ->
            val visibleMsgs = if (hidden.isEmpty()) msgs else msgs.filterNot { it.id in hidden }
            ChatTimelineItem.buildTimeline(visibleMsgs, calls)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val language: StateFlow<AppLanguage> = prefsStore.preferencesFlow
        .map { it.language }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), prefsStore.latestLanguage)

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline
    val socketState: StateFlow<SocketConnectionState> = socketManager.connectionState

    private val _uiState = MutableStateFlow(ChatDetailUiState())
    val uiState: StateFlow<ChatDetailUiState> = _uiState.asStateFlow()

    var myUserId: String? = null
        private set

    private suspend fun lCtx(): Context =
        LocaleManager.localizedContext(context, prefsStore)

    private suspend fun lStr(@StringRes resId: Int, vararg args: Any): String =
        LocaleManager.localizedString(context, prefsStore, resId, *args)

    private fun lStrSync(@StringRes resId: Int, vararg args: Any): String =
        LocaleManager.localizedString(context, prefsStore.latestLanguage, resId, *args)

    private val uploadJobs = mutableMapOf<String, Job>()
    private val submittedReadIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private var typingTimeoutJob: Job? = null
    private var audioLoadJob: Job? = null
    private var audioProgressJob: Job? = null
    private var audioPlayer: MediaPlayer? = null
    private var playbackFocusRequest: AudioFocusRequest? = null
    private val playbackFocusListener = AudioManager.OnAudioFocusChangeListener { }

    init {
        val cachedShared = ChatSharedSettingsStore.loadCached(context, conversationId)
        val initialLocalPath = ChatWallpaperOfflineStore
            .findLocalFile(context, cachedShared.wallpaperId)
            ?.absolutePath
        _uiState.value = _uiState.value.copy(
            sharedSettings = cachedShared,
            activeWallpaperLocalPath = initialLocalPath
        )
        ensureRemoteWallpaperCachedOffline(cachedShared)

        viewModelScope.launch {
            if (isPrivate && privateChatRepository != null) {
                privateChatRepository.refreshPrivateConversations()
            } else {
                chatRepository.refreshConversations()
                callRepository?.refreshCallHistory(CallHistoryFilter.ALL)
            }
        }

        // Sync shared wallpaper from server — skip if user picked a local gallery photo or has a pending offline choice
        viewModelScope.launch {
            if (cachedShared.isLocalPhotoWallpaper) {
                return@launch
            }
            if (cachedShared.pendingWallpaperSync) {
                syncPendingWallpaperIfNeeded()
            } else {
                ChatSharedSettingsStore.fetchRemoteWallpaper(
                    context = context,
                    okHttpClient = okHttpClient,
                    baseUrl = baseUrl,
                    tokenStore = tokenStore,
                    conversationId = conversationId,
                    isPrivate = isPrivate
                ).onSuccess { merged ->
                    val current = _uiState.value.sharedSettings
                    if (!current.pendingWallpaperSync && !current.isLocalPhotoWallpaper) {
                        val localPath = ChatWallpaperOfflineStore
                            .findLocalFile(context, merged.wallpaperId)
                            ?.absolutePath
                        _uiState.value = _uiState.value.copy(
                            sharedSettings = merged,
                            activeWallpaperLocalPath = localPath
                        )
                        ensureRemoteWallpaperCachedOffline(merged)
                    }
                }
            }
        }

        // Enforce one-sided auto-delete timer on messages created after the timer was enabled
        viewModelScope.launch {
            while (isActive) {
                enforceLocalAutoDelete(messages.value)
                delay(30_000L)
            }
        }

        viewModelScope.launch {
            myUserId = tokenStore.currentSessionOrNull()?.userId ?: tokenStore.getSession()?.userId
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.loadLatestPrivateMessages(conversationId)
            } else {
                messageRepository.loadLatestMessages(conversationId)
            }
            res.onSuccess { hasMore ->
                _uiState.value = _uiState.value.copy(isLoadingInitial = false, hasMoreOlder = hasMore)
            }.onFailure { err ->
                val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                val hideOfflineNoise = appErr is AppError.NetworkUnavailable &&
                    (!networkMonitor.isOnline.value || messages.value.isNotEmpty())
                _uiState.value = _uiState.value.copy(
                    isLoadingInitial = false,
                    error = if (hideOfflineNoise) _uiState.value.error else appErr
                )
            }
        }

        // Mark incoming messages read (deduplicated) and reveal cached messages immediately
        viewModelScope.launch {
            messages.collect { list ->
                if (list.isNotEmpty() && _uiState.value.isLoadingInitial) {
                    _uiState.value = _uiState.value.copy(isLoadingInitial = false)
                }
                enforceLocalAutoDelete(list)
                val mine = myUserId ?: tokenStore.currentSessionOrNull()?.userId ?: return@collect
                val unreadIds = list
                    .filter {
                        it.senderId != mine &&
                            it.readAtMs == null &&
                            !it.id.startsWith("pending_") &&
                            !submittedReadIds.contains(it.id)
                    }
                    .map { it.id }
                if (unreadIds.isNotEmpty()) {
                    submittedReadIds.addAll(unreadIds)
                    val receiptRes = if (isPrivate && privateChatRepository != null) {
                        privateChatRepository.markPrivateReceipts(conversationId, unreadIds, read = true)
                    } else {
                        messageRepository.markReceipts(conversationId, unreadIds, read = true)
                    }
                    receiptRes.onFailure {
                        submittedReadIds.removeAll(unreadIds.toSet())
                    }
                }
            }
        }

        // Listen for peer typing and call state events
        viewModelScope.launch {
            socketManager.events.collect { ev ->
                when (ev) {
                    is RealtimeEvent.TypingChanged -> {
                        if (ev.conversationId == conversationId && ev.fromUserId == peerUserId) {
                            _uiState.value = _uiState.value.copy(isPeerTyping = ev.isTyping)
                        }
                    }
                    is RealtimeEvent.CallStateChanged,
                    is RealtimeEvent.CallMissed -> {
                        if (!isPrivate) {
                            callRepository?.refreshCallHistory(CallHistoryFilter.ALL)
                        }
                    }
                    is RealtimeEvent.ConversationSharedSettingsUpdated -> {
                        if (ev.conversationId == conversationId) {
                            val current = _uiState.value.sharedSettings
                            if (current.isLocalPhotoWallpaper && ev.updatedAtMs <= current.updatedAtMs) {
                                return@collect
                            }
                            val merged = ChatSharedSettingsStore.applyRemoteWallpaper(
                                context = context,
                                conversationId = conversationId,
                                wallpaperId = ev.wallpaperId,
                                wallpaperImageUrl = ev.wallpaperImageUrl,
                                wallpaperTitle = ev.wallpaperTitle,
                                updatedAtMs = ev.updatedAtMs,
                                updatedByUserId = ev.updatedByUserId
                            )
                            val localPath = ChatWallpaperOfflineStore
                                .findLocalFile(context, merged.wallpaperId)
                                ?.absolutePath
                            _uiState.value = _uiState.value.copy(
                                sharedSettings = merged,
                                activeWallpaperLocalPath = localPath
                            )
                            ensureRemoteWallpaperCachedOffline(merged)
                        }
                    }
                    else -> Unit
                }
            }
        }

        // Automatically retry offline messages, refresh receipts, and send missed read receipts when back online
        viewModelScope.launch {
            var wasOnline = networkMonitor.isOnline.value
            networkMonitor.isOnline.collect { online ->
                if (online && !wasOnline) {
                    runCatching { messageRepository.retryAllPendingMessages() }
                    syncPendingWallpaperIfNeeded()
                    if (isPrivate && privateChatRepository != null) {
                        runCatching { privateChatRepository.refreshPrivateConversations() }
                        runCatching { privateChatRepository.loadLatestPrivateMessages(conversationId) }
                    } else {
                        runCatching { chatRepository.refreshConversations() }
                        runCatching { messageRepository.loadLatestMessages(conversationId) }
                    }
                    val mine = myUserId ?: tokenStore.currentSessionOrNull()?.userId
                    if (mine != null) {
                        val unreadIds = messages.value
                            .filter {
                                it.senderId != mine &&
                                    it.readAtMs == null &&
                                    !it.id.startsWith("pending_")
                            }
                            .map { it.id }
                        if (unreadIds.isNotEmpty()) {
                            submittedReadIds.addAll(unreadIds)
                            val receiptRes = if (isPrivate && privateChatRepository != null) {
                                privateChatRepository.markPrivateReceipts(conversationId, unreadIds, read = true)
                            } else {
                                messageRepository.markReceipts(conversationId, unreadIds, read = true)
                            }
                            receiptRes.onFailure {
                                submittedReadIds.removeAll(unreadIds.toSet())
                            }
                        }
                    }
                }
                wasOnline = online
            }
        }

        // Presence heartbeat & smart fallback refresh (keeps ticks live even if a WS event is missed)
        viewModelScope.launch {
            var pollCycle = 0
            while (isActive) {
                delay(25_000L)
                pollCycle++
                if (networkMonitor.isOnline.value) {
                    socketManager.sendPresencePing()
                    if (!socketManager.isConnected() || pollCycle % 2 == 0) {
                        if (isPrivate && privateChatRepository != null) {
                            runCatching { privateChatRepository.loadLatestPrivateMessages(conversationId) }
                        } else {
                            runCatching { messageRepository.loadLatestMessages(conversationId) }
                        }
                    }
                    if (!socketManager.isConnected() || pollCycle % 4 == 0) {
                        if (isPrivate && privateChatRepository != null) {
                            privateChatRepository.refreshPrivateConversations()
                        } else {
                            chatRepository.refreshConversations()
                        }
                    }
                }
            }
        }
    }

    fun refreshConversationState() {
        viewModelScope.launch {
            socketManager.sendPresencePing()
            if (isPrivate && privateChatRepository != null) {
                privateChatRepository.refreshPrivateConversations()
                privateChatRepository.loadLatestPrivateMessages(conversationId)
            } else {
                chatRepository.refreshConversations()
                messageRepository.loadLatestMessages(conversationId)
                callRepository?.refreshCallHistory(CallHistoryFilter.ALL)
            }
        }
    }

    fun touchPrivateActivity() {
        if (isPrivate) {
            privateChatRepository?.touchActivity()
        }
    }

    fun updateComposerText(text: String) {
        touchPrivateActivity()
        _uiState.value = _uiState.value.copy(composerText = text, error = null)
        socketManager.sendTyping(conversationId, peerUserId, text.isNotBlank())
        typingTimeoutJob?.cancel()
        if (text.isNotBlank()) {
            typingTimeoutJob = viewModelScope.launch {
                delay(2500)
                socketManager.sendTyping(conversationId, peerUserId, false)
            }
        }
    }

    fun startReply(message: Message) {
        if (message.deletedForAllAtMs != null || message.id.startsWith("pending_")) return
        touchPrivateActivity()
        _uiState.value = _uiState.value.copy(replyingToMessage = message)
    }

    fun cancelReply() {
        _uiState.value = _uiState.value.copy(replyingToMessage = null)
    }

    fun sendTextMessage() {
        touchPrivateActivity()
        val text = _uiState.value.composerText.trim()
        if (text.isEmpty()) return
        val replyToId = _uiState.value.replyingToMessage?.id
        _uiState.value = _uiState.value.copy(
            composerText = "",
            replyingToMessage = null,
            error = null
        )
        socketManager.sendTyping(conversationId, peerUserId, false)

        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.sendPrivateTextMessage(
                    conversationId = conversationId,
                    text = text,
                    replyToMessageId = replyToId
                )
            } else {
                messageRepository.sendTextMessage(
                    conversationId = conversationId,
                    text = text,
                    replyToMessageId = replyToId
                )
            }
            res.onFailure { err ->
                val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                _uiState.value = _uiState.value.copy(error = appErr)
            }
        }
    }

    fun showMediaPreview(uri: Uri, isVideo: Boolean) {
        _uiState.value = _uiState.value.copy(
            pendingMediaPreviewUri = uri,
            pendingMediaIsVideo = isVideo
        )
    }

    fun dismissMediaPreview() {
        _uiState.value = _uiState.value.copy(pendingMediaPreviewUri = null)
    }

    fun confirmAndSendPendingMedia(caption: String?) {
        val uri = _uiState.value.pendingMediaPreviewUri ?: return
        val isVideo = _uiState.value.pendingMediaIsVideo
        _uiState.value = _uiState.value.copy(pendingMediaPreviewUri = null)
        sendMediaUri(
            uri = uri,
            messageType = if (isVideo) MessageType.VIDEO else MessageType.IMAGE,
            category = if (isVideo) "video" else "image",
            caption = caption?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    fun sendMediaUri(
        uri: Uri,
        messageType: MessageType,
        category: String,
        caption: String? = null,
        durationMs: Long? = null
    ) {
        touchPrivateActivity()
        val replyToId = _uiState.value.replyingToMessage?.id
        if (replyToId != null) {
            _uiState.value = _uiState.value.copy(replyingToMessage = null)
        }
        val cid = UUID.randomUUID().toString()
        val job = viewModelScope.launch {
            updateProgress(cid, 0.05f)
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.sendPrivateMediaMessage(
                    conversationId = conversationId,
                    uri = uri,
                    messageType = messageType,
                    category = category,
                    caption = caption,
                    durationMs = durationMs,
                    existingClientMessageId = cid,
                    replyToMessageId = replyToId,
                    onProgress = { p -> updateProgress(cid, p) }
                )
            } else {
                messageRepository.sendMediaMessage(
                    conversationId = conversationId,
                    uri = uri,
                    messageType = messageType,
                    category = category,
                    caption = caption,
                    durationMs = durationMs,
                    existingClientMessageId = cid,
                    replyToMessageId = replyToId,
                    onProgress = { p -> updateProgress(cid, p) }
                )
            }
            clearProgress(cid)
            uploadJobs.remove(cid)
            res.onFailure { err ->
                val appErr = (err as? AppException)?.appError ?: AppError.StorageFailure
                _uiState.value = _uiState.value.copy(error = appErr)
            }
        }
        uploadJobs[cid] = job
    }

    fun cancelUpload(clientMessageId: String) {
        uploadJobs.remove(clientMessageId)?.cancel()
        clearProgress(clientMessageId)
    }

    fun retryMessage(message: Message) {
        touchPrivateActivity()
        val cid = message.clientMessageId
        val job = viewModelScope.launch {
            if (message.type != MessageType.TEXT) updateProgress(cid, 0.05f)
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.retryFailedPrivateMessage(message) { p ->
                    updateProgress(cid, p)
                }
            } else {
                messageRepository.retryFailedMessage(message) { p ->
                    updateProgress(cid, p)
                }
            }
            clearProgress(cid)
            uploadJobs.remove(cid)
            res.onFailure { err ->
                val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                _uiState.value = _uiState.value.copy(error = appErr)
            }
        }
        uploadJobs[cid] = job
    }

    fun loadOlderMessages() {
        val state = _uiState.value
        if (state.isLoadingOlder || !state.hasMoreOlder) return
        val oldest = messages.value.firstOrNull { !it.id.startsWith("pending_") } ?: return
        touchPrivateActivity()

        _uiState.value = state.copy(isLoadingOlder = true)
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.loadOlderPrivateMessages(conversationId, oldest.createdAtMs, oldest.id)
            } else {
                messageRepository.loadOlderMessages(conversationId, oldest.createdAtMs, oldest.id)
            }
            res.onSuccess { hasMore ->
                _uiState.value = _uiState.value.copy(isLoadingOlder = false, hasMoreOlder = hasMore)
            }.onFailure {
                _uiState.value = _uiState.value.copy(isLoadingOlder = false)
            }
        }
    }

    fun sendRecordedVoiceNote() {
        val result = voiceRecorder.stopRecording()
        if (result == null) {
            val msg = voiceRecorder.state.value.error ?: lStrSync(R.string.err_empty_media_file)
            _uiState.value = _uiState.value.copy(error = AppError.ServerError(msg))
            return
        }
        val (file, durationMs) = result
        // Preserve recorded file on disk until upload succeeds or is cancelled
        voiceRecorder.clearRecordedStateWithoutDeleting()
        sendMediaUri(
            uri = Uri.fromFile(file),
            messageType = MessageType.VOICE,
            category = "audio",
            durationMs = durationMs
        )
    }

    fun toggleVoiceMessagePlayback(message: Message) {
        val currentState = _uiState.value
        if (currentState.activeAudioMessageId == message.id) {
            if (currentState.isAudioLoading) return
            val existingPlayer = audioPlayer
            if (existingPlayer != null) {
                if (currentState.isAudioPlaying) {
                    runCatching { existingPlayer.pause() }
                    audioProgressJob?.cancel()
                    audioProgressJob = null
                    _uiState.value = _uiState.value.copy(
                        isAudioPlaying = false,
                        isAudioPaused = true
                    )
                    return
                } else if (currentState.isAudioPaused) {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    if (am != null) requestPlaybackFocus(am)
                    runCatching { existingPlayer.start() }
                    _uiState.value = _uiState.value.copy(
                        isAudioPlaying = true,
                        isAudioPaused = false,
                        audioErrorMessageId = null
                    )
                    startAudioProgressTicker(message.id)
                    return
                }
            }
        }

        val mediaId = message.media?.id
        val localUriString = message.localUri
        if (mediaId == null && localUriString.isNullOrBlank()) return

        stopAudioPlayback()
        val initialDurationMs = (message.media?.durationMs ?: 0L).coerceAtLeast(0L)
        _uiState.value = _uiState.value.copy(
            activeAudioMessageId = message.id,
            isAudioPlaying = false,
            isAudioPaused = false,
            isAudioLoading = true,
            audioPositionMs = 0L,
            audioDurationMs = initialDurationMs,
            audioErrorMessageId = null,
            error = null
        )

        audioLoadJob = viewModelScope.launch {
            val resolvedFile = withContext(Dispatchers.IO) {
                // 1. Prefer durable local/offline voice file first (works fully offline!)
                com.mychattingpro.core.common.OfflineMediaCache.findVoiceFile(
                    context = context,
                    mediaId = mediaId,
                    localUri = localUriString
                )?.let { return@withContext Result.success(it) }

                if (mediaId == null) {
                    return@withContext Result.failure<File>(IllegalStateException("Missing audio source"))
                }

                val cachedFile = com.mychattingpro.core.common.OfflineMediaCache.voiceFile(context, mediaId)

                // 2. Download via authenticated Cloudflare /v1/media/{id}/content (carries JWT & Private unlock token)
                val primaryUrl = "${baseUrl}v1/media/$mediaId/content"
                if (downloadAudioToFile(primaryUrl, cachedFile)) {
                    return@withContext Result.success(cachedFile)
                }

                // 3. Fallback to signed URL download
                val signedUrl = messageRepository.getSignedMediaUrl(mediaId).getOrNull()
                if (!signedUrl.isNullOrBlank() && downloadAudioToFile(signedUrl, cachedFile)) {
                    return@withContext Result.success(cachedFile)
                }

                Result.failure(IllegalStateException("Failed to fetch voice audio"))
            }

            if (_uiState.value.activeAudioMessageId != message.id) return@launch

            resolvedFile.onSuccess { audioFile ->
                startPreparedMediaPlayer(
                    messageId = message.id,
                    configureDataSource = { player ->
                        FileInputStream(audioFile).use { fis ->
                            player.setDataSource(fis.fd)
                        }
                    }
                )
            }.onFailure {
                // Handle content:// localUri directly if File copy wasn't used
                if (!localUriString.isNullOrBlank() && Uri.parse(localUriString).scheme == "content") {
                    startPreparedMediaPlayer(
                        messageId = message.id,
                        configureDataSource = { player ->
                            player.setDataSource(context, Uri.parse(localUriString))
                        }
                    )
                } else {
                    stopAudioPlayback()
                    _uiState.value = _uiState.value.copy(
                        audioErrorMessageId = message.id,
                        error = AppError.StorageFailure
                    )
                }
            }
        }
    }

    fun seekVoiceMessage(messageId: String, positionMs: Long) {
        val state = _uiState.value
        val player = audioPlayer ?: return
        if (state.activeAudioMessageId != messageId || state.isAudioLoading) return
        val maxDur = state.audioDurationMs.coerceAtLeast(0L)
        val clamped = positionMs.coerceIn(0L, maxDur)
        runCatching { player.seekTo(clamped.toInt()) }
        _uiState.value = _uiState.value.copy(audioPositionMs = clamped)
    }

    private fun startPreparedMediaPlayer(
        messageId: String,
        configureDataSource: (MediaPlayer) -> Unit
    ) {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
                am.mode = AudioManager.MODE_NORMAL
                requestPlaybackFocus(am)
            }
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val player = MediaPlayer().apply {
                setAudioAttributes(attrs)
                configureDataSource(this)
                setVolume(1.0f, 1.0f)
                setOnPreparedListener { mp ->
                    if (_uiState.value.activeAudioMessageId != messageId) {
                        runCatching { mp.release() }
                        return@setOnPreparedListener
                    }
                    val realDuration = mp.duration.takeIf { it > 0 }?.toLong()
                        ?: _uiState.value.audioDurationMs
                    mp.start()
                    applyPlaybackSpeed(mp, _uiState.value.audioPlaybackSpeed)
                    _uiState.value = _uiState.value.copy(
                        isAudioLoading = false,
                        isAudioPlaying = true,
                        isAudioPaused = false,
                        audioDurationMs = realDuration,
                        audioPositionMs = 0L,
                        audioErrorMessageId = null
                    )
                    startAudioProgressTicker(messageId)
                }
                setOnCompletionListener {
                    stopAudioPlayback()
                }
                setOnErrorListener { _, _, _ ->
                    stopAudioPlayback()
                    _uiState.value = _uiState.value.copy(
                        audioErrorMessageId = messageId,
                        error = AppError.StorageFailure
                    )
                    true
                }
                prepareAsync()
            }
            audioPlayer = player
        }.onFailure {
            stopAudioPlayback()
            _uiState.value = _uiState.value.copy(
                audioErrorMessageId = messageId,
                error = AppError.StorageFailure
            )
        }
    }

    private fun startAudioProgressTicker(messageId: String) {
        audioProgressJob?.cancel()
        audioProgressJob = viewModelScope.launch {
            while (isActive) {
                val player = audioPlayer
                val current = _uiState.value
                if (player == null || current.activeAudioMessageId != messageId || !current.isAudioPlaying) {
                    break
                }
                val pos = runCatching { player.currentPosition.toLong() }.getOrDefault(current.audioPositionMs)
                val dur = runCatching { player.duration.toLong() }.getOrDefault(0L)
                _uiState.value = _uiState.value.copy(
                    audioPositionMs = pos.coerceAtLeast(0L),
                    audioDurationMs = if (dur > 0L) dur else current.audioDurationMs
                )
                delay(100L)
            }
        }
    }

    private fun downloadAudioToFile(url: String, target: File): Boolean {
        val tempFile = File(target.parentFile, "${target.name}.tmp")
        return runCatching {
            val req = Request.Builder().url(url).build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val body = resp.body ?: return false
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }
            if (tempFile.exists() && tempFile.length() > 0L) {
                if (target.exists()) target.delete()
                if (!tempFile.renameTo(target)) {
                    tempFile.copyTo(target, overwrite = true)
                    tempFile.delete()
                }
                true
            } else {
                tempFile.delete()
                false
            }
        }.getOrElse {
            tempFile.delete()
            false
        }
    }

    fun downloadAndOpenFile(message: Message) {
        val media = message.media ?: return
        val isApk = MediaUploadHelper.isApkFile(media.originalFilename, media.mimeType)
        val effectiveMime = MediaUploadHelper.resolveFileMimeType(media.originalFilename, media.mimeType)
        _uiState.value = _uiState.value.copy(downloadingMessageId = message.id, error = null)
        viewModelScope.launch {
            val fileRes = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "downloads").apply { mkdirs() }
                    val safeName = media.originalFilename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val target = File(dir, safeName)

                    val primaryUrl = "${baseUrl}v1/media/${media.id}/content"
                    var downloaded = downloadAudioToFile(primaryUrl, target)
                    if (!downloaded) {
                        val signedUrl = messageRepository.getSignedMediaUrl(media.id).getOrThrow()
                        downloaded = downloadAudioToFile(signedUrl, target)
                    }
                    if (!downloaded || !target.exists() || target.length() <= 0L) {
                        error("Failed to download file")
                    }

                    val savedUri = MediaUploadHelper.saveFileToDownloads(
                        context = context,
                        sourceFile = target,
                        preferredFilename = media.originalFilename,
                        mimeType = effectiveMime
                    )
                    target to savedUri
                }
            }
            _uiState.value = _uiState.value.copy(downloadingMessageId = null)
            fileRes.onSuccess { (localFile, _) ->
                _uiState.value = _uiState.value.copy(
                    infoToast = lStr(
                        if (isApk) R.string.apk_saved_to_downloads else R.string.file_saved_to_downloads,
                        media.originalFilename
                    )
                )
                val contentUri = runCatching {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        localFile
                    )
                }.getOrNull()
                if (contentUri != null) {
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(contentUri, effectiveMime)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val opened = runCatching { context.startActivity(viewIntent) }.isSuccess
                    if (!opened && !isApk) {
                        _uiState.value = _uiState.value.copy(
                            infoToast = lStr(R.string.file_saved_to_downloads, media.originalFilename)
                        )
                    }
                }
            }.onFailure {
                _uiState.value = _uiState.value.copy(error = AppError.StorageFailure)
            }
        }
    }

    fun copyMessage(message: Message) {
        val text = message.bodyText?.trim().orEmpty()
        if (text.isEmpty()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Message", text))
        _uiState.value = _uiState.value.copy(infoToast = lStrSync(R.string.msg_copied))
    }

    fun shareMessage(message: Message) {
        if (message.deletedForAllAtMs != null) return
        touchPrivateActivity()
        val media = message.media
        if (media == null && message.localUri.isNullOrBlank()) {
            val text = message.bodyText?.trim().orEmpty()
            if (text.isEmpty()) return
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(sendIntent, lStrSync(R.string.action_share)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(chooser) }.onFailure {
                _uiState.value = _uiState.value.copy(error = AppError.ServerError(lStrSync(R.string.share_failed)))
            }
            return
        }

        _uiState.value = _uiState.value.copy(
            isSharingMessage = true,
            infoToast = lStrSync(R.string.share_preparing)
        )
        viewModelScope.launch {
            val resolved = resolveShareableMediaFile(message)
            _uiState.value = _uiState.value.copy(isSharingMessage = false)
            resolved.onSuccess { (file, mimeType) ->
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType.ifBlank { "*/*" }
                    putExtra(Intent.EXTRA_STREAM, uri)
                    if (!message.bodyText.isNullOrBlank()) {
                        putExtra(Intent.EXTRA_TEXT, message.bodyText)
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(sendIntent, lStr(R.string.action_share)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(chooser) }.onFailure {
                    _uiState.value = _uiState.value.copy(error = AppError.ServerError(lStr(R.string.share_failed)))
                }
            }.onFailure {
                _uiState.value = _uiState.value.copy(error = AppError.ServerError(lStr(R.string.share_failed)))
            }
        }
    }

    suspend fun loadVideoThumbnail(message: Message): File? {
        if (message.type != MessageType.VIDEO || message.deletedForAllAtMs != null) return null
        val mediaId = message.media?.id
        return MediaUploadHelper.getOrExtractVideoThumbnailForMessage(
            context = context,
            mediaId = mediaId,
            localUri = message.localUri,
            okHttpClient = okHttpClient,
            authenticatedMediaUrl = mediaId?.let { "${baseUrl}v1/media/$it/content" },
            signedUrlProvider = {
                mediaId?.let { messageRepository.getSignedMediaUrl(it).getOrNull() }
            }
        )
    }

    fun saveImageToGallery(message: Message) = saveMediaToGallery(message)

    fun saveMediaToGallery(message: Message) {
        val isVideo = when (message.type) {
            MessageType.VIDEO -> true
            MessageType.IMAGE -> false
            else -> return
        }
        if (message.deletedForAllAtMs != null) return
        touchPrivateActivity()
        _uiState.value = _uiState.value.copy(downloadingMessageId = message.id, error = null)
        viewModelScope.launch {
            val result = runCatching {
                val (sourceFile, shouldDeleteTemp) = withContext(Dispatchers.IO) {
                    val tempDir = File(context.cacheDir, "temp_media").apply { mkdirs() }
                    val mediaId = message.media?.id
                    val defaultExt = if (isVideo) "mp4" else "jpg"

                    // 1. Check existing local URI first
                    val localStr = message.localUri
                    if (!localStr.isNullOrBlank()) {
                        val parsed = runCatching { Uri.parse(localStr) }.getOrNull()
                        if (parsed?.scheme == "file" && !parsed.path.isNullOrBlank()) {
                            val localFile = File(parsed.path!!)
                            if (localFile.exists() && localFile.length() > 0L) {
                                return@withContext (localFile to false)
                            }
                        } else if (parsed?.scheme == "content") {
                            val tempOut = File(tempDir, "gallery_src_${UUID.randomUUID()}.$defaultExt")
                            context.contentResolver.openInputStream(parsed)?.use { input ->
                                FileOutputStream(tempOut).use { output ->
                                    val buffer = ByteArray(32 * 1024)
                                    var read: Int
                                    while (input.read(buffer).also { read = it } != -1) {
                                        output.write(buffer, 0, read)
                                    }
                                    output.flush()
                                }
                            }
                            if (tempOut.exists() && tempOut.length() > 0L) {
                                return@withContext (tempOut to true)
                            }
                            tempOut.delete()
                        }
                    }

                    val targetMediaId = mediaId ?: error("Missing media")

                    // 2. Check durable OfflineMediaCache first for videos/images so offline gallery saves succeed
                    val downloadTarget: File
                    val deleteAfterSave: Boolean
                    if (isVideo) {
                        com.mychattingpro.core.common.OfflineMediaCache.findVideoFile(context, targetMediaId, localStr)?.let { cachedVideo ->
                            return@withContext (cachedVideo to false)
                        }
                        downloadTarget = com.mychattingpro.core.common.OfflineMediaCache.videoFile(context, targetMediaId)
                        deleteAfterSave = false
                    } else {
                        com.mychattingpro.core.common.OfflineMediaCache.findImageFile(context, targetMediaId, localStr)?.let { cachedImage ->
                            return@withContext (cachedImage to false)
                        }
                        downloadTarget = File(tempDir, "gallery_img_${UUID.randomUUID()}.tmp")
                        deleteAfterSave = true
                    }

                    // 3. Stream-download via authenticated endpoint first, fallback to signed URL
                    val primaryUrl = "${baseUrl}v1/media/$targetMediaId/content"
                    if (downloadAudioToFile(primaryUrl, downloadTarget)) {
                        return@withContext (downloadTarget to deleteAfterSave)
                    }
                    val signedUrl = messageRepository.getSignedMediaUrl(targetMediaId).getOrThrow()
                    if (downloadAudioToFile(signedUrl, downloadTarget)) {
                        return@withContext (downloadTarget to deleteAfterSave)
                    }
                    downloadTarget.delete()
                    error("Failed to download media")
                }

                try {
                    val defaultExt = if (isVideo) "mp4" else "jpg"
                    val filename = message.media?.originalFilename?.ifBlank { null }
                        ?: "MCP_${System.currentTimeMillis()}.$defaultExt"
                    val mime = message.media?.mimeType
                    MediaUploadHelper.saveMediaFileToGallery(
                        context = context,
                        sourceFile = sourceFile,
                        isVideo = isVideo,
                        preferredFilename = filename,
                        mimeType = mime
                    )
                } finally {
                    if (shouldDeleteTemp) {
                        sourceFile.delete()
                    }
                }
            }
            _uiState.value = _uiState.value.copy(downloadingMessageId = null)
            result.onSuccess {
                _uiState.value = _uiState.value.copy(
                    infoToast = lStr(
                        if (isVideo) R.string.media_video_saved_to_gallery
                        else R.string.media_saved_to_gallery
                    )
                )
            }.onFailure {
                _uiState.value = _uiState.value.copy(
                    error = AppError.ServerError(lStr(R.string.media_save_failed))
                )
            }
        }
    }

    private suspend fun resolveShareableMediaFile(message: Message): Result<Pair<File, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "downloads").apply { mkdirs() }
            val media = message.media
            val rawName = media?.originalFilename?.takeIf { it.isNotBlank() } ?: when (message.type) {
                MessageType.IMAGE -> "image_${message.id}.jpg"
                MessageType.VIDEO -> "video_${message.id}.mp4"
                MessageType.VOICE, MessageType.AUDIO -> "voice_${message.id}.m4a"
                else -> "file_${message.id}"
            }
            val safeName = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val target = File(dir, safeName)
            val mimeType = media?.mimeType ?: when (message.type) {
                MessageType.IMAGE -> "image/jpeg"
                MessageType.VIDEO -> "video/mp4"
                MessageType.VOICE, MessageType.AUDIO -> "audio/mp4"
                else -> "*/*"
            }

            if (target.exists() && target.length() > 0L) {
                return@runCatching target to mimeType
            }

            if (!message.localUri.isNullOrBlank()) {
                val parsed = Uri.parse(message.localUri)
                if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
                    val f = File(parsed.path!!)
                    if (f.exists() && f.length() > 0L) {
                        f.copyTo(target, overwrite = true)
                        return@runCatching target to mimeType
                    }
                } else if (parsed.scheme == "content") {
                    context.contentResolver.openInputStream(parsed)?.use { input ->
                        FileOutputStream(target).use { output -> input.copyTo(output) }
                    }
                    if (target.exists() && target.length() > 0L) {
                        return@runCatching target to mimeType
                    }
                }
            }

            val mediaId = media?.id
            if (mediaId != null) {
                val cachedOffline = when (message.type) {
                    MessageType.VIDEO -> com.mychattingpro.core.common.OfflineMediaCache.findVideoFile(context, mediaId, message.localUri)
                    MessageType.IMAGE -> com.mychattingpro.core.common.OfflineMediaCache.findImageFile(context, mediaId, message.localUri)
                    MessageType.VOICE, MessageType.AUDIO -> com.mychattingpro.core.common.OfflineMediaCache.findVoiceFile(context, mediaId, message.localUri)
                    else -> null
                }
                if (cachedOffline != null) {
                    cachedOffline.copyTo(target, overwrite = true)
                    return@runCatching target to mimeType
                }
            }

            if (mediaId == null) error("Missing media")
            val primaryUrl = "${baseUrl}v1/media/$mediaId/content"
            if (downloadAudioToFile(primaryUrl, target)) {
                return@runCatching target to mimeType
            }

            val signedUrl = messageRepository.getSignedMediaUrl(mediaId).getOrThrow()
            if (downloadAudioToFile(signedUrl, target)) {
                return@runCatching target to mimeType
            }
            error("Failed to download media for sharing")
        }
    }

    fun deleteMessage(messageId: String) {
        deleteMessageForEveryone(messageId)
    }

    fun deleteMessageForEveryone(messageId: String) {
        touchPrivateActivity()
        if (_uiState.value.activeAudioMessageId == messageId) {
            stopAudioPlayback()
        }
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.deleteOwnPrivateMessage(messageId)
            } else {
                messageRepository.deleteOwnMessage(messageId)
            }
            res.onSuccess {
                _uiState.value = _uiState.value.copy(
                    infoToast = lStr(R.string.msg_deleted_for_everyone_notice)
                )
            }.onFailure { err ->
                val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                _uiState.value = _uiState.value.copy(error = appErr)
            }
        }
    }

    fun deleteMessageForMe(messageId: String) {
        touchPrivateActivity()
        if (_uiState.value.activeAudioMessageId == messageId) {
            stopAudioPlayback()
        }
        // If another delete was awaiting undo, commit it immediately before starting the new window.
        val previousPending = pendingUndoDeleteId
        if (previousPending != null && previousPending != messageId) {
            commitPendingDeleteNow(previousPending)
        }
        pendingUndoDeleteJob?.cancel()
        pendingUndoDeleteId = messageId
        _hiddenMessageIds.value = _hiddenMessageIds.value + messageId
        _uiState.value = _uiState.value.copy(undoDeleteMessageId = messageId)
        pendingUndoDeleteJob = viewModelScope.launch {
            delay(4_000L)
            if (pendingUndoDeleteId == messageId) {
                commitPendingDeleteNow(messageId)
            }
        }
    }

    fun undoPendingDeleteForMe() {
        val targetId = pendingUndoDeleteId ?: return
        pendingUndoDeleteJob?.cancel()
        pendingUndoDeleteJob = null
        pendingUndoDeleteId = null
        _hiddenMessageIds.value = _hiddenMessageIds.value - targetId
        _uiState.value = _uiState.value.copy(undoDeleteMessageId = null)
    }

    fun commitPendingDeleteForMe() {
        val targetId = pendingUndoDeleteId ?: return
        pendingUndoDeleteJob?.cancel()
        pendingUndoDeleteJob = null
        commitPendingDeleteNow(targetId)
    }

    private fun commitPendingDeleteNow(messageId: String) {
        if (pendingUndoDeleteId == messageId) {
            pendingUndoDeleteId = null
        }
        _uiState.value = _uiState.value.copy(
            undoDeleteMessageId = if (_uiState.value.undoDeleteMessageId == messageId) null else _uiState.value.undoDeleteMessageId
        )
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.deletePrivateMessageForMe(messageId)
            } else {
                messageRepository.deleteMessageForMe(messageId)
            }
            res.onFailure { err ->
                _hiddenMessageIds.value = _hiddenMessageIds.value - messageId
                val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                _uiState.value = _uiState.value.copy(error = appErr)
            }
        }
    }

    fun cycleAudioPlaybackSpeed() {
        val current = _uiState.value.audioPlaybackSpeed
        val next = when {
            current < 1.25f -> 1.5f
            current < 1.75f -> 2.0f
            else -> 1.0f
        }
        _uiState.value = _uiState.value.copy(audioPlaybackSpeed = next)
        audioPlayer?.let { player ->
            if (runCatching { player.isPlaying }.getOrDefault(false)) {
                applyPlaybackSpeed(player, next)
            }
        }
    }

    private fun applyPlaybackSpeed(player: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val params = player.playbackParams ?: PlaybackParams()
                params.speed = speed.coerceIn(0.5f, 2.5f)
                player.playbackParams = params
            }
        }
    }

    suspend fun fetchNexWallCategories(): Result<NexWallCategoriesResponse> {
        return NexWallWallpaperClient.fetchCategories(
            okHttpClient = okHttpClient,
            baseUrl = baseUrl,
            tokenStore = tokenStore,
            context = context
        )
    }

    suspend fun fetchNexWallWallpapers(
        categoryId: String,
        search: String,
        page: Int
    ): Result<NexWallWallpapersResponse> {
        return NexWallWallpaperClient.fetchWallpapers(
            okHttpClient = okHttpClient,
            baseUrl = baseUrl,
            tokenStore = tokenStore,
            categoryId = categoryId,
            search = search,
            page = page,
            perPage = 20,
            context = context
        )
    }

    fun getSavedOfflineWallpapers(): List<NexWallWallpaperItem> =
        ChatWallpaperOfflineStore.loadSavedList(context)

    private fun ensureRemoteWallpaperCachedOffline(settings: ChatSharedSettings) {
        if (!settings.isRemotePhotoWallpaper) return
        if (ChatWallpaperOfflineStore.findLocalFile(context, settings.wallpaperId) != null) return
        viewModelScope.launch {
            val savedFile = ChatWallpaperOfflineStore.downloadAndSave(
                context = context,
                okHttpClient = okHttpClient,
                wallpaperId = settings.wallpaperId,
                imageUrl = settings.wallpaperImageUrl,
                title = settings.wallpaperTitle
            )
            if (savedFile != null && _uiState.value.sharedSettings.wallpaperId == settings.wallpaperId) {
                _uiState.value = _uiState.value.copy(activeWallpaperLocalPath = savedFile.absolutePath)
            }
        }
    }

    private fun syncPendingWallpaperIfNeeded() {
        val current = _uiState.value.sharedSettings
        if (!current.pendingWallpaperSync || current.isLocalPhotoWallpaper) return
        viewModelScope.launch {
            ensureRemoteWallpaperCachedOffline(current)
            ChatSharedSettingsStore.updateRemoteWallpaper(
                context = context,
                okHttpClient = okHttpClient,
                baseUrl = baseUrl,
                tokenStore = tokenStore,
                conversationId = conversationId,
                isPrivate = isPrivate,
                wallpaperId = current.wallpaperId,
                wallpaperImageUrl = current.wallpaperImageUrl,
                wallpaperTitle = current.wallpaperTitle
            ).onSuccess { saved ->
                if (_uiState.value.sharedSettings.wallpaperId == saved.wallpaperId) {
                    _uiState.value = _uiState.value.copy(sharedSettings = saved)
                }
            }
        }
    }

    fun applySystemWallpaper(
        selection: WallpaperPreviewSelection,
        target: SystemWallpaperTarget,
        onComplete: () -> Unit = {}
    ) {
        touchPrivateActivity()
        _uiState.value = _uiState.value.copy(isSavingWallpaper = true)
        viewModelScope.launch {
            val bitmap = ChatWallpaperExporter.resolveBitmap(
                context = context,
                okHttpClient = okHttpClient,
                wallpaperId = selection.wallpaperId,
                imageUrl = selection.imageUrl,
                title = selection.title
            )
            val ok = if (bitmap != null) {
                try {
                    ChatWallpaperExporter.setSystemWallpaper(context, bitmap, target)
                } finally {
                    bitmap.recycle()
                }
            } else {
                false
            }
            _uiState.value = _uiState.value.copy(
                isSavingWallpaper = false,
                infoToast = when {
                    ok && target == SystemWallpaperTarget.HOME -> lStr(R.string.wallpaper_home_set_success)
                    ok && target == SystemWallpaperTarget.LOCK -> lStr(R.string.wallpaper_lock_set_success)
                    else -> lStr(R.string.wallpaper_system_set_failed)
                }
            )
            onComplete()
        }
    }

    fun downloadWallpaper(
        selection: WallpaperPreviewSelection,
        target: WallpaperExportTarget,
        onComplete: () -> Unit = {}
    ) {
        touchPrivateActivity()
        _uiState.value = _uiState.value.copy(isSavingWallpaper = true)
        viewModelScope.launch {
            val bitmap = ChatWallpaperExporter.resolveBitmap(
                context = context,
                okHttpClient = okHttpClient,
                wallpaperId = selection.wallpaperId,
                imageUrl = selection.imageUrl,
                title = selection.title
            )
            val savedUri = if (bitmap != null) {
                try {
                    ChatWallpaperExporter.saveBitmap(context, bitmap, selection.title, target)
                } finally {
                    bitmap.recycle()
                }
            } else {
                null
            }
            _uiState.value = _uiState.value.copy(
                isSavingWallpaper = false,
                infoToast = when {
                    savedUri != null && target == WallpaperExportTarget.GALLERY ->
                        lStr(R.string.wallpaper_saved_gallery_success)
                    savedUri != null && target == WallpaperExportTarget.DOWNLOADS ->
                        lStr(R.string.wallpaper_saved_downloads_success)
                    else -> lStr(R.string.wallpaper_download_failed)
                }
            )
            onComplete()
        }
    }

    fun saveWallpaperToAppStorage(
        selection: WallpaperPreviewSelection,
        onComplete: () -> Unit = {}
    ) {
        touchPrivateActivity()
        _uiState.value = _uiState.value.copy(isSavingWallpaper = true)
        viewModelScope.launch {
            val bitmap = ChatWallpaperExporter.resolveBitmap(
                context = context,
                okHttpClient = okHttpClient,
                wallpaperId = selection.wallpaperId,
                imageUrl = selection.imageUrl,
                title = selection.title
            )
            val savedFile = if (bitmap != null) {
                try {
                    ChatWallpaperExporter.saveBitmapToAppStorage(
                        context = context,
                        bitmap = bitmap,
                        wallpaperId = selection.wallpaperId,
                        imageUrl = selection.imageUrl,
                        title = selection.title
                    )
                } finally {
                    bitmap.recycle()
                }
            } else {
                null
            }
            _uiState.value = _uiState.value.copy(
                isSavingWallpaper = false,
                infoToast = if (savedFile != null) {
                    lStr(R.string.wallpaper_saved_app_success)
                } else {
                    lStr(R.string.wallpaper_download_failed)
                }
            )
            onComplete()
        }
    }

    fun shareWallpaper(
        selection: WallpaperPreviewSelection,
        onComplete: () -> Unit = {}
    ) {
        touchPrivateActivity()
        _uiState.value = _uiState.value.copy(isSavingWallpaper = true)
        viewModelScope.launch {
            val bitmap = ChatWallpaperExporter.resolveBitmap(
                context = context,
                okHttpClient = okHttpClient,
                wallpaperId = selection.wallpaperId,
                imageUrl = selection.imageUrl,
                title = selection.title
            )
            val ok = if (bitmap != null) {
                try {
                    ChatWallpaperExporter.shareBitmap(
                        context = context,
                        bitmap = bitmap,
                        title = selection.title,
                        chooserTitle = lStr(R.string.action_share)
                    )
                } finally {
                    bitmap.recycle()
                }
            } else {
                false
            }
            _uiState.value = _uiState.value.copy(
                isSavingWallpaper = false,
                infoToast = if (ok) null else lStr(R.string.share_failed)
            )
            onComplete()
        }
    }

    fun setLocalGalleryWallpaper(uri: Uri) {
        touchPrivateActivity()
        _uiState.value = _uiState.value.copy(isSavingWallpaper = true)
        viewModelScope.launch {
            val label = lStr(R.string.wallpaper_local_label)
            val saved = ChatWallpaperOfflineStore.savePickedLocalImage(
                context = context,
                uri = uri,
                title = label
            )
            if (saved == null) {
                _uiState.value = _uiState.value.copy(
                    isSavingWallpaper = false,
                    infoToast = lStr(R.string.wallpaper_local_failed_notice)
                )
                return@launch
            }
            val (localId, localFile) = saved
            val previous = _uiState.value.sharedSettings
            val next = previous.copy(
                wallpaperId = localId,
                wallpaperImageUrl = "",
                wallpaperTitle = label,
                pendingWallpaperSync = false,
                updatedAtMs = System.currentTimeMillis()
            )
            ChatSharedSettingsStore.saveCached(context, conversationId, next)
            _uiState.value = _uiState.value.copy(
                sharedSettings = next,
                activeWallpaperLocalPath = localFile.absolutePath,
                isSavingWallpaper = false,
                infoToast = lStr(R.string.wallpaper_local_set_notice)
            )
        }
    }

    fun setSharedWallpaper(
        wallpaperId: String,
        wallpaperImageUrl: String = "",
        wallpaperTitle: String = ""
    ) {
        touchPrivateActivity()
        val previous = _uiState.value.sharedSettings

        if (wallpaperId.startsWith("local:")) {
            val localFile = ChatWallpaperOfflineStore.findLocalFile(context, wallpaperId)
            if (localFile != null) {
                val label = wallpaperTitle.ifBlank { lStrSync(R.string.wallpaper_local_label) }
                val localOnly = previous.copy(
                    wallpaperId = wallpaperId,
                    wallpaperImageUrl = "",
                    wallpaperTitle = label,
                    pendingWallpaperSync = false,
                    updatedAtMs = System.currentTimeMillis()
                )
                ChatSharedSettingsStore.saveCached(context, conversationId, localOnly)
                _uiState.value = _uiState.value.copy(
                    sharedSettings = localOnly,
                    activeWallpaperLocalPath = localFile.absolutePath,
                    isSavingWallpaper = false,
                    infoToast = lStrSync(R.string.wallpaper_local_set_notice)
                )
            } else {
                _uiState.value = _uiState.value.copy(
                    isSavingWallpaper = false,
                    infoToast = lStrSync(R.string.wallpaper_local_failed_notice)
                )
            }
            return
        }

        val cleanImageUrl = if (wallpaperId.startsWith("nw:")) wallpaperImageUrl else ""
        val cleanTitle = if (wallpaperId.startsWith("nw:")) wallpaperTitle else ""
        val localSaved = previous.copy(
            wallpaperId = wallpaperId,
            wallpaperImageUrl = cleanImageUrl,
            wallpaperTitle = cleanTitle,
            pendingWallpaperSync = true,
            updatedAtMs = System.currentTimeMillis()
        )
        ChatSharedSettingsStore.saveCached(context, conversationId, localSaved)
        val localPath = ChatWallpaperOfflineStore.findLocalFile(context, wallpaperId)?.absolutePath
        _uiState.value = _uiState.value.copy(
            sharedSettings = localSaved,
            activeWallpaperLocalPath = localPath,
            isSavingWallpaper = true
        )
        ensureRemoteWallpaperCachedOffline(localSaved)

        viewModelScope.launch {
            if (!networkMonitor.isOnline.value) {
                _uiState.value = _uiState.value.copy(
                    isSavingWallpaper = false,
                    infoToast = lStr(R.string.wallpaper_saved_offline_notice)
                )
                return@launch
            }
            ChatSharedSettingsStore.updateRemoteWallpaper(
                context = context,
                okHttpClient = okHttpClient,
                baseUrl = baseUrl,
                tokenStore = tokenStore,
                conversationId = conversationId,
                isPrivate = isPrivate,
                wallpaperId = wallpaperId,
                wallpaperImageUrl = cleanImageUrl,
                wallpaperTitle = cleanTitle
            ).onSuccess { saved ->
                _uiState.value = _uiState.value.copy(
                    sharedSettings = saved,
                    isSavingWallpaper = false,
                    infoToast = lStr(R.string.wallpaper_updated_notice)
                )
            }.onFailure {
                // Keep the selected wallpaper active locally and sync automatically when online
                _uiState.value = _uiState.value.copy(
                    isSavingWallpaper = false,
                    infoToast = lStr(R.string.wallpaper_saved_offline_notice)
                )
            }
        }
    }

    fun setLocalDisappearingSeconds(seconds: Int) {
        touchPrivateActivity()
        val updated = ChatSharedSettingsStore.updateLocalDisappearing(context, conversationId, seconds)
        _uiState.value = _uiState.value.copy(
            sharedSettings = updated,
            infoToast = lStrSync(
                R.string.disappearing_updated_notice,
                ChatSharedSettings.timerLabel(context, updated.disappearingSeconds)
            )
        )
        enforceLocalAutoDelete(messages.value)
    }

    private fun enforceLocalAutoDelete(list: List<Message>) {
        val settings = _uiState.value.sharedSettings
        val seconds = settings.disappearingSeconds
        val sinceMs = settings.disappearingSinceMs
        if (seconds <= 0 || sinceMs <= 0L) return
        val ttlMs = seconds * 1000L
        val nowMs = System.currentTimeMillis()
        val expiredIds = list.filter { msg ->
            !msg.id.startsWith("pending_") &&
                msg.createdAtMs >= sinceMs &&
                nowMs >= msg.createdAtMs + ttlMs &&
                autoDeletedIds.add(msg.id)
        }.map { it.id }
        if (expiredIds.isEmpty()) return
        _hiddenMessageIds.value = _hiddenMessageIds.value + expiredIds
        viewModelScope.launch {
            expiredIds.forEach { id ->
                runCatching {
                    if (isPrivate && privateChatRepository != null) {
                        privateChatRepository.deletePrivateMessageForMe(id)
                    } else {
                        messageRepository.deleteMessageForMe(id)
                    }
                }
            }
        }
    }

    fun toggleCallSelection(callId: String) {
        val current = _uiState.value.selectedCallIds
        val next = if (callId in current) current - callId else current + callId
        _uiState.value = _uiState.value.copy(selectedCallIds = next)
    }

    fun selectAllPeerCalls() {
        val allIds = peerCalls.value.map { it.callId }.toSet()
        _uiState.value = _uiState.value.copy(selectedCallIds = allIds)
    }

    fun exitCallSelectionMode() {
        _uiState.value = _uiState.value.copy(selectedCallIds = emptySet())
    }

    fun deleteCallRecord(callId: String) {
        val repo = callRepository ?: return
        viewModelScope.launch {
            repo.deleteCallRecord(callId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        selectedCallIds = _uiState.value.selectedCallIds - callId,
                        infoToast = lStr(R.string.call_history_deleted_notice)
                    )
                }
                .onFailure { err ->
                    val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(error = appErr)
                }
        }
    }

    fun deleteSelectedCallRecords() {
        val repo = callRepository ?: return
        val ids = _uiState.value.selectedCallIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repo.deleteCallRecords(ids)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        selectedCallIds = emptySet(),
                        infoToast = lStr(R.string.call_history_deleted_notice)
                    )
                }
                .onFailure { err ->
                    val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(error = appErr)
                }
        }
    }

    fun clearAllCallHistory() {
        val repo = callRepository ?: return
        viewModelScope.launch {
            repo.clearAllCallHistory()
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        selectedCallIds = emptySet(),
                        infoToast = lStr(R.string.call_history_cleared_notice)
                    )
                }
                .onFailure { err ->
                    val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(error = appErr)
                }
        }
    }

    // 10-Action Conversation Menu Support
    fun viewPeerProfile() {
        touchPrivateActivity()
        _uiState.value = _uiState.value.copy(peerProfileModal = PeerProfileModalState(isLoading = true))
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.getPrivatePeerProfile(conversationId)
            } else {
                chatRepository.getPeerProfile(conversationId)
            }
            res.onSuccess { profile ->
                _uiState.value = _uiState.value.copy(
                    peerProfileModal = PeerProfileModalState(isLoading = false, profile = profile)
                )
            }.onFailure { err ->
                val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                val localizedCtx = lCtx()
                _uiState.value = _uiState.value.copy(
                    peerProfileModal = PeerProfileModalState(
                        isLoading = false,
                        errorMessage = appErr.toLocalizedMessage(localizedCtx)
                    )
                )
            }
        }
    }

    fun dismissPeerProfile() {
        _uiState.value = _uiState.value.copy(peerProfileModal = null)
    }

    fun setMutedUntil(mutedUntilMs: Long?) {
        touchPrivateActivity()
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.setPrivateMutedUntil(conversationId, mutedUntilMs)
            } else {
                chatRepository.setMutedUntil(conversationId, mutedUntilMs)
            }
            res.onSuccess {
                _uiState.value = _uiState.value.copy(
                    infoToast = if (mutedUntilMs != null) {
                        lStr(R.string.chat_notice_muted)
                    } else {
                        lStr(R.string.chat_notice_unmuted)
                    }
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(error = (err as? AppException)?.appError ?: AppError.ServerError())
            }
        }
    }

    fun setCustomSound(soundUri: String?, soundLabel: String?) {
        touchPrivateActivity()
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.setPrivateCustomSound(conversationId, soundUri, soundLabel)
            } else {
                chatRepository.setCustomSound(conversationId, soundUri, soundLabel)
            }
            res.onSuccess {
                _uiState.value = _uiState.value.copy(
                    infoToast = soundLabel ?: lStr(R.string.chat_notice_sound_reset)
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(error = (err as? AppException)?.appError ?: AppError.ServerError())
            }
        }
    }

    fun togglePin(currentlyPinned: Boolean) {
        touchPrivateActivity()
        val nextPinned = !currentlyPinned
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.setPrivatePinned(conversationId, nextPinned)
            } else {
                chatRepository.setPinned(conversationId, nextPinned)
            }
            res.onSuccess {
                _uiState.value = _uiState.value.copy(
                    infoToast = if (nextPinned) {
                        lStr(R.string.chat_notice_pinned)
                    } else {
                        lStr(R.string.chat_notice_unpinned)
                    }
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(error = (err as? AppException)?.appError ?: AppError.ServerError())
            }
        }
    }

    fun toggleMarkUnread(currentlyUnread: Boolean) {
        touchPrivateActivity()
        val nextUnread = !currentlyUnread
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.setPrivateMarkedUnread(conversationId, nextUnread)
            } else {
                chatRepository.setMarkedUnread(conversationId, nextUnread)
            }
            res.onSuccess {
                _uiState.value = _uiState.value.copy(
                    infoToast = if (nextUnread) {
                        lStr(R.string.chat_notice_marked_unread)
                    } else {
                        lStr(R.string.chat_notice_marked_read)
                    }
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(error = (err as? AppException)?.appError ?: AppError.ServerError())
            }
        }
    }

    fun toggleArchive(currentlyArchived: Boolean) {
        touchPrivateActivity()
        val nextArchived = !currentlyArchived
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.setPrivateArchived(conversationId, nextArchived)
            } else {
                chatRepository.setArchived(conversationId, nextArchived)
            }
            res.onSuccess {
                _uiState.value = _uiState.value.copy(
                    infoToast = if (nextArchived) {
                        lStr(R.string.chat_notice_archived)
                    } else {
                        lStr(R.string.chat_notice_unarchived)
                    }
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(error = (err as? AppException)?.appError ?: AppError.ServerError())
            }
        }
    }

    fun clearChat() {
        touchPrivateActivity()
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.clearPrivateConversation(conversationId)
            } else {
                chatRepository.clearConversation(conversationId)
            }
            res.onSuccess {
                _uiState.value = _uiState.value.copy(infoToast = lStr(R.string.chat_notice_cleared))
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(error = (err as? AppException)?.appError ?: AppError.ServerError())
            }
        }
    }

    fun deleteChat() {
        touchPrivateActivity()
        viewModelScope.launch {
            val res = if (isPrivate && privateChatRepository != null) {
                privateChatRepository.deletePrivateConversation(conversationId)
            } else {
                chatRepository.deleteConversation(conversationId)
            }
            res.onSuccess {
                _uiState.value = _uiState.value.copy(
                    conversationDeleted = true,
                    infoToast = if (isPrivate) {
                        lStr(R.string.chat_notice_private_deleted)
                    } else {
                        lStr(R.string.chat_notice_deleted)
                    }
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(error = (err as? AppException)?.appError ?: AppError.ServerError())
            }
        }
    }

    fun moveToPrivateChat() {
        if (isPrivate) return
        viewModelScope.launch {
            chatRepository.moveToPrivateChat(conversationId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        conversationDeleted = true,
                        infoToast = lStr(R.string.chat_moved_to_private_notice)
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(error = (err as? AppException)?.appError ?: AppError.ServerError())
                }
        }
    }

    fun moveToRegularChat() {
        if (!isPrivate || privateChatRepository == null) return
        touchPrivateActivity()
        viewModelScope.launch {
            privateChatRepository.moveToRegularChat(conversationId)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        conversationDeleted = true,
                        infoToast = lStr(R.string.chat_moved_to_regular_notice)
                    )
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(error = (err as? AppException)?.appError ?: AppError.ServerError())
                }
        }
    }

    fun toggleBlockPeer(currentlyBlocked: Boolean) {
        viewModelScope.launch {
            val res = if (currentlyBlocked) {
                safetyRepository.unblockUser(peerUserId)
            } else {
                safetyRepository.blockUser(peerUserId)
            }
            res.onSuccess {
                _uiState.value = _uiState.value.copy(
                    infoToast = if (currentlyBlocked) {
                        lStr(R.string.chat_notice_unblocked)
                    } else {
                        lStr(R.string.chat_notice_blocked)
                    }
                )
                refreshConversationState()
            }.onFailure { err ->
                val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                _uiState.value = _uiState.value.copy(error = appErr)
            }
        }
    }

    fun report(messageId: String?, reason: String, details: String? = null) {
        viewModelScope.launch {
            safetyRepository.report(peerUserId, messageId, reason, details)
                .onSuccess {
                    val prefs = runCatching { prefsStore.current() }
                        .getOrDefault(com.mychattingpro.core.datastore.AppPreferences())
                    val peerLabel = conversation.value?.peerDisplayName?.takeIf { it.isNotBlank() }
                        ?: lStr(R.string.app_name)
                    notificationManager?.showReportSubmittedNotification(
                        peerName = peerLabel,
                        reason = reason,
                        details = details,
                        prefs = prefs,
                        eventId = "report_${peerUserId}_${System.currentTimeMillis()}"
                    )
                    _uiState.value = _uiState.value.copy(
                        infoToast = lStr(R.string.chat_notice_report_submitted)
                    )
                }
                .onFailure { err ->
                    val appErr = (err as? AppException)?.appError ?: AppError.ServerError()
                    _uiState.value = _uiState.value.copy(error = appErr)
                }
        }
    }

    fun clearError() {
        voiceRecorder.clearError()
        _uiState.value = _uiState.value.copy(error = null, infoToast = null)
    }

    private fun updateProgress(clientId: String, progress: Float) {
        _uiState.value = _uiState.value.copy(
            uploadProgressByClientId = _uiState.value.uploadProgressByClientId + (clientId to progress)
        )
    }

    private fun clearProgress(clientId: String) {
        _uiState.value = _uiState.value.copy(
            uploadProgressByClientId = _uiState.value.uploadProgressByClientId - clientId
        )
    }

    private fun stopAudioPlayback() {
        audioLoadJob?.cancel()
        audioLoadJob = null
        audioProgressJob?.cancel()
        audioProgressJob = null
        runCatching {
            if (audioPlayer?.isPlaying == true) {
                audioPlayer?.stop()
            }
            audioPlayer?.release()
        }
        audioPlayer = null
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            abandonPlaybackFocus(am)
        }
        _uiState.value = _uiState.value.copy(
            activeAudioMessageId = null,
            isAudioPlaying = false,
            isAudioPaused = false,
            isAudioLoading = false,
            audioPositionMs = 0L,
            audioDurationMs = 0L
        )
    }

    private fun requestPlaybackFocus(am: AudioManager) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(playbackFocusListener)
                    .build()
                playbackFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(playbackFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        }
    }

    private fun abandonPlaybackFocus(am: AudioManager) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                playbackFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                playbackFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(playbackFocusListener)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        pendingUndoDeleteJob?.cancel()
        val pendingId = pendingUndoDeleteId
        if (pendingId != null) {
            pendingUndoDeleteId = null
            // Commit pending one-sided delete cleanly via GlobalScope-free short IO call?
            // Use messageRepository directly in a standalone CoroutineScope so it persists even after leaving.
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    if (isPrivate && privateChatRepository != null) {
                        privateChatRepository.deletePrivateMessageForMe(pendingId)
                    } else {
                        messageRepository.deleteMessageForMe(pendingId)
                    }
                }
            }
        }
        stopAudioPlayback()
        voiceRecorder.release()
        uploadJobs.values.forEach { it.cancel() }
        uploadJobs.clear()
    }
}
