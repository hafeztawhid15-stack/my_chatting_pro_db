package com.mychattingpro.features.ai

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.mychattingpro.core.localization.AppLanguage
import com.mychattingpro.core.localization.LocaleManager
import com.mychattingpro.core.network.AiAttachmentDto
import com.mychattingpro.core.network.AiChatHistoryItemDto
import com.mychattingpro.core.network.AiChatRequestDto
import com.mychattingpro.core.network.CloudflareApiService
import com.mychattingpro.core.network.NetworkMonitor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class AiThinkingStatus {
    PREPARING,
    SEARCHING_WEB,
    CONNECTING_MAPS
}

class GtsacmAiViewModel(
    private val appContext: Context,
    private val apiService: CloudflareApiService,
    private val userId: String,
    private val currentLanguage: () -> AppLanguage = { AppLanguage.BENGALI },
    private val networkMonitor: NetworkMonitor? = null
) : ViewModel() {

    private fun lStr(@StringRes resId: Int, vararg args: Any): String =
        LocaleManager.localizedString(appContext, currentLanguage(), resId, *args)

    private val _sessions = MutableStateFlow<List<AiChatSession>>(emptyList())
    val sessions: StateFlow<List<AiChatSession>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val _activeSessionTitle = MutableStateFlow("")
    val activeSessionTitle: StateFlow<String> = _activeSessionTitle.asStateFlow()

    private val _messages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val messages: StateFlow<List<AiChatMessage>> = _messages.asStateFlow()

    private val _stagedMedia = MutableStateFlow<StagedAiMedia?>(null)
    val stagedMedia: StateFlow<StagedAiMedia?> = _stagedMedia.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _isSearchingWeb = MutableStateFlow(false)
    val isSearchingWeb: StateFlow<Boolean> = _isSearchingWeb.asStateFlow()

    private val _thinkingStatus = MutableStateFlow(AiThinkingStatus.PREPARING)
    val thinkingStatus: StateFlow<AiThinkingStatus> = _thinkingStatus.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val settingsStore = GtsacmAiSettingsStore(appContext)
    private val _selectedAiLanguage = MutableStateFlow(
        AiLanguageOption.fromCode(settingsStore.loadLanguageCode())
    )
    val selectedAiLanguage: StateFlow<AiLanguageOption> = _selectedAiLanguage.asStateFlow()

    private val _selectedVoiceGender = MutableStateFlow(
        AiVoiceGender.fromCode(settingsStore.loadVoiceGenderCode())
    )
    val selectedVoiceGender: StateFlow<AiVoiceGender> = _selectedVoiceGender.asStateFlow()

    private val _selectedModel = MutableStateFlow(
        AiModelOption.fromId(settingsStore.loadModelId())
    )
    val selectedModel: StateFlow<AiModelOption> = _selectedModel.asStateFlow()

    private val _fallbackOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = networkMonitor?.isOnline ?: _fallbackOnline.asStateFlow()

    private val callHistory = mutableListOf<AiChatHistoryItemDto>()
    private var activeCallSessionId: String? = null
    @Volatile
    private var historyClearEpoch: Long = 0L

    init {
        viewModelScope.launch {
            val loaded = GtsacmAiMediaHelper.loadSessionsState(appContext, userId)
            _sessions.value = loaded.sessions
            _activeSessionId.value = loaded.activeSessionId
            val active = loaded.sessions.firstOrNull { it.id == loaded.activeSessionId }
            _messages.value = active?.messages.orEmpty()
            _activeSessionTitle.value = active?.title.orEmpty()
        }
        networkMonitor?.let { monitor ->
            viewModelScope.launch {
                var wasOnline = monitor.isOnline.value
                monitor.isOnline.collect { online ->
                    if (online && !wasOnline) {
                        retryPendingOfflineMessageIfAny()
                    }
                    wasOnline = online
                }
            }
        }
    }

    fun setAiLanguage(code: String) {
        val option = AiLanguageOption.fromCode(code)
        settingsStore.saveLanguageCode(option.code)
        _selectedAiLanguage.value = option
    }

    fun setAiVoiceGender(gender: AiVoiceGender) {
        settingsStore.saveVoiceGenderCode(gender.code)
        _selectedVoiceGender.value = gender
    }

    fun setAiModel(modelId: String) {
        val option = AiModelOption.fromId(modelId)
        settingsStore.saveModelId(option.id)
        _selectedModel.value = option
    }

    fun appLanguage(): AppLanguage = currentLanguage()

    fun stageMedia(uri: Uri, mimeType: String?) {
        val resolvedMime = mimeType?.lowercase().orEmpty()
        val isVideo = resolvedMime.startsWith("video/") ||
            uri.toString().lowercase().let { it.endsWith(".mp4") || it.endsWith(".3gp") || it.endsWith(".mkv") }
        _stagedMedia.value = StagedAiMedia(
            uri = uri,
            mimeType = resolvedMime.ifBlank { if (isVideo) "video/mp4" else "image/jpeg" },
            isVideo = isVideo
        )
        _errorMessage.value = null
    }

    fun clearStagedMedia() {
        _stagedMedia.value = null
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun startNewChat() {
        if (_isSending.value) return
        _stagedMedia.value = null
        _errorMessage.value = null
        // Reset active view to a fresh blank draft session; it is persisted once the user sends a message
        _activeSessionId.value = null
        _activeSessionTitle.value = ""
        _messages.value = emptyList()
        viewModelScope.launch {
            GtsacmAiMediaHelper.saveSessionsState(
                appContext,
                userId,
                AiSessionsState(activeSessionId = null, sessions = _sessions.value)
            )
        }
    }

    fun openSession(sessionId: String) {
        if (_isSending.value) return
        val target = _sessions.value.firstOrNull { it.id == sessionId } ?: return
        _stagedMedia.value = null
        _errorMessage.value = null
        _activeSessionId.value = target.id
        _activeSessionTitle.value = target.title
        _messages.value = target.messages
        viewModelScope.launch {
            GtsacmAiMediaHelper.saveSessionsState(
                appContext,
                userId,
                AiSessionsState(activeSessionId = target.id, sessions = _sessions.value)
            )
        }
    }

    fun renameSession(sessionId: String, newTitle: String) {
        val cleaned = newTitle.replace(Regex("\\s+"), " ").trim().take(60)
        if (cleaned.isBlank()) return
        val updated = _sessions.value.map { session ->
            if (session.id == sessionId) session.copy(title = cleaned) else session
        }
        _sessions.value = updated
        if (_activeSessionId.value == sessionId) {
            _activeSessionTitle.value = cleaned
        }
        viewModelScope.launch {
            GtsacmAiMediaHelper.saveSessionsState(
                appContext,
                userId,
                AiSessionsState(activeSessionId = _activeSessionId.value, sessions = updated)
            )
        }
    }

    fun deleteSession(sessionId: String) {
        val target = _sessions.value.firstOrNull { it.id == sessionId } ?: return
        val thumbsToDelete = target.messages.map { it.thumbnailPath }
        val remaining = _sessions.value.filterNot { it.id == sessionId }
        _sessions.value = remaining

        if (_activeSessionId.value == sessionId) {
            val nextActive = remaining.firstOrNull()
            _activeSessionId.value = nextActive?.id
            _activeSessionTitle.value = nextActive?.title.orEmpty()
            _messages.value = nextActive?.messages.orEmpty()
            _stagedMedia.value = null
            _errorMessage.value = null
        }

        viewModelScope.launch {
            GtsacmAiMediaHelper.deleteThumbnails(thumbsToDelete)
            if (remaining.isEmpty()) {
                GtsacmAiMediaHelper.clearAllSessionsAndThumbs(appContext, userId)
            } else {
                GtsacmAiMediaHelper.saveSessionsState(
                    appContext,
                    userId,
                    AiSessionsState(activeSessionId = _activeSessionId.value, sessions = remaining)
                )
            }
        }
    }

    fun needsLocationPermissionFor(rawText: String): Boolean {
        return isLikelyMapsOrLocationQuery(rawText) &&
            !GtsacmAiLocationHelper.hasLocationPermission(appContext)
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        val media = _stagedMedia.value
        if (_isSending.value || (text.isBlank() && media == null)) return

        val initialStatus = classifyThinkingStatus(text)
        _isSending.value = true
        _thinkingStatus.value = initialStatus
        _isSearchingWeb.value = initialStatus != AiThinkingStatus.PREPARING
        _errorMessage.value = null
        _stagedMedia.value = null

        val requestEpoch = historyClearEpoch
        viewModelScope.launch {
            var activeSessionIdForStatus: String? = null
            var userMsgIdForStatus: String? = null
            try {
                val prepared = media?.let { GtsacmAiMediaHelper.prepareMedia(appContext, it, userId) }
                if (requestEpoch != historyClearEpoch) {
                    prepared?.thumbnailPath?.let { GtsacmAiMediaHelper.deleteThumbnails(listOf(it)) }
                    return@launch
                }
                val userMsg = AiChatMessage(
                    isUser = true,
                    text = text,
                    thumbnailPath = prepared?.thumbnailPath,
                    isVideo = prepared?.isVideo == true,
                    deliveryStatus = "SENDING"
                )
                userMsgIdForStatus = userMsg.id

                val currentMessages = _messages.value
                val historySnapshot = currentMessages
                    .filterNot { it.isUser && (it.deliveryStatus == "FAILED" || it.deliveryStatus == "SENDING") }
                    .takeLast(8)
                    .map { msg ->
                        AiChatHistoryItemDto(
                            role = if (msg.isUser) "user" else "model",
                            text = msg.text.ifBlank {
                                if (msg.isVideo) "[Shared a video]" else "[Shared an image]"
                            }.take(1200)
                        )
                    }

                val nowMs = System.currentTimeMillis()
                val existingId = _activeSessionId.value
                val existingSession = existingId?.let { id ->
                    _sessions.value.firstOrNull { it.id == id }
                }

                val updatedWithUser = currentMessages + userMsg
                val sessionId: String
                val sessionTitle: String
                val updatedSessionsWithUser: List<AiChatSession>

                if (existingSession != null) {
                    sessionId = existingSession.id
                    sessionTitle = existingSession.title.ifBlank {
                        GtsacmAiMediaHelper.buildSessionTitle(
                            text = text,
                            isVideo = prepared?.isVideo == true,
                            hasMedia = prepared != null,
                            fallbackPhoto = lStr(R.string.gtsacm_ai_untitled_photo),
                            fallbackVideo = lStr(R.string.gtsacm_ai_untitled_video),
                            fallbackDefault = lStr(R.string.gtsacm_ai_new_chat)
                        )
                    }
                    val updatedSession = existingSession.copy(
                        title = sessionTitle,
                        messages = updatedWithUser,
                        updatedAtMs = nowMs
                    )
                    updatedSessionsWithUser = listOf(updatedSession) +
                        _sessions.value.filterNot { it.id == sessionId }
                } else {
                    sessionTitle = GtsacmAiMediaHelper.buildSessionTitle(
                        text = text,
                        isVideo = prepared?.isVideo == true,
                        hasMedia = prepared != null,
                        fallbackPhoto = lStr(R.string.gtsacm_ai_untitled_photo),
                        fallbackVideo = lStr(R.string.gtsacm_ai_untitled_video),
                        fallbackDefault = lStr(R.string.gtsacm_ai_new_chat)
                    )
                    val newSession = AiChatSession(
                        title = sessionTitle,
                        messages = updatedWithUser,
                        createdAtMs = nowMs,
                        updatedAtMs = nowMs
                    )
                    sessionId = newSession.id
                    updatedSessionsWithUser = listOf(newSession) + _sessions.value
                }

                activeSessionIdForStatus = sessionId
                _activeSessionId.value = sessionId
                _activeSessionTitle.value = sessionTitle
                _messages.value = updatedWithUser
                _sessions.value = updatedSessionsWithUser
                GtsacmAiMediaHelper.saveSessionsState(
                    appContext,
                    userId,
                    AiSessionsState(activeSessionId = sessionId, sessions = updatedSessionsWithUser)
                )

                val localeCode = currentLanguage().code
                val aiLang = _selectedAiLanguage.value
                val clock = buildClientClock()
                val deviceLocation = if (needsDeviceGpsFor(text)) {
                    GtsacmAiLocationHelper.getBestLocationOrNull(appContext)
                } else {
                    null
                }
                val response = apiService.chatWithGtsacmAi(
                    AiChatRequestDto(
                        message = text.ifBlank { null },
                        history = historySnapshot,
                        attachments = prepared?.attachments.orEmpty(),
                        mode = "chat",
                        locale = localeCode,
                        clientTimeZone = clock.first,
                        clientLocalDateTime = clock.second,
                        clientDayOfWeek = clock.third,
                        languageMode = if (aiLang.isAuto) "auto" else "fixed",
                        targetLanguageName = if (aiLang.isAuto) null else aiLang.englishName,
                        model = _selectedModel.value.id,
                        clientLatitude = deviceLocation?.latitude,
                        clientLongitude = deviceLocation?.longitude,
                        clientLocationLabel = deviceLocation?.addressLabel,
                        clientLocationAccuracyM = deviceLocation?.accuracyMeters?.toInt()
                    )
                )

                val mappedSources = response.sources
                    .filter { it.url.startsWith("http://") || it.url.startsWith("https://") }
                    .map { AiWebSource(title = it.title.ifBlank { it.url }, url = it.url) }

                val replyText = response.reply.trim()
                if (replyText.isBlank()) {
                    throw IllegalStateException(lStr(R.string.gtsacm_ai_err_generic))
                }
                val aiMsg = AiChatMessage(
                    isUser = false,
                    text = replyText,
                    sources = mappedSources
                )
                if (requestEpoch != historyClearEpoch) return@launch
                val targetSession = _sessions.value.firstOrNull { it.id == sessionId } ?: return@launch
                val baseMessages = targetSession.messages.map { m ->
                    if (m.id == userMsg.id) m.copy(deliveryStatus = "READ") else m
                }
                val finalMessages = baseMessages + aiMsg
                val finishedMs = System.currentTimeMillis()
                val updatedFinalSession = targetSession.copy(
                    messages = finalMessages,
                    updatedAtMs = finishedMs
                )
                val finalSessions = listOf(updatedFinalSession) +
                    _sessions.value.filterNot { it.id == sessionId }

                _sessions.value = finalSessions
                if (_activeSessionId.value == sessionId) {
                    _messages.value = finalMessages
                }
                GtsacmAiMediaHelper.saveSessionsState(
                    appContext,
                    userId,
                    AiSessionsState(activeSessionId = _activeSessionId.value, sessions = finalSessions)
                )
            } catch (t: Throwable) {
                if (requestEpoch != historyClearEpoch) return@launch
                val isOfflineError = t is IOException || networkMonitor?.isOnline?.value == false
                val targetSessionId = activeSessionIdForStatus
                val targetMsgId = userMsgIdForStatus
                if (targetSessionId != null && targetMsgId != null) {
                    updateUserMessageStatus(
                        sessionId = targetSessionId,
                        messageId = targetMsgId,
                        newStatus = if (isOfflineError) "SENDING" else "FAILED"
                    )
                }
                _errorMessage.value = mapErrorMessage(t)
            } finally {
                _isSending.value = false
                _isSearchingWeb.value = false
                _thinkingStatus.value = AiThinkingStatus.PREPARING
            }
        }
    }

    private suspend fun updateUserMessageStatus(
        sessionId: String,
        messageId: String,
        newStatus: String
    ) {
        val updatedSessions = _sessions.value.map { session ->
            if (session.id != sessionId) session
            else session.copy(
                messages = session.messages.map { m ->
                    if (m.id == messageId) m.copy(deliveryStatus = newStatus) else m
                }
            )
        }
        _sessions.value = updatedSessions
        if (_activeSessionId.value == sessionId) {
            _messages.value = updatedSessions.firstOrNull { it.id == sessionId }?.messages.orEmpty()
        }
        GtsacmAiMediaHelper.saveSessionsState(
            appContext,
            userId,
            AiSessionsState(activeSessionId = _activeSessionId.value, sessions = updatedSessions)
        )
    }

    private suspend fun retryPendingOfflineMessageIfAny() {
        if (_isSending.value) return
        val sessionId = _activeSessionId.value ?: return
        val session = _sessions.value.firstOrNull { it.id == sessionId } ?: return
        val pendingMsg = session.messages.lastOrNull {
            it.isUser &&
                (it.deliveryStatus == "SENDING" || it.deliveryStatus == "FAILED") &&
                it.text.isNotBlank() &&
                it.thumbnailPath == null
        } ?: return

        val retryStatus = classifyThinkingStatus(pendingMsg.text)
        _isSending.value = true
        _thinkingStatus.value = retryStatus
        _isSearchingWeb.value = retryStatus != AiThinkingStatus.PREPARING
        _errorMessage.value = null
        try {
            val historySnapshot = session.messages
                .filterNot {
                    it.id == pendingMsg.id ||
                        (it.isUser && (it.deliveryStatus == "FAILED" || it.deliveryStatus == "SENDING"))
                }
                .takeLast(12)
                .map { msg ->
                    AiChatHistoryItemDto(
                        role = if (msg.isUser) "user" else "model",
                        text = msg.text.ifBlank {
                            if (msg.isVideo) "[Shared a video]" else "[Shared an image]"
                        }
                    )
                }
            val aiLang = _selectedAiLanguage.value
            val clock = buildClientClock()
            val deviceLocation = if (needsDeviceGpsFor(pendingMsg.text)) {
                GtsacmAiLocationHelper.getBestLocationOrNull(appContext)
            } else {
                null
            }
            val response = apiService.chatWithGtsacmAi(
                AiChatRequestDto(
                    message = pendingMsg.text,
                    history = historySnapshot,
                    attachments = emptyList(),
                    mode = "chat",
                    locale = currentLanguage().code,
                    clientTimeZone = clock.first,
                    clientLocalDateTime = clock.second,
                    clientDayOfWeek = clock.third,
                    languageMode = if (aiLang.isAuto) "auto" else "fixed",
                    targetLanguageName = if (aiLang.isAuto) null else aiLang.englishName,
                    model = _selectedModel.value.id,
                    clientLatitude = deviceLocation?.latitude,
                    clientLongitude = deviceLocation?.longitude,
                    clientLocationLabel = deviceLocation?.addressLabel,
                    clientLocationAccuracyM = deviceLocation?.accuracyMeters?.toInt()
                )
            )
            val mappedSources = response.sources
                .filter { it.url.startsWith("http://") || it.url.startsWith("https://") }
                .map { AiWebSource(title = it.title.ifBlank { it.url }, url = it.url) }
            val retryReplyText = response.reply.trim()
            if (retryReplyText.isBlank()) {
                throw IllegalStateException(lStr(R.string.gtsacm_ai_err_generic))
            }
            val aiMsg = AiChatMessage(
                isUser = false,
                text = retryReplyText,
                sources = mappedSources
            )
            val latestSession = _sessions.value.firstOrNull { it.id == sessionId } ?: session
            val finalMessages = latestSession.messages.map { m ->
                if (m.id == pendingMsg.id) m.copy(deliveryStatus = "READ") else m
            } + aiMsg
            val updatedFinal = latestSession.copy(
                messages = finalMessages,
                updatedAtMs = System.currentTimeMillis()
            )
            val finalSessions = listOf(updatedFinal) + _sessions.value.filterNot { it.id == sessionId }
            _sessions.value = finalSessions
            if (_activeSessionId.value == sessionId) {
                _messages.value = finalMessages
            }
            GtsacmAiMediaHelper.saveSessionsState(
                appContext,
                userId,
                AiSessionsState(activeSessionId = _activeSessionId.value, sessions = finalSessions)
            )
        } catch (t: Throwable) {
            val isOfflineError = t is IOException || networkMonitor?.isOnline?.value == false
            updateUserMessageStatus(
                sessionId = sessionId,
                messageId = pendingMsg.id,
                newStatus = if (isOfflineError) "SENDING" else "FAILED"
            )
        } finally {
            _isSending.value = false
            _isSearchingWeb.value = false
            _thinkingStatus.value = AiThinkingStatus.PREPARING
        }
    }

    suspend fun sendCallTurn(
        spokenText: String,
        cameraFramesBase64: List<String>,
        isVideo: Boolean,
        sharedPhotoBase64: String? = null
    ): Result<String> {
        val cleanedSpeech = spokenText.trim()
        return runCatching {
            val attachments = buildList {
                if (isVideo) {
                    cameraFramesBase64
                        .filter { it.isNotBlank() }
                        .distinct()
                        .takeLast(2)
                        .forEach { frame ->
                            add(
                                AiAttachmentDto(
                                    mimeType = "image/jpeg",
                                    dataBase64 = frame,
                                    kind = "camera_frame"
                                )
                            )
                        }
                }
                if (!sharedPhotoBase64.isNullOrBlank()) {
                    add(
                        AiAttachmentDto(
                            mimeType = "image/jpeg",
                            dataBase64 = sharedPhotoBase64,
                            kind = "image"
                        )
                    )
                }
            }

            if (cleanedSpeech.isBlank() && attachments.isEmpty()) {
                throw IllegalArgumentException("Empty call turn")
            }

            val effectiveMessage = when {
                cleanedSpeech.isNotBlank() -> cleanedSpeech
                !sharedPhotoBase64.isNullOrBlank() ->
                    "Look closely at the photo I just shared and tell me concisely what you see."
                isVideo && attachments.isNotEmpty() ->
                    "Look carefully at my live camera frame right now and answer naturally about what you see in front of the camera."
                else -> null
            }

            val clock = buildClientClock()
            val aiLang = _selectedAiLanguage.value
            val deviceLocation = if (cleanedSpeech.isNotBlank() && isLikelyMapsOrLocationQuery(cleanedSpeech)) {
                GtsacmAiLocationHelper.getBestLocationOrNull(appContext)
            } else {
                null
            }
            val response = apiService.chatWithGtsacmAi(
                AiChatRequestDto(
                    message = effectiveMessage,
                    history = callHistory.takeLast(12),
                    attachments = attachments,
                    mode = if (isVideo) "video_call" else "audio_call",
                    locale = currentLanguage().code,
                    clientTimeZone = clock.first,
                    clientLocalDateTime = clock.second,
                    clientDayOfWeek = clock.third,
                    languageMode = if (aiLang.isAuto) "auto" else "fixed",
                    targetLanguageName = if (aiLang.isAuto) null else aiLang.englishName,
                    model = _selectedModel.value.id,
                    clientLatitude = deviceLocation?.latitude,
                    clientLongitude = deviceLocation?.longitude,
                    clientLocationLabel = deviceLocation?.addressLabel,
                    clientLocationAccuracyM = deviceLocation?.accuracyMeters?.toInt()
                )
            )

            val reply = response.reply.trim()
            if (reply.isBlank()) {
                throw IllegalStateException(lStr(R.string.gtsacm_ai_err_generic))
            }
            val historyUserText = when {
                cleanedSpeech.isNotBlank() -> cleanedSpeech
                !sharedPhotoBase64.isNullOrBlank() -> "[Shared a photo during the call]"
                else -> "[Showed live camera view]"
            }
            callHistory.add(AiChatHistoryItemDto(role = "user", text = historyUserText))
            callHistory.add(AiChatHistoryItemDto(role = "model", text = reply))
            if (callHistory.size > 14) {
                repeat(callHistory.size - 14) { callHistory.removeAt(0) }
            }
            appendCallTurnToHistory(
                userText = historyUserText,
                aiReply = reply,
                isVideo = isVideo
            )
            reply
        }.recoverCatching { throwable ->
            throw IllegalStateException(mapErrorMessage(throwable), throwable)
        }
    }

    private fun appendCallTurnToHistory(userText: String, aiReply: String, isVideo: Boolean) {
        val nowMs = System.currentTimeMillis()
        val userMsg = AiChatMessage(isUser = true, text = userText, timestampMs = nowMs)
        val aiMsg = AiChatMessage(isUser = false, text = aiReply, timestampMs = nowMs + 1L)
        val existingId = activeCallSessionId
        val existing = existingId?.let { id -> _sessions.value.firstOrNull { it.id == id } }

        val updatedSession = if (existing != null) {
            existing.copy(
                messages = existing.messages + userMsg + aiMsg,
                updatedAtMs = nowMs,
                isCallSession = true,
                isVideoCall = existing.isVideoCall || isVideo
            )
        } else {
            val title = lStr(
                if (isVideo) R.string.gtsacm_ai_video_call_title
                else R.string.gtsacm_ai_audio_call_title
            )
            AiChatSession(
                title = title,
                messages = listOf(userMsg, aiMsg),
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
                isCallSession = true,
                isVideoCall = isVideo
            )
        }
        activeCallSessionId = updatedSession.id
        val updatedList = listOf(updatedSession) + _sessions.value.filterNot { it.id == updatedSession.id }
        _sessions.value = updatedList
        viewModelScope.launch {
            GtsacmAiMediaHelper.saveSessionsState(
                appContext,
                userId,
                AiSessionsState(activeSessionId = _activeSessionId.value, sessions = updatedList)
            )
        }
    }

    fun seedCallGreeting(greeting: String) {
        callHistory.clear()
        activeCallSessionId = null
        val cleaned = greeting.trim()
        if (cleaned.isNotBlank()) {
            callHistory.add(AiChatHistoryItemDto(role = "model", text = cleaned))
        }
    }

    fun resetCallHistory() {
        callHistory.clear()
        activeCallSessionId = null
    }

    fun clearCurrentChat() {
        val id = _activeSessionId.value
        if (id == null) {
            _messages.value = emptyList()
            _stagedMedia.value = null
            _errorMessage.value = null
            return
        }
        deleteSession(id)
    }

    fun clearAllHistory() {
        historyClearEpoch += 1L
        callHistory.clear()
        activeCallSessionId = null
        _sessions.value = emptyList()
        _activeSessionId.value = null
        _activeSessionTitle.value = ""
        _messages.value = emptyList()
        _stagedMedia.value = null
        _errorMessage.value = null
        viewModelScope.launch {
            GtsacmAiMediaHelper.clearAllSessionsAndThumbs(appContext, userId)
        }
    }

    private fun mapErrorMessage(t: Throwable): String {
        return when (t) {
            is HttpException -> {
                val errBody = runCatching { t.response()?.errorBody()?.string() }.getOrNull().orEmpty()
                val detail = extractSafeErrorDetail(errBody)
                when {
                    t.code() == 503 || errBody.contains("ai_not_configured") ->
                        lStr(R.string.gtsacm_ai_err_not_configured)
                    t.code() == 429 || errBody.contains("rate_limited") ->
                        lStr(R.string.gtsacm_ai_err_rate_limited)
                    t.code() == 413 || errBody.contains("too_large") ->
                        lStr(R.string.gtsacm_ai_err_media_large)
                    detail.isNotBlank() ->
                        "${lStr(R.string.gtsacm_ai_err_generic)} (HTTP ${t.code()}: $detail)"
                    else ->
                        "${lStr(R.string.gtsacm_ai_err_generic)} (HTTP ${t.code()})"
                }
            }
            is IOException -> lStr(R.string.gtsacm_ai_err_network)
            else -> lStr(R.string.gtsacm_ai_err_generic)
        }
    }

    private fun extractSafeErrorDetail(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        val parsed = runCatching {
            org.json.JSONObject(rawBody).optString("message").trim()
        }.getOrDefault("")
        return parsed
            .replace(Regex("AIza[0-9A-Za-z_-]{10,}"), "[redacted]")
            .replace(Regex("\\s+"), " ")
            .take(120)
    }

    private fun buildClientClock(): Triple<String, String, String> {
        val now = Date()
        val tz = TimeZone.getDefault()
        val dateTimeFmt = SimpleDateFormat("yyyy-MM-dd hh:mm:ss a (z)", Locale.ENGLISH).apply {
            timeZone = tz
        }
        val dayFmt = SimpleDateFormat("EEEE", Locale.ENGLISH).apply {
            timeZone = tz
        }
        return Triple(tz.id, dateTimeFmt.format(now), dayFmt.format(now))
    }

    private fun classifyThinkingStatus(raw: String): AiThinkingStatus {
        return when {
            isLikelyMapsOrLocationQuery(raw) -> AiThinkingStatus.CONNECTING_MAPS
            isLikelyWebQuery(raw) -> AiThinkingStatus.SEARCHING_WEB
            else -> AiThinkingStatus.PREPARING
        }
    }

    private fun isLikelyMapsOrLocationQuery(raw: String): Boolean {
        val lower = raw.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return false
        return MAPS_LOCATION_KEYWORDS.any { lower.contains(it) }
    }

    private fun needsDeviceGpsFor(raw: String): Boolean {
        val lower = raw.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return false
        return SELF_GPS_KEYWORDS.any { lower.contains(it) } ||
            MAPS_LOCATION_KEYWORDS.any { lower.contains(it) }
    }

    private fun isLikelyWebQuery(raw: String): Boolean {
        val lower = raw.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return false
        if (URL_OR_DOMAIN_REGEX.containsMatchIn(lower)) return true
        return WEB_KEYWORDS.any { lower.contains(it) }
    }

    companion object {
        private val URL_OR_DOMAIN_REGEX = Regex(
            "(https?://|www\\.|\\.[a-z]{2,6}(/|$|\\s))"
        )
        private val SELF_GPS_KEYWORDS = listOf(
            "my location", "where am i", "near me", "nearby", "closest", "nearest", "from me",
            "from here", "my area", "gps", "current location",
            "আমি কোথায়", "আমি কোথায়", "আমার লোকেশন", "আমার অবস্থান", "আমার ঠিকানা",
            "কাছাকাছি", "নিকটস্থ", "কাছের", "আমার পাশে", "এখান থেকে", "জিপিএস",
            "मेरी लोकेशन", "मैं कहाँ", "मेरे पास", "नज़दीक", "میری لوکیشن"
        )
        private val MAPS_LOCATION_KEYWORDS = listOf(
            // English maps/location/GPS terms
            "map", "maps", "google map", "location", "my location", "where am i", "where is",
            "direction", "directions", "route", "distance", "near me", "nearby", "address",
            "pin", "gps", "navigate", "navigation", "how far", "closest", "nearest", "place",
            "mosque", "masjid", "hospital", "restaurant", "hotel", "pharmacy", "station",
            "airport", "market", "bazar", "school", "college", "university", "bank", "atm",
            "dhaka", "chittagong", "chattogram", "sylhet", "rajshahi", "khulna", "barisal",
            "rangpur", "mymensingh", "comilla", "cumilla", "cox",
            // Bengali maps/location/GPS terms
            "ম্যাপ", "গুগল ম্যাপ", "লোকেশন", "অবস্থান", "ঠিকানা", "কোথায়", "কোথায়", "পিন",
            "আমি কোথায়", "আমি কোথায়", "রাস্তা", "দূরত্ব", "দিকনির্দেশ", "কত দূর", "কতদূর",
            "নিকটস্থ", "কাছাকাছি", "কাছের", "পাশে", "জিপিএস", "জায়গা", "জায়গা", "এলাকা",
            "শহর", "জেলা", "উপজেলা", "থানা", "গ্রাম", "মসজিদ", "মাদ্রাসা", "হাসপাতাল",
            "রেস্টুরেন্ট", "হোটেল", "দোকান", "ফার্মেসি", "স্টেশন", "এয়ারপোর্ট", "এয়ারপোর্ট",
            "বাজার", "স্কুল", "কলেজ", "বিশ্ববিদ্যালয়", "বিশ্ববিদ্যালয়", "ব্যাংক", "সড়ক", "সড়ক",
            "ঢাকা", "চট্টগ্রাম", "সিলেট", "রাজশাহী", "খুলনা", "বরিশাল", "রংপুর", "ময়মনসিংহ",
            "ময়মনসিংহ", "কুমিল্লা", "কক্সবাজার",
            // Hindi / Urdu maps/location terms
            "नक्शा", "मैप", "लोकेशन", "रास्ता", "कहाँ", "दूरी", "पता", "पास", "नज़दीक",
            "मस्जिद", "अस्पताल", "होटल", "نقشہ", "لوکیشن", "مسجد", "ہسپتال"
        )
        private val WEB_KEYWORDS = listOf(
            // English web/live terms
            "search", "google", "website", "web ", "browse", "link", "url",
            "news", "latest", "weather", "forecast", "temperature", "score", "match",
            "price", "rate", "stock", "dollar", "gold", "result", "breaking", "today",
            "live", "current", "update", "schedule", "train", "flight", "wiki",
            // Bengali web/live terms
            "সার্চ", "খুঁজ", "ওয়েবসাইট", "ওয়েবসাইট", "গুগল", "লিংক", "সাইট",
            "খবর", "নিউজ", "আবহাওয়া", "আবহাওয়া", "তাপমাত্রা", "বৃষ্টি", "স্কোর", "খেলা",
            "দাম", "রেট", "ডলার", "স্বর্ণ", "সোনা", "রেজাল্ট", "ফলাফল", "সর্বশেষ", "আপডেট",
            "আজকে", "আজ", "লাইভ", "ট্রেন", "ফ্লাইট", "সময়সূচী", "সময়সূচী", "উইকিপিডিয়া",
            "ইউটিউব", "ফেসবুক", "প্রথম আলো",
            // Hindi / Urdu web terms
            "खोज", "वेबसाइट", "मौसम", "खबर", "सर्च"
        )
    }
}
