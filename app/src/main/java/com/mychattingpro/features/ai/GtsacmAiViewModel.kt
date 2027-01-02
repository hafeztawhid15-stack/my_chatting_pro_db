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
import com.mychattingpro.core.network.AiProjectBundleDto
import com.mychattingpro.core.network.AiProjectFileDto
import com.mychattingpro.core.network.AiVideoStartRequestDto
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
    CONNECTING_MAPS,
    GENERATING_IMAGE,
    GENERATING_VIDEO,
    BUILDING_PROJECT,
    SOLVING_MATH,
    WRITING_CODE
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

    private val _videoProgressSeconds = MutableStateFlow(0)
    val videoProgressSeconds: StateFlow<Int> = _videoProgressSeconds.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _activeEditProject = MutableStateFlow<AiProjectBundle?>(null)
    val activeEditProject: StateFlow<AiProjectBundle?> = _activeEditProject.asStateFlow()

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

    private val _quotaStatus = MutableStateFlow(settingsStore.loadQuotaStatus())
    val quotaStatus: StateFlow<AiQuotaStatus?> = _quotaStatus.asStateFlow()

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
            val loadedMsgs = active?.messages.orEmpty()
            _messages.value = loadedMsgs
            _activeSessionTitle.value = active?.title.orEmpty()
            syncActiveEditProjectFromMessages(loadedMsgs)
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

    fun selectProjectForEditing(bundle: AiProjectBundle) {
        _activeEditProject.value = GtsacmAiProjectHelper.ensureMultiFileBundle(bundle)
    }

    fun dismissEditProject() {
        _activeEditProject.value = null
    }

    fun dismissQuotaStatus() {
        settingsStore.clearQuotaStatus()
        _quotaStatus.value = null
    }

    private fun recordQuotaExhausted(status: AiQuotaStatus) {
        settingsStore.saveQuotaStatus(status)
        _quotaStatus.value = status
    }

    private fun syncActiveEditProjectFromMessages(messagesList: List<AiChatMessage>) {
        val latest = messagesList.asReversed().firstNotNullOfOrNull { msg ->
            if (msg.isUser) null
            else (msg.projectBundle ?: GtsacmAiProjectHelper.extractProjectFromReply(msg.text).second)
                ?.let { GtsacmAiProjectHelper.ensureMultiFileBundle(it) }
        }
        _activeEditProject.value = latest
    }

    suspend fun saveGeneratedImageToGallery(filePath: String): Boolean {
        return GtsacmAiMediaHelper.saveImageToGallery(appContext, filePath)
    }

    suspend fun saveGeneratedVideoToGallery(filePath: String): Boolean {
        return GtsacmAiMediaHelper.saveVideoToGallery(appContext, filePath)
    }

    suspend fun synthesizeAiSpeech(text: String, gender: AiVoiceGender): ByteArray? {
        val cleaned = text.trim().take(1200)
        if (cleaned.isBlank()) return null
        return runCatching {
            val body = apiService.synthesizeGtsacmAiSpeech(
                com.mychattingpro.core.network.AiTtsRequestDto(
                    text = cleaned,
                    gender = gender.code
                )
            )
            val bytes = body.use { it.bytes() }
            val isWav = bytes.size > 100 &&
                bytes[0] == 'R'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() &&
                bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() &&
                bytes[9] == 'A'.code.toByte() &&
                bytes[10] == 'V'.code.toByte() &&
                bytes[11] == 'E'.code.toByte()
            if (isWav) bytes else null
        }.getOrNull()
    }

    fun startNewChat() {
        if (_isSending.value) return
        _stagedMedia.value = null
        _errorMessage.value = null
        _activeEditProject.value = null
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
        syncActiveEditProjectFromMessages(target.messages)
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
        val thumbsToDelete = target.messages.flatMap { msg ->
            listOfNotNull(msg.thumbnailPath, msg.audioPath) + msg.generatedImagePaths + msg.generatedVideoPaths
        }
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
        if (_activeEditProject.value != null || isLikelyProjectBuildPrompt(rawText)) return false
        return isLikelyMapsOrLocationQuery(rawText) &&
            !GtsacmAiLocationHelper.hasLocationPermission(appContext)
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        val media = _stagedMedia.value
        if (_isSending.value || (text.isBlank() && media == null)) return

        val hasVideoAttachment = media?.isVideo == true
        val hasImageAttachment = media != null && !media.isVideo
        val editTargetProject = if (!hasVideoAttachment) _activeEditProject.value else null
        val requestVideoGen = isLikelyVideoPrompt(text, hasVideoAttachment)
        val requestImageGen = !requestVideoGen &&
            editTargetProject == null &&
            isLikelyImagePrompt(text, hasImageAttachment)
        val isEditingProject = editTargetProject != null && !requestVideoGen && !requestImageGen

        val initialStatus = when {
            requestVideoGen -> AiThinkingStatus.GENERATING_VIDEO
            requestImageGen -> AiThinkingStatus.GENERATING_IMAGE
            isEditingProject -> AiThinkingStatus.BUILDING_PROJECT
            else -> classifyThinkingStatus(text)
        }
        _isSending.value = true
        _thinkingStatus.value = initialStatus
        _videoProgressSeconds.value = 0
        _isSearchingWeb.value = initialStatus == AiThinkingStatus.SEARCHING_WEB ||
            initialStatus == AiThinkingStatus.CONNECTING_MAPS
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
                                when {
                                    msg.audioPath != null -> "[Sent a voice note]"
                                    msg.isVideo -> "[Shared a video]"
                                    else -> "[Shared an image]"
                                }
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

                if (requestVideoGen) {
                    val isVideoEdit = prepared?.isVideo == true
                    val videoStartAttachments = when {
                        isVideoEdit -> prepared?.attachments?.take(5).orEmpty()
                        prepared != null -> prepared.attachments.take(1)
                        else -> emptyList()
                    }
                    val wantsLandscape = text.contains("16:9") ||
                        text.contains("landscape", ignoreCase = true) ||
                        text.contains("horizontal", ignoreCase = true) ||
                        text.contains("youtube", ignoreCase = true) ||
                        text.contains("ইউটিউব")
                    val targetAspectRatio = prepared?.aspectRatio
                        ?: if (wantsLandscape) "16:9" else "9:16"
                    val startResp = apiService.startGtsacmAiVideo(
                        AiVideoStartRequestDto(
                            prompt = text.ifBlank { null },
                            aspectRatio = targetAspectRatio,
                            durationSeconds = if (videoStartAttachments.isNotEmpty()) 8 else 6,
                            isVideoEdit = isVideoEdit,
                            attachments = videoStartAttachments
                        )
                    )
                    val opName = startResp.operationName.trim()
                    if (opName.isBlank()) {
                        throw IllegalStateException(lStr(R.string.gtsacm_ai_err_generic))
                    }

                    val startClockMs = System.currentTimeMillis()
                    var videoReady = false
                    for (attempt in 1..42) {
                        if (requestEpoch != historyClearEpoch) return@launch
                        delay(5_000L)
                        if (requestEpoch != historyClearEpoch) return@launch
                        _videoProgressSeconds.value = ((System.currentTimeMillis() - startClockMs) / 1000L).toInt()
                        val status = apiService.getGtsacmAiVideoStatus(opName)
                        if (status.done) {
                            if (status.hasVideo) {
                                videoReady = true
                                break
                            }
                            val errCode = status.error.orEmpty()
                            val msg = when {
                                errCode.contains("quota") -> lStr(R.string.gtsacm_ai_video_err_quota)
                                errCode.contains("filtered") -> lStr(R.string.gtsacm_ai_video_err_filtered)
                                !status.message.isNullOrBlank() ->
                                    "${lStr(R.string.gtsacm_ai_err_generic)} (${status.message.take(120)})"
                                else -> lStr(R.string.gtsacm_ai_err_generic)
                            }
                            throw IllegalStateException(msg)
                        }
                    }

                    if (!videoReady) {
                        throw IllegalStateException(lStr(R.string.gtsacm_ai_video_err_timeout))
                    }

                    val videoBody = apiService.downloadGtsacmAiVideo(opName)
                    val savedVideoPath = videoBody.use { body ->
                        GtsacmAiMediaHelper.saveGeneratedVideoStreamLocal(
                            context = appContext,
                            userId = userId,
                            body = body
                        )
                    } ?: throw IllegalStateException(lStr(R.string.gtsacm_ai_err_generic))

                    if (requestEpoch != historyClearEpoch) {
                        GtsacmAiMediaHelper.deleteThumbnails(listOf(savedVideoPath))
                        return@launch
                    }

                    val aiVideoMsg = AiChatMessage(
                        isUser = false,
                        text = lStr(
                            if (isVideoEdit) R.string.gtsacm_ai_video_edit_ready_reply
                            else R.string.gtsacm_ai_video_ready_reply
                        ),
                        generatedVideoPaths = listOf(savedVideoPath)
                    )
                    val targetSession = _sessions.value.firstOrNull { it.id == sessionId } ?: return@launch
                    val baseMessages = targetSession.messages.map { m ->
                        if (m.id == userMsg.id) m.copy(deliveryStatus = "READ") else m
                    }
                    val finalMessages = baseMessages + aiVideoMsg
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
                } else {
                    val localeCode = currentLanguage().code
                    val aiLang = _selectedAiLanguage.value
                    val clock = buildClientClock()
                    val isProjectBuild = !requestImageGen &&
                        (isEditingProject || isLikelyProjectBuildPrompt(text, historySnapshot))
                    val deviceLocation = if (!requestImageGen && !isProjectBuild && needsDeviceGpsFor(text)) {
                        GtsacmAiLocationHelper.getBestLocationOrNull(appContext)
                    } else {
                        null
                    }
                    val currentProjectDto = if (isEditingProject && editTargetProject != null) {
                        val normalizedBundle = GtsacmAiProjectHelper.ensureMultiFileBundle(editTargetProject)
                        AiProjectBundleDto(
                            name = normalizedBundle.name,
                            type = normalizedBundle.type,
                            files = normalizedBundle.files.take(12).map { f ->
                                AiProjectFileDto(
                                    path = f.path,
                                    content = f.content,
                                    language = f.language,
                                    description = f.description
                                )
                            }
                        )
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
                            clientLocationAccuracyM = deviceLocation?.accuracyMeters?.toInt(),
                            generateImage = requestImageGen,
                            currentProject = currentProjectDto,
                            isProjectEdit = isEditingProject
                        )
                    )

                    val mappedSources = response.sources
                        .filter { it.url.startsWith("http://") || it.url.startsWith("https://") }
                        .map { AiWebSource(title = it.title.ifBlank { it.url }, url = it.url) }

                    val savedImagePaths = response.generatedImages.mapNotNull { img ->
                        if (img.dataBase64.isBlank()) null
                        else GtsacmAiMediaHelper.saveGeneratedImageLocal(
                            context = appContext,
                            userId = userId,
                            mimeType = img.mimeType,
                            dataBase64 = img.dataBase64
                        )
                    }

                    val (rawCleanReplyText, rawParsedProject) = GtsacmAiProjectHelper.extractProjectFromReply(
                        response.reply.trim()
                    )
                    val parsedProject = rawParsedProject?.let {
                        GtsacmAiProjectHelper.ensureMultiFileBundle(it)
                    }
                    val cleanReplyText = if (parsedProject != null) {
                        GtsacmAiProjectHelper.stripResidualCodeForProjectChat(rawCleanReplyText)
                    } else {
                        rawCleanReplyText
                    }
                    if (cleanReplyText.isBlank() && savedImagePaths.isEmpty() && parsedProject == null) {
                        throw IllegalStateException(lStr(R.string.gtsacm_ai_err_generic))
                    }
                    if (parsedProject != null && requestEpoch == historyClearEpoch) {
                        _activeEditProject.value = parsedProject
                    }
                    if (_quotaStatus.value != null) {
                        dismissQuotaStatus()
                    }
                    val aiMsg = AiChatMessage(
                        isUser = false,
                        text = cleanReplyText,
                        sources = if (parsedProject != null) emptyList() else mappedSources,
                        generatedImagePaths = savedImagePaths,
                        projectBundle = parsedProject
                    )
                    if (requestEpoch != historyClearEpoch) {
                        GtsacmAiMediaHelper.deleteThumbnails(savedImagePaths)
                        return@launch
                    }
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
                }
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
                val quotaBefore = _quotaStatus.value
                val mappedErr = mapErrorMessage(t)
                val quotaAfter = _quotaStatus.value
                val handledByQuotaBox = quotaAfter != null &&
                    (t is HttpException && t.code() == 429 || quotaAfter !== quotaBefore)
                // If quota exhausted box is shown, avoid duplicating generic red error banner
                _errorMessage.value = if (handledByQuotaBox) null else mappedErr
            } finally {
                _isSending.value = false
                _isSearchingWeb.value = false
                _videoProgressSeconds.value = 0
                _thinkingStatus.value = AiThinkingStatus.PREPARING
            }
        }
    }

    fun sendVoiceNote(audioFile: java.io.File, durationMs: Long) {
        if (_isSending.value) {
            runCatching { audioFile.delete() }
            return
        }
        val editTargetProject = _activeEditProject.value
        _isSending.value = true
        _thinkingStatus.value = if (editTargetProject != null) {
            AiThinkingStatus.BUILDING_PROJECT
        } else {
            AiThinkingStatus.PREPARING
        }
        _videoProgressSeconds.value = 0
        _isSearchingWeb.value = false
        _errorMessage.value = null

        val requestEpoch = historyClearEpoch
        viewModelScope.launch {
            var activeSessionIdForStatus: String? = null
            var userMsgIdForStatus: String? = null
            try {
                val prepared = GtsacmAiMediaHelper.prepareVoiceNote(
                    context = appContext,
                    sourceFile = audioFile,
                    durationMs = durationMs,
                    userId = userId
                )
                if (requestEpoch != historyClearEpoch) {
                    GtsacmAiMediaHelper.deleteThumbnails(listOf(prepared.localAudioPath))
                    return@launch
                }

                val userMsg = AiChatMessage(
                    isUser = true,
                    text = "",
                    audioPath = prepared.localAudioPath,
                    audioDurationMs = prepared.durationMs,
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
                                when {
                                    msg.audioPath != null -> "[Sent a voice note]"
                                    msg.isVideo -> "[Shared a video]"
                                    else -> "[Shared an image]"
                                }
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
                            text = "",
                            isVideo = false,
                            hasMedia = true,
                            isAudio = true,
                            fallbackVoice = lStr(R.string.gtsacm_ai_untitled_voice),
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
                        text = "",
                        isVideo = false,
                        hasMedia = true,
                        isAudio = true,
                        fallbackVoice = lStr(R.string.gtsacm_ai_untitled_voice),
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
                val isEditingProject = editTargetProject != null
                val currentProjectDto = if (isEditingProject && editTargetProject != null) {
                    val normalizedBundle = GtsacmAiProjectHelper.ensureMultiFileBundle(editTargetProject)
                    AiProjectBundleDto(
                        name = normalizedBundle.name,
                        type = normalizedBundle.type,
                        files = normalizedBundle.files.take(12).map { f ->
                            AiProjectFileDto(
                                path = f.path,
                                content = f.content,
                                language = f.language,
                                description = f.description
                            )
                        }
                    )
                } else {
                    null
                }
                val wirePrompt = if (isEditingProject) {
                    "Listen carefully to the user's voice note and apply the requested changes to the existing project ZIP files, returning the full updated multi-file gtsacm_project JSON."
                } else {
                    "Listen carefully to the user's voice note and reply naturally in the same language they spoke."
                }

                val response = apiService.chatWithGtsacmAi(
                    AiChatRequestDto(
                        message = wirePrompt,
                        history = historySnapshot,
                        attachments = listOf(prepared.attachment),
                        mode = "chat",
                        locale = localeCode,
                        clientTimeZone = clock.first,
                        clientLocalDateTime = clock.second,
                        clientDayOfWeek = clock.third,
                        languageMode = if (aiLang.isAuto) "auto" else "fixed",
                        targetLanguageName = if (aiLang.isAuto) null else aiLang.englishName,
                        model = _selectedModel.value.id,
                        currentProject = currentProjectDto,
                        isProjectEdit = isEditingProject
                    )
                )

                val mappedSources = response.sources
                    .filter { it.url.startsWith("http://") || it.url.startsWith("https://") }
                    .map { AiWebSource(title = it.title.ifBlank { it.url }, url = it.url) }

                val savedImagePaths = response.generatedImages.mapNotNull { img ->
                    if (img.dataBase64.isBlank()) null
                    else GtsacmAiMediaHelper.saveGeneratedImageLocal(
                        context = appContext,
                        userId = userId,
                        mimeType = img.mimeType,
                        dataBase64 = img.dataBase64
                    )
                }

                val (rawCleanReplyText, rawParsedProject) = GtsacmAiProjectHelper.extractProjectFromReply(
                    response.reply.trim()
                )
                val parsedProject = rawParsedProject?.let {
                    GtsacmAiProjectHelper.ensureMultiFileBundle(it)
                }
                val cleanReplyText = if (parsedProject != null) {
                    GtsacmAiProjectHelper.stripResidualCodeForProjectChat(rawCleanReplyText)
                } else {
                    rawCleanReplyText
                }
                if (cleanReplyText.isBlank() && savedImagePaths.isEmpty() && parsedProject == null) {
                    throw IllegalStateException(lStr(R.string.gtsacm_ai_err_generic))
                }
                if (parsedProject != null && requestEpoch == historyClearEpoch) {
                    _activeEditProject.value = parsedProject
                }
                if (_quotaStatus.value != null) {
                    dismissQuotaStatus()
                }
                val aiMsg = AiChatMessage(
                    isUser = false,
                    text = cleanReplyText,
                    sources = if (parsedProject != null) emptyList() else mappedSources,
                    generatedImagePaths = savedImagePaths,
                    projectBundle = parsedProject
                )
                if (requestEpoch != historyClearEpoch) {
                    GtsacmAiMediaHelper.deleteThumbnails(savedImagePaths)
                    return@launch
                }
                val targetSession = _sessions.value.firstOrNull { it.id == sessionId } ?: return@launch
                val baseMessages = targetSession.messages.map { m ->
                    if (m.id == userMsg.id) m.copy(deliveryStatus = "READ") else m
                }
                val finalMessages = baseMessages + aiMsg
                val updatedFinalSession = targetSession.copy(
                    messages = finalMessages,
                    updatedAtMs = System.currentTimeMillis()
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
                runCatching { audioFile.delete() }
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
                val quotaBefore = _quotaStatus.value
                val mappedErr = when {
                    t is IllegalArgumentException && t.message == "audio_too_large" ->
                        lStr(R.string.gtsacm_ai_voice_note_too_large)
                    t is IllegalArgumentException && t.message == "unsupported_audio_format" ->
                        lStr(R.string.gtsacm_ai_voice_note_unsupported)
                    else -> mapErrorMessage(t)
                }
                val quotaAfter = _quotaStatus.value
                val handledByQuotaBox = quotaAfter != null &&
                    (t is HttpException && t.code() == 429 || quotaAfter !== quotaBefore)
                _errorMessage.value = if (handledByQuotaBox) null else mappedErr
            } finally {
                _isSending.value = false
                _isSearchingWeb.value = false
                _videoProgressSeconds.value = 0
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
                it.thumbnailPath == null &&
                it.audioPath == null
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
                            when {
                                msg.audioPath != null -> "[Sent a voice note]"
                                msg.isVideo -> "[Shared a video]"
                                else -> "[Shared an image]"
                            }
                        }
                    )
                }
            val aiLang = _selectedAiLanguage.value
            val clock = buildClientClock()
            val deviceLocation = if (!isLikelyProjectBuildPrompt(pendingMsg.text) && needsDeviceGpsFor(pendingMsg.text)) {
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
            val (retryCleanText, retryProject) = GtsacmAiProjectHelper.extractProjectFromReply(
                response.reply.trim()
            )
            if (retryCleanText.isBlank() && retryProject == null) {
                throw IllegalStateException(lStr(R.string.gtsacm_ai_err_generic))
            }
            val aiMsg = AiChatMessage(
                isUser = false,
                text = retryCleanText,
                sources = if (retryProject != null) emptyList() else mappedSources,
                projectBundle = retryProject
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
            if (t is HttpException) {
                mapErrorMessage(t)
            }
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

    private fun parseQuotaStatusFromHttp(
        code: Int,
        errBody: String,
        retryAfterHeader: String?
    ): AiQuotaStatus? {
        val lower = errBody.lowercase(Locale.ROOT)
        val isQuota = code == 429 ||
            lower.contains("ai_rate_limited") ||
            lower.contains("ai_image_quota") ||
            lower.contains("ai_video_quota") ||
            lower.contains("quotaexhausted") ||
            lower.contains("resource_exhausted") ||
            lower.contains("quota exceeded")
        if (!isQuota) return null

        val now = System.currentTimeMillis()
        var exhaustedAt = now
        var resetAt = 0L
        var isDaily = lower.contains("perday") ||
            lower.contains("per day") ||
            lower.contains("per_day") ||
            lower.contains("daily") ||
            lower.contains("rpd")
        var reason = ""

        runCatching {
            val obj = org.json.JSONObject(errBody)
            val parsedExhausted = obj.optLong("exhaustedAtMs", 0L)
            val parsedReset = obj.optLong("resetAtMs", 0L)
            val retryAfterSec = obj.optLong("retryAfterSeconds", 0L)
            val scope = obj.optString("quotaScope", "").lowercase(Locale.ROOT)
            if (scope == "daily") isDaily = true
            if (parsedExhausted > 0L) exhaustedAt = parsedExhausted
            if (parsedReset > now) {
                resetAt = parsedReset
            } else if (retryAfterSec > 0L) {
                resetAt = exhaustedAt + retryAfterSec * 1000L
            }
            reason = obj.optString("message", "").trim()
        }

        if (resetAt <= now && !retryAfterHeader.isNullOrBlank()) {
            val headerSec = retryAfterHeader.trim().toLongOrNull()
            if (headerSec != null && headerSec > 0L) {
                resetAt = now + headerSec * 1000L
            }
        }

        if (resetAt <= now) {
            resetAt = if (isDaily) {
                nextPacificMidnightMillis(now)
            } else {
                val secMatch = Regex("retry\\s+(?:in|after)\\s+(\\d+(?:\\.\\d+)?)\\s*(?:s|sec|seconds?)\\b", RegexOption.IGNORE_CASE)
                    .find(lower)
                val minMatch = Regex("retry\\s+(?:in|after)\\s+(\\d+(?:\\.\\d+)?)\\s*(?:m|min|minutes?)\\b", RegexOption.IGNORE_CASE)
                    .find(lower)
                when {
                    secMatch != null -> now + (secMatch.groupValues[1].toDoubleOrNull()?.times(1000)?.toLong() ?: 60_000L)
                    minMatch != null -> now + (minMatch.groupValues[1].toDoubleOrNull()?.times(60_000)?.toLong() ?: 60_000L)
                    else -> now + 60_000L
                }
            }
        }

        return AiQuotaStatus(
            exhaustedAtMs = exhaustedAt,
            resetAtMs = resetAt.coerceAtLeast(now + 10_000L),
            isDaily = isDaily,
            reason = reason.replace(Regex("AIza[0-9A-Za-z_-]{10,}"), "[redacted]").take(160)
        )
    }

    private fun nextPacificMidnightMillis(nowMs: Long): Long {
        val ptTz = TimeZone.getTimeZone("America/Los_Angeles")
        val cal = java.util.Calendar.getInstance(ptTz).apply {
            timeInMillis = nowMs
            add(java.util.Calendar.DAY_OF_YEAR, 1)
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun mapErrorMessage(t: Throwable): String {
        return when (t) {
            is HttpException -> {
                val errBody = runCatching { t.response()?.errorBody()?.string() }.getOrNull().orEmpty()
                val retryHeader = runCatching { t.response()?.headers()?.get("Retry-After") }.getOrNull()
                parseQuotaStatusFromHttp(t.code(), errBody, retryHeader)?.let { status ->
                    recordQuotaExhausted(status)
                }
                val detail = extractSafeErrorDetail(errBody)
                when {
                    errBody.contains("ai_video_quota") ->
                        lStr(R.string.gtsacm_ai_video_err_quota)
                    errBody.contains("ai_video_filtered") ->
                        lStr(R.string.gtsacm_ai_video_err_filtered)
                    errBody.contains("ai_image_quota") ->
                        lStr(R.string.gtsacm_ai_image_err_quota)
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
            is IllegalStateException -> {
                val msg = t.message?.trim().orEmpty()
                if (msg.isNotBlank()) msg else lStr(R.string.gtsacm_ai_err_generic)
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
            isLikelyVideoPrompt(raw) -> AiThinkingStatus.GENERATING_VIDEO
            isLikelyImagePrompt(raw) -> AiThinkingStatus.GENERATING_IMAGE
            isLikelyProjectBuildPrompt(raw) -> AiThinkingStatus.BUILDING_PROJECT
            isLikelyMapsOrLocationQuery(raw) -> AiThinkingStatus.CONNECTING_MAPS
            isLikelyCodeQuery(raw) -> AiThinkingStatus.WRITING_CODE
            isLikelyMathQuery(raw) -> AiThinkingStatus.SOLVING_MATH
            isLikelyWebQuery(raw) -> AiThinkingStatus.SEARCHING_WEB
            else -> AiThinkingStatus.PREPARING
        }
    }

    private fun isLikelyVideoPrompt(raw: String, hasVideoAttachment: Boolean = false): Boolean {
        val lower = raw.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return false
        if (VIDEO_GEN_KEYWORDS.any { lower.contains(it) }) return true
        if (hasVideoAttachment && MEDIA_EDIT_KEYWORDS.any { lower.contains(it) }) {
            val isAnalysisQuestion = ANALYSIS_QUESTION_REGEX.containsMatchIn(lower) ||
                VIDEO_ANALYSIS_BN_KEYWORDS.any { lower.contains(it) }
            if (!isAnalysisQuestion) return true
        }
        return false
    }

    private fun isLikelyImagePrompt(raw: String, hasImageAttachment: Boolean = false): Boolean {
        val lower = raw.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty() || isLikelyVideoPrompt(lower, false)) return false
        if (IMAGE_GEN_KEYWORDS.any { lower.contains(it) }) return true
        if (hasImageAttachment && MEDIA_EDIT_KEYWORDS.any { lower.contains(it) }) {
            val isAnalysisQuestion = IMAGE_ANALYSIS_QUESTION_REGEX.containsMatchIn(lower) ||
                IMAGE_ANALYSIS_BN_KEYWORDS.any { lower.contains(it) }
            if (!isAnalysisQuestion) return true
        }
        return false
    }

    private fun isLikelyMathQuery(raw: String): Boolean {
        val lower = raw.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return false
        return MATH_KEYWORDS.any { lower.contains(it) }
    }

    private fun isLikelyProjectBuildPrompt(
        raw: String,
        history: List<AiChatHistoryItemDto> = emptyList()
    ): Boolean {
        val lower = raw.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return false
        if (PROJECT_BUILD_KEYWORDS.any { lower.contains(it) }) return true
        val hasExplicitMediaGen = EXPLICIT_MEDIA_GEN_REGEX.containsMatchIn(lower)
        if (hasExplicitMediaGen) return false
        if (PROJECT_BUILD_VERB_REGEX.containsMatchIn(lower) &&
            PROJECT_BUILD_NOUN_REGEX.containsMatchIn(lower)
        ) {
            return true
        }
        // Context-aware follow-up detection (e.g., turn 1: "ki ki wab banate paro" -> turn 2: "Amar Super shop")
        if (lower.length > 140 || history.isEmpty()) return false
        val isGreeting = PURE_GREETING_REGEX.matches(lower)
        val isGeneralQuestion = (lower.endsWith("?") || lower.endsWith("？")) &&
            FOLLOWUP_QUESTION_REGEX.containsMatchIn(lower)
        if (isGreeting || isGeneralQuestion) return false

        val recent = history.takeLast(6)
        val hadProjectContext = recent.any { item ->
            PROJECT_CONTEXT_REGEX.containsMatchIn(item.text.lowercase(Locale.ROOT))
        }
        if (!hadProjectContext) return false

        val looksLikeChoice = PROJECT_CHOICE_REGEX.containsMatchIn(lower) ||
            (recent.lastOrNull()?.role == "model" &&
                MODEL_ASKED_PROJECT_REGEX.containsMatchIn(recent.last().text.lowercase(Locale.ROOT)))
        return looksLikeChoice
    }

    private fun isLikelyCodeQuery(raw: String): Boolean {
        val lower = raw.lowercase(Locale.ROOT).trim()
        if (lower.isEmpty()) return false
        return CODE_KEYWORDS.any { lower.contains(it) }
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
        private val ANALYSIS_QUESTION_REGEX = Regex(
            "\\b(what|who|why|when|where|explain|describe|summarize|summary|tell me about)\\b",
            RegexOption.IGNORE_CASE
        )
        private val IMAGE_ANALYSIS_QUESTION_REGEX = Regex(
            "\\b(what|who|why|when|where|explain|describe|read|translate|ocr|solve|tell me about)\\b",
            RegexOption.IGNORE_CASE
        )
        private val VIDEO_ANALYSIS_BN_KEYWORDS = listOf(
            "কী আছে", "কি আছে", "কী হচ্ছে", "কি হচ্ছে", "ব্যাখ্যা", "সারাংশ", "জানাও"
        )
        private val IMAGE_ANALYSIS_BN_KEYWORDS = listOf(
            "কী আছে", "কি আছে", "কী লেখা", "কি লেখা", "পড়ে দাও", "পড়ে দাও", "অনুবাদ", "ব্যাখ্যা", "সমাধান"
        )
        private val MEDIA_EDIT_KEYWORDS = listOf(
            "edit", "modify", "change", "replace", "remove", "add ", "put ", "turn into", "transform",
            "convert", "make it", "make this", "make me", "make him", "make her", "restyle", "style",
            "cartoon", "anime", "cinematic", "slow motion", "slow-mo", "slowmo", "filter", "color",
            "colour", "colorize", "enhance", "upscale", "hd", "4k", "blur", "background", "outfit",
            "dress", "clothes", "shirt", "coat", "suit", "glasses", "sunglasses", "hair", "beard",
            "smile", "younger", "older", "bright", "dark", "clean", "fix", "repair", "restore",
            "neon", "cyberpunk", "night", "sunset", "rain", "snow", "vintage", "black and white",
            "এডিট", "বদলা", "বদলে", "চেঞ্জ", "পরিবর্তন", "সরা", "সরিয়ে", "সরিয়ে", "বাদ দাও", "কেটে দাও",
            "লাগিয়ে", "লাগিয়ে", "পরিয়ে", "পরিয়ে", "যোগ কর", "বসিয়ে", "বসিয়ে", "এড কর", "কার্টুন",
            "অ্যানিমে", "এনিমে", "সিনেমাটিক", "স্লো মোশন", "ফিল্টার", "কালার", "রঙ", "রং", "পরিষ্কার",
            "এইচডি", "ব্লার", "ব্যাকগ্রাউন্ড", "পোশাক", "জামা", "কোট", "শার্ট", "চশমা", "চুল", "দাঁড়ি", "দাড়ি",
            "সুন্দর কর", "ভালো কর", "সাদা কর", "কালো কর", "রাত বান", "দিন বান", "বৃষ্টি", "তুষার", "নতুন কর",
            "এমন কর", "স্টাইল", "ইফেক্ট", "ঠিক কর",
            "edit koro", "change koro", "badlao", "sorao", "background change", "slow motion",
            "एडिट", "बदलो", "हटाओ", "कार्टून", "ایڈٹ", "بدلو", "ہٹاؤ"
        )
        private val VIDEO_GEN_KEYWORDS = listOf(
            "generate video", "generate a video", "create video", "create a video",
            "make video", "make a video", "animate this", "animate the", "animate my",
            "bring to life", "bring this to life", "make it speak", "make him walk", "make her smile",
            "turn this photo into a video", "turn this image into a video", "turn into video",
            "image to video", "photo to video", "video to video", "make it move", "video clip", "create clip",
            "make a reel", "create a reel", "generate reel", "short video",
            "edit video", "edit this video", "modify this video", "restyle video", "change video", "make this video",
            "ভিডিও বানা", "ভিডিও বানিয়ে", "ভিডিও বানিয়ে", "ভিডিও তৈরি", "ভিডিও তৈরী",
            "ভিডিও করে দাও", "ভিডিও কর", "ভিডিওটা বানা", "ভিডিওটি বানা",
            "ভিডিও এডিট", "ভিডিওটা এডিট", "ভিডিওটি এডিট", "ভিডিও চেঞ্জ", "ভিডিও বদল", "ভিডিওতে",
            "অ্যানিমেট কর", "এনিমেট কর", "অ্যানিমেশন বানা", "এনিমেশন বানা", "জীবন্ত কর", "নড়াতে", "নড়াতে",
            "হাঁটুক", "হাসুক", "কথা বলুক", "মুভ করা", "ছবি থেকে ভিডিও", "ছবিটাকে ভিডিও", "ছবিটিকে ভিডিও",
            "ছবি দিয়ে ভিডিও", "ছবি দিয়ে ভিডিও", "চলমান ভিডিও", "রিল বানা", "ক্লিপ বানা",
            "video banao", "video banie", "video baniye", "video toiri", "video koro", "video edit",
            "chobi theke video", "animate koro", "animation banao",
            "वीडियो बनाओ", "वीडियो बना", "वीडियो एडिट", "एनिमेट करो", "ویڈیو بناؤ", "ویڈیو ایڈٹ", "اینیمیٹ کرو"
        )
        private val IMAGE_GEN_KEYWORDS = listOf(
            "generate image", "generate an image", "generate a picture", "generate picture", "generate photo", "generate a photo",
            "create image", "create an image", "create a picture", "create picture", "create photo", "create a photo",
            "make image", "make an image", "make a picture", "make picture", "make a photo", "make photo",
            "draw a ", "draw me ", "draw an ", "draw ", "sketch a ", "paint a ", "illustrate ",
            "create a logo", "generate a logo", "design a logo", "make a logo", "create poster", "make poster",
            "create banner", "generate art", "create art", "edit this image", "edit the image", "edit this photo",
            "change background", "remove background", "make this image", "make this photo", "turn into cartoon", "turn into anime",
            "ছবি বানা", "ছবি বানিয়ে", "ছবি বানিয়ে", "ছবি তৈরি", "ছবি তৈরী", "ছবি আঁক", "ছবি আক", "ছবি একে", "ছবি এঁকে",
            "ছবিটা বানা", "ছবিটি বানা", "ছবিটি এডিট", "ছবিটা এডিট", "ছবি এডিট", "ছবির ব্যাকগ্রাউন্ড", "ব্যাকগ্রাউন্ড চেঞ্জ",
            "ব্যাকগ্রাউন্ড বদল", "ইমেজ বানা", "ইমেজ তৈরি", "ইমেজ তৈরী", "ড্র করো", "ড্র করে", "এঁকে দাও", "একে দাও",
            "লোগো বানা", "লোগো তৈরি", "পোস্টার বানা", "পোস্টার তৈরি", "ব্যানার বানা", "থাম্বনেইল বানা",
            "ফটো বানা", "ফটো তৈরি", "ফটো এডিট", "ডিজাইন বানা", "কার্টুন বানা", "অ্যানিমে বানা", "পোর্ট্রেট বানা",
            "chobi banao", "chobi banie", "chobi baniye", "chobi ako", "image banao", "photo banao", "logo banao", "chobi edit",
            "तस्वीर बनाओ", "इमेज बनाओ", "फोटो बनाओ", "चित्र बनाओ", "तस्वीर एडिट",
            "تصویر بناؤ", "امیج بناؤ", "فوٹو بناؤ"
        )
        private val MATH_KEYWORDS = listOf(
            "math", "solve", "equation", "calculate", "algebra", "geometry", "trigonometry",
            "calculus", "integral", "derivative", "matrix", "probability", "statistics", "percentage",
            "fraction", "formula", "proof",
            "অংক", "অঙ্ক", "গণিত", "সমীকরণ", "সূত্র", "হিসাব", "যোগ", "বিয়োগ", "বিয়োগ", "গুণ", "ভাগ",
            "শতকরা", "ভগ্নাংশ", "ত্রিকোণমিতি", "ক্যালকুলাস", "পরিসংখ্যান", "সমাধান",
            "गणित", "समीकरण", "हल"
        )
        private val EXPLICIT_MEDIA_GEN_REGEX = Regex(
            "(\\b(generate|create|make|draw)\\s+(an?\\s+)?(image|photo|picture|logo|poster|banner|video|reel|clip)\\b|ছবি\\s*(বানা|তৈরি|তৈরী|আঁক|এঁকে)|ভিডিও\\s*(বানা|তৈরি|তৈরী|এডিট)|লোগো\\s*(বানা|তৈরি)|পোস্টার\\s*(বানা|তৈরি))",
            RegexOption.IGNORE_CASE
        )
        private val PROJECT_BUILD_VERB_REGEX = Regex(
            "(\\b(build|create|make|develop|generate|code|design|write)\\b|বানা|তৈরি|তৈরী|করে\\s*দাও|লিখে\\s*দাও|ডেভেলপ|banao|baniye|banie|toiri|बनाओ|बना|بناؤ)",
            RegexOption.IGNORE_CASE
        )
        private val PROJECT_BUILD_NOUN_REGEX = Regex(
            "(\\b(website|wab\\s*site|wabsite|wab|websait|wepsite|web\\s*app|webapp|site|app|apk|software|softwar|program|tool|utility|dashboard|portal|system|platform|store|shop|supershop|ecommerce|e-commerce|blog|game|bot|extension|plugin|tracker|manager|calculator|converter|crm|erp|pos|cms|saas|script)\\b|ওয়েবসাইট|ওয়েবসাইট|ওয়েব|ওয়েব|সাইট|অ্যাপ|এপ|সফটওয়্যার|সফটওয়্যার|সফ্টওয়্যার|প্রোগ্রাম|টুল|ড্যাশবোর্ড|পোর্টাল|সিস্টেম|প্ল্যাটফর্ম|প্লাটফর্ম|দোকান|শপ|স্টোর|ব্লগ|গেম|বট|এক্সটেনশন|প্লাগইন|ট্র্যাকার|ম্যানেজার|ক্যালকুলেটর|কনভার্টার|স্ক্রিপ্ট)",
            RegexOption.IGNORE_CASE
        )
        private val PURE_GREETING_REGEX = Regex(
            "^(hi|hello|hey|salam|assalamu alaikum|thanks|thank you|ok|okay|bye|হাই|হ্যালো|সালাম|ধন্যবাদ|ওকে|বাই)[!?.।]*$",
            RegexOption.IGNORE_CASE
        )
        private val FOLLOWUP_QUESTION_REGEX = Regex(
            "(কিভাবে|কীভাবে|কেন|কত|কোথায়|কোথায়|কবে|কোনটা|কি কি|কী কী|how|why|what|when|where|which|price|cost|time)",
            RegexOption.IGNORE_CASE
        )
        private val PROJECT_CONTEXT_REGEX = Regex(
            "(\\b(website|wab\\s*site|wabsite|wab|websait|wepsite|web\\s*app|webapp|ecommerce|e-commerce|super\\s*shop|online\\s*shop|landing\\s*page|portfolio|dashboard|portal|android\\s*app|software|softwar|zip\\s*file|html|css|app\\.js)\\b|ওয়েবসাইট|ওয়েবসাইট|ওয়েব|ওয়েব|সুপার\\s*শপ|অনলাইন\\s*শপ|ই-কমার্স|ইকমার্স|পোর্টাল|ড্যাশবোর্ড|সফটওয়্যার|সফটওয়্যার|অ্যান্ড্রয়েড\\s*অ্যাপ|জিপ\\s*ফাইল)",
            RegexOption.IGNORE_CASE
        )
        private val PROJECT_CHOICE_REGEX = Regex(
            "(\\b(shop|store|supershop|super shop|market|mart|ecommerce|e-commerce|grocery|boutique|pharmacy|restaurant|cafe|hotel|clinic|hospital|school|madrasa|coaching|agency|studio|blog|news|portal|portfolio|dashboard|calculator|game|pos|crm|booking|app|site|web|wab)\\b|শপ|দোকান|স্টোর|মার্কেট|বাজার|ফার্মেসি|রেস্টুরেন্ট|হোটেল|ক্লিনিক|হাসপাতাল|স্কুল|মাদ্রাসা|কোচিং|ব্লগ|নিউজ|পোর্টাল|পোর্টফোলিও|ড্যাশবোর্ড|ক্যালকুলেটর|গেম|বুকিং|অ্যাপ|সাইট|ওয়েব|ওয়েব)",
            RegexOption.IGNORE_CASE
        )
        private val MODEL_ASKED_PROJECT_REGEX = Regex(
            "(বানাতে চান|কোন ধরনের|নাম কি|কী ধরনের|তৈরি করবো|তৈরি করতে চান|want to build|what kind of|tell me the name|which type)",
            RegexOption.IGNORE_CASE
        )
        private val PROJECT_BUILD_KEYWORDS = listOf(
            "zip file", "zip package", "downloadable zip", "full project", "complete project",
            "build a website", "create a website", "make a website", "build website", "create website", "make website",
            "build an app", "create an app", "make an app", "build app", "create app", "make app",
            "build software", "create software", "make software", "build a software", "create a software",
            "android project", "android app", "web app", "webapp", "landing page", "portfolio site", "news website",
            "news portal", "dashboard", "management system", "booking system", "pos system", "chrome extension",
            "ecommerce", "e-commerce", "super shop", "supershop", "online shop",
            "blog website", "html css js", "with ads", "adsense", "admob",
            "ওয়েবসাইট বানা", "ওয়েবসাইট তৈরি", "ওয়েবসাইট তৈরী", "ওয়েবসাইট করে দাও", "ওয়েবসাইট বানা", "ওয়েবসাইট তৈরি",
            "ওয়েবসাইট করে দাও", "ওয়েবসাইট দাও", "ওয়েবসাইট দাও",
            "ওয়েব বানা", "ওয়েব বানা", "ওয়েব তৈরি", "ওয়েব তৈরি", "ওয়েব তৈরী", "ওয়েব তৈরী",
            "ওয়েব বানিয়ে", "ওয়েব বানিয়ে", "ওয়েব করে দাও", "ওয়েব করে দাও", "ওয়েব দাও", "ওয়েব দাও",
            "ওয়েব লাগবে", "ওয়েব লাগবে", "একটা ওয়েব", "একটা ওয়েব", "একটা সাইট", "সাইট বানা", "সাইট দাও",
            "সুপার শপ", "অনলাইন শপ", "ই-কমার্স", "ইকমার্স", "মুদি দোকান", "দোকানের ওয়েবসাইট", "দোকানের ওয়েবসাইট",
            "সফটওয়্যার বানা", "সফটওয়্যার তৈরি", "সফটওয়্যার তৈরী", "সফটওয়্যার বানা", "সফটওয়্যার তৈরি",
            "অ্যাপ বানা", "অ্যাপ তৈরি", "অ্যাপ তৈরী", "এপ বানা", "এপ তৈরি", "অ্যান্ড্রয়েড অ্যাপ", "অ্যান্ড্রয়েড অ্যাপ",
            "গেম বানা", "গেম তৈরি", "ড্যাশবোর্ড বানা", "পোর্টাল বানা", "ই-কমার্স সাইট", "বুকিং সিস্টেম", "ম্যানেজমেন্ট সিস্টেম",
            "জিপ ফাইল", "জিপ বানা", "জিপ করে দাও", "সম্পূর্ণ প্রজেক্ট", "সম্পূর্ণ কোড", "বিজ্ঞাপনসহ", "বিজ্ঞাপন যুক্ত",
            "এডসেন্স", "অ্যাডসেন্স", "এডমব", "অ্যাডমব",
            "website banao", "website banie", "website baniye", "website toiri", "website dao",
            "web banao", "web banie", "web baniye", "web toiri", "web dao", "web lagbe",
            "wab banao", "wabsite banao", "wab site banao", "websait banao", "wepsite banao",
            "app banao", "app banie", "app baniye", "app toiri",
            "software banao", "software toiri", "game banao", "zip file dao", "zip banao", "project banao",
            "वेबसाइट बनाओ", "ऐप बनाओ", "सॉफ्टवेयर बनाओ", "ज़िप फाइल", "ویب سائٹ بناؤ", "سافٹ ویئر بناؤ", "ایپ بناؤ"
        )
        private val CODE_KEYWORDS = listOf(
            "code", "kotlin", "python", "javascript", "typescript", "java", "html", "css", "sql",
            "bug", "error", "debug", "traceback", "exception", "compile", "syntax", "crash",
            "flutter", "dart", "react", "node", "php", "rust", "c++", "function", "algorithm",
            "কোড", "প্রোগ্রাম", "বাগ", "এরর", "ত্রুটি", "সংশোধন",
            "कोड", "प्रोग्राम", "त्रुटि"
        )
    }
}
