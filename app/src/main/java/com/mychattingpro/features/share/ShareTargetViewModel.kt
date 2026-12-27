package com.mychattingpro.features.share

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mychattingpro.core.common.AppError
import com.mychattingpro.data.repository.AppException
import com.mychattingpro.domain.models.Conversation
import com.mychattingpro.domain.repository.ChatRepository
import com.mychattingpro.domain.repository.MessageRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ShareUiState(
    val searchQuery: String = "",
    val messageText: String = "",
    val selectedConversationIds: Set<String> = emptySet(),
    val isSending: Boolean = false,
    val progress: Float = 0f,
    val error: AppError? = null
)

class ShareTargetViewModel(
    private val chatRepository: ChatRepository,
    private val messageRepository: MessageRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ShareUiState())
    val uiState: StateFlow<ShareUiState> = _uiState.asStateFlow()

    private val queryFlow = MutableStateFlow("")

    val conversations: StateFlow<List<Conversation>> = combine(
        chatRepository.observeConversations(),
        queryFlow
    ) { all, query ->
        val cleanQuery = query.trim()
        all
            .filter { !it.isBlockedByMe }
            .filter { conv ->
                cleanQuery.isEmpty() ||
                    conv.peerDisplayName.contains(cleanQuery, ignoreCase = true) ||
                    (conv.lastMessagePreview?.contains(cleanQuery, ignoreCase = true) == true)
            }
            .sortedWith(
                compareByDescending<Conversation> { it.isPinned }
                    .thenByDescending { it.lastMessageAtMs ?: it.updatedAtMs }
            )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            chatRepository.refreshConversations()
        }
    }

    fun bindPayload(payload: IncomingSharePayload) {
        _uiState.value = ShareUiState(
            searchQuery = "",
            messageText = payload.sharedText.orEmpty(),
            selectedConversationIds = emptySet(),
            isSending = false,
            progress = 0f,
            error = null
        )
        queryFlow.value = ""
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
        queryFlow.value = query
    }

    fun onMessageTextChanged(text: String) {
        _uiState.value = _uiState.value.copy(messageText = text)
    }

    fun toggleConversationSelection(conversationId: String) {
        if (_uiState.value.isSending) return
        val current = _uiState.value.selectedConversationIds
        val updated = if (conversationId in current) {
            current - conversationId
        } else {
            current + conversationId
        }
        _uiState.value = _uiState.value.copy(selectedConversationIds = updated, error = null)
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    fun sendToSelectedChats(
        payload: IncomingSharePayload,
        onCompleted: (Conversation) -> Unit
    ) {
        val state = _uiState.value
        if (state.isSending) return

        val selectedIds = state.selectedConversationIds
        val targetConversations = conversations.value.filter { it.id in selectedIds }
        if (targetConversations.isEmpty()) return

        val trimmedText = state.messageText.trim().takeIf { it.isNotEmpty() }
        if (!payload.hasMedia && trimmedText == null) return

        val totalSteps = (targetConversations.size * maxOf(1, payload.items.size)).toFloat()

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSending = true, progress = 0.05f, error = null)
            var completedSteps = 0
            var lastFailure: Throwable? = null
            var firstSuccessfulConv: Conversation? = null

            for (conv in targetConversations) {
                if (payload.hasMedia) {
                    payload.items.forEachIndexed { itemIdx, item ->
                        val stepBase = completedSteps / totalSteps
                        val captionForItem = if (itemIdx == 0) trimmedText else null
                        val res = messageRepository.sendMediaMessage(
                            conversationId = conv.id,
                            uri = item.uri,
                            messageType = item.messageType,
                            category = item.category,
                            caption = captionForItem,
                            durationMs = null,
                            existingClientMessageId = null,
                            replyToMessageId = null,
                            onProgress = { itemProgress ->
                                val combined = (stepBase + (itemProgress / totalSteps)).coerceIn(0.05f, 0.99f)
                                _uiState.value = _uiState.value.copy(progress = combined)
                            }
                        )
                        res.onSuccess {
                            if (firstSuccessfulConv == null) firstSuccessfulConv = conv
                        }.onFailure { err ->
                            lastFailure = err
                        }
                        completedSteps += 1
                        _uiState.value = _uiState.value.copy(
                            progress = (completedSteps / totalSteps).coerceIn(0.05f, 1f)
                        )
                    }
                } else if (trimmedText != null) {
                    val res = messageRepository.sendTextMessage(
                        conversationId = conv.id,
                        text = trimmedText
                    )
                    res.onSuccess {
                        if (firstSuccessfulConv == null) firstSuccessfulConv = conv
                    }.onFailure { err ->
                        lastFailure = err
                    }
                    completedSteps += 1
                    _uiState.value = _uiState.value.copy(
                        progress = (completedSteps / totalSteps).coerceIn(0.05f, 1f)
                    )
                }
            }

            if (firstSuccessfulConv != null && lastFailure == null) {
                IncomingShareParser.cleanupStagedFiles(payload)
                _uiState.value = _uiState.value.copy(isSending = false, progress = 1f)
                onCompleted(firstSuccessfulConv!!)
            } else if (firstSuccessfulConv != null) {
                // At least one target succeeded; still clear staging and open the sent chat
                IncomingShareParser.cleanupStagedFiles(payload)
                _uiState.value = _uiState.value.copy(isSending = false, progress = 1f)
                onCompleted(firstSuccessfulConv!!)
            } else {
                val mappedError = (lastFailure as? AppException)?.appError ?: AppError.ServerError()
                _uiState.value = _uiState.value.copy(
                    isSending = false,
                    progress = 0f,
                    error = mappedError
                )
            }
        }
    }
}
