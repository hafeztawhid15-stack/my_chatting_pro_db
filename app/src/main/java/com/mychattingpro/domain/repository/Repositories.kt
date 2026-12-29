package com.mychattingpro.domain.repository

import android.net.Uri
import com.mychattingpro.core.common.Country
import com.mychattingpro.domain.models.ActiveDeviceSession
import com.mychattingpro.domain.models.BlockedUser
import com.mychattingpro.domain.models.CallHistoryFilter
import com.mychattingpro.domain.models.CallHistoryItem
import com.mychattingpro.domain.models.Conversation
import com.mychattingpro.domain.models.ConversationPeerProfile
import com.mychattingpro.domain.models.IceServerConfig
import com.mychattingpro.domain.models.MediaAttachment
import com.mychattingpro.domain.models.Message
import com.mychattingpro.domain.models.MessageStatus
import com.mychattingpro.domain.models.MessageType
import com.mychattingpro.domain.models.OwnerActivitySnapshot
import com.mychattingpro.domain.models.OwnerBannedPhonesSnapshot
import com.mychattingpro.domain.models.OwnerReportsSnapshot
import com.mychattingpro.domain.models.PinResetOtpChallenge
import com.mychattingpro.domain.models.PrivatePinStatus
import com.mychattingpro.domain.models.PublicUser
import com.mychattingpro.domain.models.SecurityAlertItem
import com.mychattingpro.domain.models.SystemServerStatus
import com.mychattingpro.domain.models.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

interface AuthRepository {
    suspend fun checkPhoneAvailable(phoneE164: String): Result<Boolean>

    suspend fun register(
        phoneE164: String,
        country: Country,
        pin: String,
        confirmPin: String,
        displayName: String
    ): Result<UserProfile>

    suspend fun login(phoneE164: String, pin: String): Result<UserProfile>
    suspend fun logout(): Result<Unit>
    suspend fun logoutAllDevices(keepCurrent: Boolean): Result<Unit>
    suspend fun changeLoginPin(currentPin: String, newPin: String, confirmNewPin: String): Result<Unit>
    suspend fun generateRecoveryCode(currentPin: String): Result<String>
    suspend fun resetLoginPinWithRecoveryCode(
        phoneE164: String,
        recoveryCode: String,
        newPin: String,
        confirmNewPin: String
    ): Result<UserProfile>
    suspend fun registerWithEmail(
        phoneE164: String,
        country: Country,
        pin: String,
        confirmPin: String,
        displayName: String,
        email: String?
    ): Result<UserProfile> = register(phoneE164, country, pin, confirmPin, displayName)
    suspend fun requestPinResetOtp(phoneE164: String): Result<PinResetOtpChallenge> =
        Result.failure(UnsupportedOperationException("Not implemented"))
    suspend fun verifyPinResetOtp(phoneE164: String, otp: String): Result<String> =
        Result.failure(UnsupportedOperationException("Not implemented"))
    suspend fun confirmPinResetWithOtp(
        resetToken: String,
        newPin: String,
        confirmNewPin: String
    ): Result<UserProfile> = Result.failure(UnsupportedOperationException("Not implemented"))
    suspend fun deleteAccount(pin: String, confirmText: String = "DELETE"): Result<String>
    suspend fun wipeAllMediaAndChats(): Result<Unit> = Result.success(Unit)
    suspend fun getActiveSessions(): Result<List<ActiveDeviceSession>>
    suspend fun revokeSession(sessionId: String): Result<Unit>
    suspend fun syncNotificationEndpoint(): Result<Unit>
    fun observeSecurityAlerts(): Flow<List<SecurityAlertItem>> = flowOfEmpty()
    fun observeUnreadSecurityAlertsCount(): Flow<Int> = kotlinx.coroutines.flow.flowOf(0)
    suspend fun refreshSecurityAlerts(): Result<List<SecurityAlertItem>> = Result.success(emptyList())
    suspend fun markAllSecurityAlertsRead() {}
    suspend fun markSecurityAlertRead(alertId: String) {}
}

private fun <T> flowOfEmpty(): Flow<List<T>> = kotlinx.coroutines.flow.flowOf(emptyList())

interface OwnerRepository {
    suspend fun fetchOwnerActivity(
        ownerKey: String,
        query: String = "",
        page: Int = 1,
        limit: Int = 20
    ): Result<OwnerActivitySnapshot>

    suspend fun fetchOwnerReports(
        ownerKey: String,
        status: String = "open",
        page: Int = 1,
        limit: Int = 25
    ): Result<OwnerReportsSnapshot> = Result.success(OwnerReportsSnapshot(0, emptyList()))

    suspend fun updateOwnerReportStatus(
        ownerKey: String,
        reportId: String,
        status: String,
        note: String? = null
    ): Result<Unit> = Result.success(Unit)

    suspend fun warnUser(
        ownerKey: String,
        targetUserId: String,
        message: String,
        reportId: String? = null
    ): Result<Unit> = Result.success(Unit)

    suspend fun fetchOwnerWarnings(
        ownerKey: String
    ): Result<List<com.mychattingpro.core.network.OwnerWarningItemDto>> = Result.success(emptyList())

    suspend fun deleteOwnerWarning(
        ownerKey: String,
        warningId: String
    ): Result<Unit> = Result.success(Unit)

    suspend fun suspendUser(
        ownerKey: String,
        targetUserId: String,
        reason: String,
        reportId: String? = null
    ): Result<Unit> = Result.success(Unit)

    suspend fun unsuspendUser(
        ownerKey: String,
        targetUserId: String
    ): Result<Unit> = Result.success(Unit)

    suspend fun fetchOwnerActivityFiltered(
        ownerKey: String,
        query: String = "",
        status: String = "all",
        page: Int = 1,
        limit: Int = 20
    ): Result<OwnerActivitySnapshot> = fetchOwnerActivity(ownerKey, query, page, limit)

    suspend fun fetchBannedPhones(
        ownerKey: String,
        query: String = "",
        page: Int = 1,
        limit: Int = 25
    ): Result<OwnerBannedPhonesSnapshot> = Result.success(OwnerBannedPhonesSnapshot(emptyList()))

    suspend fun unbanPhone(
        ownerKey: String,
        banId: String? = null,
        userId: String? = null
    ): Result<Unit> = Result.success(Unit)

    suspend fun fetchServerStatus(
        ownerKey: String
    ): Result<SystemServerStatus> = Result.success(SystemServerStatus(isOnline = true, updatedAtMs = 0L))

    suspend fun setServerStatus(
        ownerKey: String,
        isOnline: Boolean
    ): Result<SystemServerStatus> = Result.success(SystemServerStatus(isOnline = isOnline, updatedAtMs = System.currentTimeMillis()))
}

interface ProfileRepository {
    suspend fun fetchMyProfile(): Result<UserProfile>
    suspend fun updateProfile(displayName: String, about: String, avatarMediaId: String?): Result<UserProfile>
    suspend fun updateProfileWithEmail(
        displayName: String,
        about: String,
        avatarMediaId: String?,
        email: String?
    ): Result<UserProfile> = updateProfile(displayName, about, avatarMediaId)
    suspend fun uploadProfilePhoto(uri: Uri): Result<MediaAttachment>
}

interface ChatRepository {
    fun observeConversations(): Flow<List<Conversation>>
    fun observeConversation(conversationId: String): Flow<Conversation?>
    fun observeLastMessageStatuses(): Flow<Map<String, MessageStatus>> = flowOf(emptyMap())
    suspend fun refreshConversations(): Result<Unit>
    suspend fun searchUser(phoneE164: String, nameFilter: String?): Result<PublicUser?>
    suspend fun startDirectChat(targetUserId: String): Result<Conversation>
    suspend fun setPinned(conversationId: String, pinned: Boolean): Result<Unit>
    suspend fun setArchived(conversationId: String, archived: Boolean): Result<Unit>
    suspend fun setMutedUntil(conversationId: String, mutedUntilMs: Long?): Result<Unit>
    suspend fun setCustomSound(conversationId: String, soundUri: String?, soundLabel: String?): Result<Unit>
    suspend fun setMarkedUnread(conversationId: String, unread: Boolean): Result<Unit>
    suspend fun clearConversation(conversationId: String): Result<Unit>
    suspend fun deleteConversation(conversationId: String): Result<Unit>
    suspend fun moveToPrivateChat(conversationId: String): Result<Unit>
    suspend fun getPeerProfile(conversationId: String): Result<ConversationPeerProfile>
    suspend fun purgeExpiredLocalData(nowMs: Long = System.currentTimeMillis()) {}
}

interface MessageRepository {
    fun observeMessages(conversationId: String): Flow<List<Message>>
    suspend fun loadLatestMessages(conversationId: String): Result<Boolean>
    suspend fun loadOlderMessages(conversationId: String, beforeTs: Long, beforeId: String): Result<Boolean>
    suspend fun sendTextMessage(
        conversationId: String,
        text: String,
        clientMessageId: String? = null,
        replyToMessageId: String? = null
    ): Result<Message>
    suspend fun sendMediaMessage(
        conversationId: String,
        uri: Uri,
        messageType: MessageType,
        category: String,
        caption: String?,
        durationMs: Long? = null,
        existingClientMessageId: String? = null,
        replyToMessageId: String? = null,
        onProgress: (Float) -> Unit
    ): Result<Message>
    suspend fun retryFailedMessage(message: Message, onProgress: (Float) -> Unit): Result<Message>
    suspend fun retryAllPendingMessages(): Int
    suspend fun markReceipts(conversationId: String, messageIds: List<String>, read: Boolean): Result<Unit>
    suspend fun deleteOwnMessage(messageId: String): Result<Unit>
    suspend fun deleteMessageForMe(messageId: String): Result<Unit> = Result.success(Unit)
    suspend fun getSignedMediaUrl(mediaId: String): Result<String>
}

interface PrivateChatRepository {
    val isUnlocked: StateFlow<Boolean>
    fun lockPrivateChat()
    fun touchActivity()
    suspend fun getPinStatus(): Result<PrivatePinStatus>
    suspend fun setupPrivatePin(pin: String, confirmPin: String): Result<Unit>
    suspend fun unlockPrivateChat(pin: String): Result<Unit>
    suspend fun changePrivatePin(oldPin: String, newPin: String, confirmNewPin: String): Result<Unit>
    suspend fun resetPrivatePinWithAccountAuth(
        loginPin: String,
        newPrivatePin: String,
        confirmNewPrivatePin: String
    ): Result<Unit>
    fun observePrivateConversations(): Flow<List<Conversation>>
    fun observePrivateConversation(conversationId: String): Flow<Conversation?>
    fun observePrivateLastMessageStatuses(): Flow<Map<String, MessageStatus>> = flowOf(emptyMap())
    suspend fun refreshPrivateConversations(): Result<Unit>
    suspend fun searchUserForPrivateChat(phoneE164: String, nameFilter: String?): Result<PublicUser?>
    suspend fun startPrivateDirectChat(targetUserId: String): Result<Conversation>
    suspend fun setPrivatePinned(conversationId: String, pinned: Boolean): Result<Unit>
    suspend fun setPrivateArchived(conversationId: String, archived: Boolean): Result<Unit>
    suspend fun setPrivateMutedUntil(conversationId: String, mutedUntilMs: Long?): Result<Unit>
    suspend fun setPrivateCustomSound(conversationId: String, soundUri: String?, soundLabel: String?): Result<Unit>
    suspend fun setPrivateMarkedUnread(conversationId: String, unread: Boolean): Result<Unit>
    suspend fun clearPrivateConversation(conversationId: String): Result<Unit>
    suspend fun deletePrivateConversation(conversationId: String): Result<Unit>
    suspend fun moveToRegularChat(conversationId: String): Result<Unit>
    suspend fun getPrivatePeerProfile(conversationId: String): Result<ConversationPeerProfile>
    fun observePrivateMessages(conversationId: String): Flow<List<Message>>
    suspend fun loadLatestPrivateMessages(conversationId: String): Result<Boolean>
    suspend fun loadOlderPrivateMessages(conversationId: String, beforeTs: Long, beforeId: String): Result<Boolean>
    suspend fun sendPrivateTextMessage(
        conversationId: String,
        text: String,
        clientMessageId: String? = null,
        replyToMessageId: String? = null
    ): Result<Message>
    suspend fun sendPrivateMediaMessage(
        conversationId: String,
        uri: Uri,
        messageType: MessageType,
        category: String,
        caption: String?,
        durationMs: Long? = null,
        existingClientMessageId: String? = null,
        replyToMessageId: String? = null,
        onProgress: (Float) -> Unit
    ): Result<Message>
    suspend fun retryFailedPrivateMessage(message: Message, onProgress: (Float) -> Unit): Result<Message>
    suspend fun markPrivateReceipts(conversationId: String, messageIds: List<String>, read: Boolean): Result<Unit>
    suspend fun deleteOwnPrivateMessage(messageId: String): Result<Unit>
    suspend fun deletePrivateMessageForMe(messageId: String): Result<Unit> = Result.success(Unit)
}

interface SafetyRepository {
    suspend fun getBlockedUsers(): Result<List<BlockedUser>>
    suspend fun blockUser(targetUserId: String): Result<Unit>
    suspend fun unblockUser(targetUserId: String): Result<Unit>
    suspend fun report(targetUserId: String, messageId: String?, reason: String, details: String?): Result<Unit>
}

interface CallRepository {
    fun observeCallHistory(): Flow<List<CallHistoryItem>>
    fun observeCallsForPeer(conversationId: String, peerUserId: String): Flow<List<CallHistoryItem>> =
        kotlinx.coroutines.flow.flowOf(emptyList())
    suspend fun refreshCallHistory(filter: CallHistoryFilter = CallHistoryFilter.ALL): Result<List<CallHistoryItem>>
    suspend fun deleteCallRecord(callId: String): Result<Unit> = Result.success(Unit)
    suspend fun deleteCallRecords(callIds: List<String>): Result<Unit> = Result.success(Unit)
    suspend fun clearAllCallHistory(): Result<Unit> = Result.success(Unit)
    suspend fun purgeExpiredLocalCalls(nowMs: Long = System.currentTimeMillis()) {}
    suspend fun fetchIceServers(): Result<Pair<List<IceServerConfig>, Boolean>>
    suspend fun initiateCall(conversationId: String, calleeId: String, isVideo: Boolean): Result<String>
    suspend fun updateCallState(callId: String, action: String): Result<Unit>
    suspend fun getCallStatus(callId: String): Result<String?> = Result.success(null)
    suspend fun sendCallSignal(
        callId: String,
        type: String,
        conversationId: String,
        targetUserId: String,
        payload: org.json.JSONObject
    ): Result<Unit> = Result.success(Unit)
    suspend fun pullCallSignals(callId: String, afterMs: Long): Result<List<org.json.JSONObject>> =
        Result.success(emptyList())
}
