package com.mychattingpro.data.repository

import android.content.Context
import android.net.Uri
import android.os.Build
import com.example.BuildConfig
import com.mychattingpro.core.common.AppError
import com.mychattingpro.core.common.CacheManager
import com.mychattingpro.core.common.Country
import com.mychattingpro.core.database.CallHistoryDao
import com.mychattingpro.core.database.CallHistoryEntity
import com.mychattingpro.core.database.ConversationDao
import com.mychattingpro.core.database.ConversationEntity
import com.mychattingpro.core.database.ConversationLastMessageStatus
import com.mychattingpro.core.database.HiddenCallEntity
import com.mychattingpro.core.database.HiddenMessageEntity
import com.mychattingpro.core.database.MessageDao
import com.mychattingpro.core.database.MessageEntity
import com.mychattingpro.core.database.SecurityAlertDao
import com.mychattingpro.core.database.SecurityAlertEntity
import com.mychattingpro.core.datastore.AppPreferencesDataStore
import com.mychattingpro.core.network.BlockUserRequestDto
import com.mychattingpro.core.network.CallHistoryItemDto
import com.mychattingpro.core.network.ChangeLoginPinRequestDto
import com.mychattingpro.core.network.CloudflareApiService
import com.mychattingpro.core.network.ConfirmPinResetOtpDto
import com.mychattingpro.core.network.ConversationDto
import com.mychattingpro.core.network.CreateCallRequestDto
import com.mychattingpro.core.network.DeleteAccountRequestDto
import com.mychattingpro.core.network.DeleteCallHistoryBatchRequestDto
import com.mychattingpro.core.network.DirectConversationRequestDto
import com.mychattingpro.core.network.DirectUploadCompleteRequestDto
import com.mychattingpro.core.network.DirectUploadInitRequestDto
import com.mychattingpro.core.network.GenerateRecoveryCodeRequestDto
import com.mychattingpro.core.network.LoginRequestDto
import com.mychattingpro.core.network.LogoutAllRequestDto
import com.mychattingpro.core.network.MessageDto
import com.mychattingpro.core.network.NotificationEndpointRequestDto
import com.mychattingpro.core.network.PrivatePinChangeRequestDto
import com.mychattingpro.core.network.PrivatePinResetRequestDto
import com.mychattingpro.core.network.PrivatePinSetupRequestDto
import com.mychattingpro.core.network.PrivatePinUnlockRequestDto
import com.mychattingpro.core.network.ProgressRequestBody
import com.mychattingpro.core.network.RealtimeEvent
import com.mychattingpro.core.network.RealtimeSocketManager
import com.mychattingpro.core.network.ReceiptsRequestDto
import com.mychattingpro.core.network.RegisterRequestDto
import com.mychattingpro.core.network.ReportRequestDto
import com.mychattingpro.core.network.RequestPinResetOtpDto
import com.mychattingpro.core.network.ResetLoginPinRequestDto
import com.mychattingpro.core.network.SendMessageRequestDto
import com.mychattingpro.core.network.UpdateCallStateRequestDto
import com.mychattingpro.core.network.UpdateProfileRequestDto
import com.mychattingpro.core.network.VerifyPinResetOtpDto
import com.mychattingpro.core.security.EncryptedTokenStore
import com.mychattingpro.core.security.PrivateChatLockManager
import com.mychattingpro.core.security.StoredSession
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
import com.mychattingpro.core.network.SetServerStatusRequestDto
import com.mychattingpro.core.network.SuspendUserRequestDto
import com.mychattingpro.core.network.UnbanPhoneRequestDto
import com.mychattingpro.core.network.UpdateReportStatusRequestDto
import com.mychattingpro.core.network.WarnUserRequestDto
import com.mychattingpro.domain.models.OwnerActivitySnapshot
import com.mychattingpro.domain.models.OwnerActivitySummary
import com.mychattingpro.domain.models.OwnerBannedPhoneItem
import com.mychattingpro.domain.models.OwnerBannedPhonesSnapshot
import com.mychattingpro.domain.models.OwnerReportItem
import com.mychattingpro.domain.models.OwnerReportsSnapshot
import com.mychattingpro.domain.models.OwnerTrackedUser
import com.mychattingpro.features.notifications.FcmPushHelper
import com.mychattingpro.features.notifications.RealtimeSyncService
import com.mychattingpro.domain.models.PinResetOtpChallenge
import com.mychattingpro.domain.models.PrivatePinStatus
import com.mychattingpro.domain.models.PublicUser
import com.mychattingpro.domain.models.SecurityAlertItem
import com.mychattingpro.domain.models.SystemServerStatus
import com.mychattingpro.domain.models.UserProfile
import com.mychattingpro.domain.repository.AuthRepository
import com.mychattingpro.domain.repository.CallRepository
import com.mychattingpro.domain.repository.ChatRepository
import com.mychattingpro.domain.repository.MessageRepository
import com.mychattingpro.domain.repository.OwnerRepository
import com.mychattingpro.domain.repository.PrivateChatRepository
import com.mychattingpro.domain.repository.ProfileRepository
import com.mychattingpro.domain.repository.SafetyRepository
import com.mychattingpro.features.media.MediaUploadHelper
import com.mychattingpro.features.notifications.AppNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class AuthRepositoryImpl(
    private val context: Context,
    private val api: CloudflareApiService,
    private val tokenStore: EncryptedTokenStore,
    private val prefsStore: AppPreferencesDataStore,
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val callHistoryDao: CallHistoryDao,
    private val socketManager: RealtimeSocketManager,
    private val errorMapper: ErrorMapper,
    private val privateChatLockManager: PrivateChatLockManager? = null,
    private val securityAlertDao: SecurityAlertDao? = null
) : AuthRepository {

    companion object {
        fun formatDeviceName(manufacturer: String, model: String): String {
            val cleanMfg = manufacturer.trim()
            val cleanModel = model.trim()
            if (cleanMfg.isEmpty() && cleanModel.isEmpty()) return "Android Device"
            val formattedMfg = cleanMfg.replaceFirstChar {
                if (it.isLowerCase()) it.titlecase() else it.toString()
            }
            val combined = when {
                cleanModel.isEmpty() -> formattedMfg
                cleanMfg.isEmpty() -> cleanModel.replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase() else it.toString()
                }
                cleanModel.startsWith(cleanMfg, ignoreCase = true) -> {
                    val rest = cleanModel.substring(cleanMfg.length).trimStart()
                    if (rest.isEmpty()) formattedMfg else "$formattedMfg $rest"
                }
                else -> "$formattedMfg $cleanModel"
            }
            return combined.take(60)
        }
    }

    override suspend fun checkPhoneAvailable(phoneE164: String): Result<Boolean> = runCatching {
        val response = api.checkPhoneAvailable(com.mychattingpro.core.network.CheckPhoneRequestDto(phone = phoneE164))
        if (!response.available) {
            throw AppException(AppError.DuplicateAccount)
        }
        true
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun register(
        phoneE164: String,
        country: Country,
        pin: String,
        confirmPin: String,
        displayName: String
    ): Result<UserProfile> = registerWithEmail(
        phoneE164 = phoneE164,
        country = country,
        pin = pin,
        confirmPin = confirmPin,
        displayName = displayName,
        email = null
    )

    override suspend fun registerWithEmail(
        phoneE164: String,
        country: Country,
        pin: String,
        confirmPin: String,
        displayName: String,
        email: String?
    ): Result<UserProfile> = runCatching {
        val cleanEmail = email?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        val response = api.register(
            RegisterRequestDto(
                phone = phoneE164,
                countryIso2 = country.iso2,
                callingCode = country.callingCode,
                pin = pin,
                confirmPin = confirmPin,
                displayName = displayName,
                deviceName = formatDeviceName(Build.MANUFACTURER, Build.MODEL),
                appVersion = BuildConfig.VERSION_NAME,
                email = cleanEmail
            )
        )
        tokenStore.saveSession(
            StoredSession(
                userId = response.user.id,
                phoneE164 = response.user.phoneE164,
                displayName = response.user.displayName,
                about = response.user.about,
                avatarMediaId = response.user.avatarMediaId,
                accessToken = response.accessToken,
                refreshToken = response.refreshToken
            )
        )
        socketManager.start()
        runCatching { syncNotificationEndpoint() }
        UserProfile(
            id = response.user.id,
            phoneE164 = response.user.phoneE164,
            displayName = response.user.displayName,
            about = response.user.about,
            avatarMediaId = response.user.avatarMediaId,
            email = cleanEmail
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun login(phoneE164: String, pin: String): Result<UserProfile> = runCatching {
        val response = api.login(
            LoginRequestDto(
                phone = phoneE164,
                pin = pin,
                deviceName = formatDeviceName(Build.MANUFACTURER, Build.MODEL),
                appVersion = BuildConfig.VERSION_NAME
            )
        )
        tokenStore.saveSession(
            StoredSession(
                userId = response.user.id,
                phoneE164 = response.user.phoneE164,
                displayName = response.user.displayName,
                about = response.user.about,
                avatarMediaId = response.user.avatarMediaId,
                accessToken = response.accessToken,
                refreshToken = response.refreshToken
            )
        )
        socketManager.start()
        runCatching { syncNotificationEndpoint() }
        UserProfile(
            id = response.user.id,
            phoneE164 = response.user.phoneE164,
            displayName = response.user.displayName,
            about = response.user.about,
            avatarMediaId = response.user.avatarMediaId
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun logout(): Result<Unit> = runCatching {
        privateChatLockManager?.lock()
        runCatching { api.unregisterNotificationEndpoint() }
        FcmPushHelper.clearCachedToken(context)
        runCatching { api.logout() }
        socketManager.stop()
        tokenStore.clearSession()
        conversationDao.clearAll()
        messageDao.clearAll()
        messageDao.clearHiddenMessages()
        callHistoryDao.clearAll()
        callHistoryDao.clearHiddenCalls()
        securityAlertDao?.clearAll()
        AppNotificationManager(context).cancelAllSecurityNotifications()
    }

    override suspend fun logoutAllDevices(keepCurrent: Boolean): Result<Unit> = runCatching {
        if (!keepCurrent) {
            runCatching { api.unregisterNotificationEndpoint() }
            FcmPushHelper.clearCachedToken(context)
        }
        api.logoutAllDevices(LogoutAllRequestDto(keepCurrent = keepCurrent))
        securityAlertDao?.clearAll()
        AppNotificationManager(context).cancelAllSecurityNotifications()
        if (!keepCurrent) {
            privateChatLockManager?.lock()
            socketManager.stop()
            tokenStore.clearSession()
            conversationDao.clearAll()
            messageDao.clearAll()
            messageDao.clearHiddenMessages()
            callHistoryDao.clearAll()
            callHistoryDao.clearHiddenCalls()
        }
        Unit
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun changeLoginPin(
        currentPin: String,
        newPin: String,
        confirmNewPin: String
    ): Result<Unit> = runCatching {
        if (currentPin.length != 5 || !currentPin.all { it.isDigit() } ||
            newPin.length != 5 || !newPin.all { it.isDigit() }
        ) {
            throw AppException(AppError.InvalidPin)
        }
        if (newPin != confirmNewPin) {
            throw AppException(AppError.PinMismatch)
        }
        api.changeLoginPin(
            ChangeLoginPinRequestDto(
                currentPin = currentPin,
                newPin = newPin,
                confirmNewPin = confirmNewPin
            )
        )
        securityAlertDao?.deleteByTypes(listOf("new_login"))
        AppNotificationManager(context).cancelAllSecurityNotifications()
        Unit
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun generateRecoveryCode(currentPin: String): Result<String> = runCatching {
        if (currentPin.length != 5 || !currentPin.all { it.isDigit() }) {
            throw AppException(AppError.InvalidPin)
        }
        val res = api.generateRecoveryCode(GenerateRecoveryCodeRequestDto(currentPin = currentPin))
        prefsStore.setRecoveryCodeConfigured(true)
        res.recoveryCode
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun resetLoginPinWithRecoveryCode(
        phoneE164: String,
        recoveryCode: String,
        newPin: String,
        confirmNewPin: String
    ): Result<UserProfile> = runCatching {
        if (newPin.length != 5 || !newPin.all { it.isDigit() }) {
            throw AppException(AppError.InvalidPin)
        }
        if (newPin != confirmNewPin) {
            throw AppException(AppError.PinMismatch)
        }
        val cleanedCode = recoveryCode.trim().uppercase()
        if (cleanedCode.replace("-", "").length < 10) {
            throw AppException(AppError.InvalidRecoveryCode)
        }
        val response = api.resetLoginPinWithRecoveryCode(
            ResetLoginPinRequestDto(
                phone = phoneE164,
                recoveryCode = cleanedCode,
                newPin = newPin,
                confirmNewPin = confirmNewPin,
                deviceName = formatDeviceName(Build.MANUFACTURER, Build.MODEL),
                appVersion = BuildConfig.VERSION_NAME
            )
        )
        tokenStore.saveSession(
            StoredSession(
                userId = response.user.id,
                phoneE164 = response.user.phoneE164,
                displayName = response.user.displayName,
                about = response.user.about,
                avatarMediaId = response.user.avatarMediaId,
                accessToken = response.accessToken,
                refreshToken = response.refreshToken
            )
        )
        socketManager.start()
        runCatching { syncNotificationEndpoint() }
        UserProfile(
            id = response.user.id,
            phoneE164 = response.user.phoneE164,
            displayName = response.user.displayName,
            about = response.user.about,
            avatarMediaId = response.user.avatarMediaId
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun requestPinResetOtp(phoneE164: String): Result<PinResetOtpChallenge> = runCatching {
        val response = api.requestPinResetOtp(RequestPinResetOtpDto(phone = phoneE164))
        PinResetOtpChallenge(
            maskedEmail = response.maskedEmail,
            expiresInSeconds = response.expiresInSeconds.coerceIn(1, 60),
            expiresAtMs = response.expiresAtMs
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun verifyPinResetOtp(phoneE164: String, otp: String): Result<String> = runCatching {
        val cleanOtp = otp.trim()
        if (cleanOtp.length != 6 || !cleanOtp.all { it.isDigit() }) {
            throw AppException(AppError.InvalidOtp)
        }
        val response = api.verifyPinResetOtp(VerifyPinResetOtpDto(phone = phoneE164, otp = cleanOtp))
        response.resetToken
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun confirmPinResetWithOtp(
        resetToken: String,
        newPin: String,
        confirmNewPin: String
    ): Result<UserProfile> = runCatching {
        if (newPin.length != 5 || !newPin.all { it.isDigit() }) {
            throw AppException(AppError.InvalidPin)
        }
        if (newPin != confirmNewPin) {
            throw AppException(AppError.PinMismatch)
        }
        val response = api.confirmPinResetWithOtp(
            ConfirmPinResetOtpDto(
                resetToken = resetToken,
                newPin = newPin,
                confirmNewPin = confirmNewPin,
                deviceName = formatDeviceName(Build.MANUFACTURER, Build.MODEL),
                appVersion = BuildConfig.VERSION_NAME
            )
        )
        tokenStore.saveSession(
            StoredSession(
                userId = response.user.id,
                phoneE164 = response.user.phoneE164,
                displayName = response.user.displayName,
                about = response.user.about,
                avatarMediaId = response.user.avatarMediaId,
                accessToken = response.accessToken,
                refreshToken = response.refreshToken
            )
        )
        socketManager.start()
        runCatching { syncNotificationEndpoint() }
        UserProfile(
            id = response.user.id,
            phoneE164 = response.user.phoneE164,
            displayName = response.user.displayName,
            about = response.user.about,
            avatarMediaId = response.user.avatarMediaId
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun deleteAccount(pin: String, confirmText: String): Result<String> = runCatching {
        if (confirmText.trim().uppercase() != "DELETE") {
            throw AppException(AppError.InvalidDeleteConfirmation)
        }
        runCatching { api.unregisterNotificationEndpoint() }
        FcmPushHelper.clearCachedToken(context)
        val response = api.deleteAccount(
            DeleteAccountRequestDto(
                pin = pin,
                confirmText = confirmText.trim().uppercase()
            )
        )
        if (!response.deleted) {
            throw AppException(AppError.ServerError())
        }
        privateChatLockManager?.lock()
        socketManager.stop()
        tokenStore.clearSession()
        conversationDao.clearAll()
        messageDao.clearAll()
        messageDao.clearHiddenMessages()
        callHistoryDao.clearAll()
        callHistoryDao.clearHiddenCalls()
        securityAlertDao?.clearAll()
        AppNotificationManager(context).cancelAllSecurityNotifications()
        prefsStore.setRecoveryCodeConfigured(false)
        response.retentionNotice
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun wipeAllMediaAndChats(): Result<Unit> = runCatching {
        val res = api.wipeAllUserMediaAndChats()
        if (!res.ok) {
            throw AppException(AppError.ServerError())
        }
        conversationDao.clearAll()
        messageDao.clearAll()
        messageDao.clearHiddenMessages()
        callHistoryDao.clearAll()
        callHistoryDao.clearHiddenCalls()
        CacheManager.clearAllUserMediaCache(context)
        Unit
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun getActiveSessions(): Result<List<ActiveDeviceSession>> = runCatching {
        api.listActiveSessions().sessions.map { s ->
            ActiveDeviceSession(
                sessionId = s.sessionId,
                deviceId = s.deviceId,
                deviceName = s.deviceName,
                platform = s.platform,
                appVersion = s.appVersion,
                lastUsedAtMs = s.lastUsedAtMs,
                createdAtMs = s.createdAtMs,
                isCurrent = s.isCurrent
            )
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun revokeSession(sessionId: String): Result<Unit> = runCatching {
        api.revokeSession(sessionId)
        val notifManager = AppNotificationManager(context)
        securityAlertDao?.getBySessionId(sessionId)?.forEach { alert ->
            notifManager.cancelSecurityAlertNotification(alert.id)
        }
        securityAlertDao?.deleteBySessionId(sessionId)
        Unit
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun syncNotificationEndpoint(): Result<Unit> = runCatching {
        if (tokenStore.getSession() == null) return@runCatching
        val prefs = prefsStore.current()
        if (!prefs.notificationsEnabled) {
            api.unregisterNotificationEndpoint()
            FcmPushHelper.markRegisteredOnServer(context, false)
            return@runCatching
        }
        val useUnifiedPush = prefs.unifiedPushEnabled && prefs.unifiedPushEndpointUrl.startsWith("https://")
        if (useUnifiedPush) {
            api.registerNotificationEndpoint(
                NotificationEndpointRequestDto(
                    transport = "unified_push",
                    endpointUrl = prefs.unifiedPushEndpointUrl
                )
            )
            FcmPushHelper.markRegisteredOnServer(context, false)
            return@runCatching
        }
        val fcmToken = FcmPushHelper.fetchTokenOrNull(context)
        if (!fcmToken.isNullOrBlank()) {
            api.registerNotificationEndpoint(
                NotificationEndpointRequestDto(
                    transport = "fcm",
                    endpointUrl = fcmToken
                )
            )
            FcmPushHelper.markRegisteredOnServer(context, true)
            RealtimeSyncService.stop(context)
            return@runCatching
        }
        FcmPushHelper.markRegisteredOnServer(context, false)
        api.registerNotificationEndpoint(
            NotificationEndpointRequestDto(
                transport = "websocket_foreground",
                endpointUrl = null
            )
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override fun observeSecurityAlerts(): Flow<List<SecurityAlertItem>> =
        securityAlertDao?.observeAlerts()?.map { rows -> rows.map { it.toDomain() } }
            ?: flowOf(emptyList())

    override fun observeUnreadSecurityAlertsCount(): Flow<Int> =
        securityAlertDao?.observeUnreadCount() ?: flowOf(0)

    override suspend fun refreshSecurityAlerts(): Result<List<SecurityAlertItem>> = runCatching {
        val dao = securityAlertDao ?: return@runCatching emptyList()
        val existingAll = dao.getAll()
        val existingById = existingAll.associateBy { it.id }
        val existingSessionAlerts = existingAll
            .filter { !it.sessionId.isNullOrBlank() && it.alertType == "new_login" }
            .associateBy { it.sessionId!! }

        val response = api.listSecurityAlerts()
        val newlyInserted = mutableListOf<SecurityAlertItem>()
        val upserts = response.alerts
            .filter { !(it.isCurrentSession && it.alertType == "new_login") }
            .map { dto ->
                val matchingRealtime = dto.sessionId?.let { existingSessionAlerts[it] }
                val existing = existingById[dto.id] ?: matchingRealtime
                if (matchingRealtime != null && matchingRealtime.id != dto.id) {
                    dao.deleteById(matchingRealtime.id)
                }
                val isRead = existing?.isRead ?: false
                val entity = SecurityAlertEntity(
                    id = dto.id,
                    alertType = dto.alertType,
                    deviceName = dto.deviceName,
                    sessionId = dto.sessionId,
                    createdAtMs = dto.createdAtMs,
                    isSessionActive = dto.isSessionActive,
                    isRead = isRead
                )
                if (existing == null) {
                    newlyInserted.add(entity.toDomain())
                }
                entity
            }
        val serverIds = upserts.map { it.id }.toSet()
        val notifManager = AppNotificationManager(context)
        existingAll.filter { it.id !in serverIds }.forEach { stale ->
            dao.deleteById(stale.id)
            notifManager.cancelSecurityAlertNotification(stale.id)
        }
        if (upserts.isNotEmpty()) {
            dao.upsertAll(upserts)
        }
        newlyInserted
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun markAllSecurityAlertsRead() {
        securityAlertDao?.markAllRead()
    }

    override suspend fun markSecurityAlertRead(alertId: String) {
        securityAlertDao?.markRead(alertId)
    }
}

class ProfileRepositoryImpl(
    private val context: Context,
    private val api: CloudflareApiService,
    private val tokenStore: EncryptedTokenStore,
    private val errorMapper: ErrorMapper
) : ProfileRepository {

    override suspend fun fetchMyProfile(): Result<UserProfile> = runCatching {
        val dto = api.getMyProfile()
        tokenStore.updateUserProfile(dto.displayName, dto.about, dto.avatarMediaId)
        UserProfile(
            id = dto.id,
            phoneE164 = dto.phoneE164,
            displayName = dto.displayName,
            about = dto.about,
            avatarMediaId = dto.avatarMediaId,
            isOnline = dto.isOnline,
            lastSeenMs = dto.lastSeenMs,
            email = dto.email
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun updateProfile(
        displayName: String,
        about: String,
        avatarMediaId: String?
    ): Result<UserProfile> = runCatching {
        val dto = api.updateMyProfile(
            UpdateProfileRequestDto(
                displayName = displayName,
                about = about,
                avatarMediaId = avatarMediaId,
                email = null
            )
        )
        tokenStore.updateUserProfile(dto.displayName, dto.about, dto.avatarMediaId)
        UserProfile(
            id = dto.id,
            phoneE164 = dto.phoneE164,
            displayName = dto.displayName,
            about = dto.about,
            avatarMediaId = dto.avatarMediaId,
            email = dto.email
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun updateProfileWithEmail(
        displayName: String,
        about: String,
        avatarMediaId: String?,
        email: String?
    ): Result<UserProfile> = runCatching {
        val dto = api.updateMyProfile(
            UpdateProfileRequestDto(
                displayName = displayName,
                about = about,
                avatarMediaId = avatarMediaId,
                email = email?.trim()?.lowercase().orEmpty()
            )
        )
        tokenStore.updateUserProfile(dto.displayName, dto.about, dto.avatarMediaId)
        UserProfile(
            id = dto.id,
            phoneE164 = dto.phoneE164,
            displayName = dto.displayName,
            about = dto.about,
            avatarMediaId = dto.avatarMediaId,
            email = dto.email
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun uploadProfilePhoto(uri: Uri): Result<MediaAttachment> = runCatching {
        val prepared = MediaUploadHelper.prepareImageForUpload(context, uri, maxDimension = 800, quality = 85)
        try {
            val part = MultipartBody.Part.createFormData(
                "file",
                prepared.filename,
                ProgressRequestBody(prepared.file, prepared.mimeType.toMediaTypeOrNull()) {}
            )
            val catBody = "profile".toRequestBody("text/plain".toMediaTypeOrNull())
            val resp = api.uploadMedia(part, catBody, null, null)
            MediaAttachment(
                id = resp.media.id,
                category = resp.media.category,
                originalFilename = resp.media.originalFilename,
                mimeType = resp.media.mimeType,
                sizeBytes = resp.media.sizeBytes
            )
        } finally {
            prepared.file.delete()
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }
}

class ChatRepositoryImpl(
    private val api: CloudflareApiService,
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val socketManager: RealtimeSocketManager,
    private val tokenStore: EncryptedTokenStore,
    private val errorMapper: ErrorMapper,
    private val privateChatLockManager: PrivateChatLockManager? = null
) : ChatRepository {

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recentlyDeletedConversationIds = ConcurrentHashMap<String, Long>()

    init {
        syncScope.launch {
            socketManager.events.collect { event ->
                when (event) {
                    is RealtimeEvent.MessageNew -> {
                        val msg = event.message
                        recentlyDeletedConversationIds.remove(msg.conversationId)
                        val myId = tokenStore.getSession()?.userId
                        val localConv = conversationDao.getById(msg.conversationId)
                        val effectivePrivate = msg.isPrivate || (localConv?.isPrivate == true)
                        if (effectivePrivate) {
                            if (privateChatLockManager?.currentTokenOrNull() != null) {
                                messageDao.upsert(preserveLocalUri(messageDao, msg.toEntity(myId, forcePrivate = true)))
                                if (myId != null && msg.senderId != myId) {
                                    runCatching {
                                        api.markPrivateReceipts(
                                            ReceiptsRequestDto(
                                                conversationId = msg.conversationId,
                                                messageIds = listOf(msg.id),
                                                type = "delivered"
                                            )
                                        )
                                    }
                                }
                                runCatching {
                                    val resp = api.listPrivateConversations()
                                    val entities = resp.conversations.map { it.toEntity(forcePrivate = true) }
                                    if (entities.isEmpty()) {
                                        conversationDao.deleteAllByPrivacy(isPrivate = true)
                                    } else {
                                        conversationDao.deleteMissingByPrivacy(
                                            isPrivate = true,
                                            activeIds = entities.map { it.id }
                                        )
                                        conversationDao.upsertAll(entities)
                                        entities.forEach { conversationDao.deleteRegularCopiesForPeer(it.peerUserId) }
                                    }
                                }
                            }
                        } else {
                            messageDao.upsert(preserveLocalUri(messageDao, msg.toEntity(myId, forcePrivate = false)))
                            if (myId != null && msg.senderId != myId) {
                                runCatching {
                                    api.markReceipts(
                                        ReceiptsRequestDto(
                                            conversationId = msg.conversationId,
                                            messageIds = listOf(msg.id),
                                            type = "delivered"
                                        )
                                    )
                                }
                            }
                            runCatching { refreshConversations() }
                        }
                    }
                    is RealtimeEvent.MessageDelivered -> {
                        messageDao.markDelivered(event.messageIds, event.atMs)
                    }
                    is RealtimeEvent.MessageRead -> {
                        messageDao.markRead(event.messageIds, event.atMs)
                    }
                    is RealtimeEvent.MessageDeleted -> {
                        messageDao.markDeletedForAll(event.messageId, event.deletedAtMs)
                        val deletedMsg = messageDao.getById(event.messageId)
                        val localConv = deletedMsg?.let { conversationDao.getById(it.conversationId) }
                        val effectivePrivate = event.isPrivate ||
                            (localConv?.isPrivate == true) ||
                            (deletedMsg?.isPrivate == true)
                        if (effectivePrivate) {
                            if (privateChatLockManager?.currentTokenOrNull() != null) {
                                runCatching {
                                    val resp = api.listPrivateConversations()
                                    val entities = resp.conversations.map { it.toEntity(forcePrivate = true) }
                                    if (entities.isEmpty()) {
                                        conversationDao.deleteAllByPrivacy(isPrivate = true)
                                    } else {
                                        conversationDao.deleteMissingByPrivacy(
                                            isPrivate = true,
                                            activeIds = entities.map { it.id }
                                        )
                                        conversationDao.upsertAll(entities)
                                        entities.forEach { conversationDao.deleteRegularCopiesForPeer(it.peerUserId) }
                                    }
                                }
                            }
                        } else {
                            runCatching { refreshConversations() }
                        }
                    }
                    is RealtimeEvent.PresenceChanged -> {
                        conversationDao.updatePeerPresence(event.userId, event.isOnline, event.lastSeenMs)
                    }
                    is RealtimeEvent.BlockStatusChanged -> {
                        val myId = tokenStore.currentSessionOrNull()?.userId ?: tokenStore.getSession()?.userId
                        if (myId != null) {
                            if (event.actorUserId == myId) {
                                conversationDao.updateBlockedByMe(event.targetUserId, event.isBlockedByActor)
                            } else if (event.targetUserId == myId) {
                                conversationDao.updateHasBlockedMe(event.actorUserId, event.isBlockedByActor)
                            }
                            runCatching { refreshConversations() }
                            if (privateChatLockManager?.currentTokenOrNull() != null) {
                                runCatching {
                                    val resp = api.listPrivateConversations()
                                    val entities = resp.conversations.map { it.toEntity(forcePrivate = true) }
                                    if (entities.isEmpty()) {
                                        conversationDao.deleteAllByPrivacy(isPrivate = true)
                                    } else {
                                        conversationDao.deleteMissingByPrivacy(
                                            isPrivate = true,
                                            activeIds = entities.map { it.id }
                                        )
                                        conversationDao.upsertAll(entities)
                                    }
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    override fun observeConversations(): Flow<List<Conversation>> =
        conversationDao.observeConversations().map { list -> list.map { it.toDomain() } }

    override fun observeConversation(conversationId: String): Flow<Conversation?> =
        conversationDao.observeConversation(conversationId).map { it?.toDomain() }

    override fun observeLastMessageStatuses(): Flow<Map<String, MessageStatus>> =
        messageDao.observeConversationStatusHints(isPrivate = false).map { rows ->
            mapConversationStatusHints(rows, tokenStore.currentSessionOrNull()?.userId)
        }

    override suspend fun refreshConversations(): Result<Unit> = runCatching {
        val nowMs = System.currentTimeMillis()
        recentlyDeletedConversationIds.entries.removeIf { it.value <= nowMs }
        val resp = api.listConversations()
        val entities = resp.conversations
            .filter { !recentlyDeletedConversationIds.containsKey(it.id) }
            .map { it.toEntity(forcePrivate = false) }
        if (entities.isEmpty()) {
            conversationDao.deleteAllByPrivacy(isPrivate = false)
        } else {
            conversationDao.deleteMissingByPrivacy(isPrivate = false, activeIds = entities.map { it.id })
            conversationDao.upsertAll(entities)
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun searchUser(phoneE164: String, nameFilter: String?): Result<PublicUser?> = runCatching {
        val resp = api.searchUsers(phoneE164, nameFilter?.takeIf { it.isNotBlank() })
        val u = resp.user
        if (!resp.found || u == null) {
            null
        } else {
            PublicUser(
                id = u.id,
                displayName = u.displayName,
                about = u.about,
                avatarMediaId = u.avatarMediaId,
                isOnline = u.isOnline,
                lastSeenMs = u.lastSeenMs
            )
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun startDirectChat(targetUserId: String): Result<Conversation> = runCatching {
        val resp = api.createOrGetDirectConversation(DirectConversationRequestDto(targetUserId))
        val entity = resp.conversation.toEntity()
        recentlyDeletedConversationIds.remove(entity.id)
        conversationDao.upsert(entity)
        entity.toDomain()
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setPinned(conversationId: String, pinned: Boolean): Result<Unit> = runCatching {
        api.updateConversationPreferences(conversationId, mapOf("isPinned" to pinned))
        conversationDao.updatePinned(conversationId, pinned, if (pinned) System.currentTimeMillis() else null)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setArchived(conversationId: String, archived: Boolean): Result<Unit> = runCatching {
        api.updateConversationPreferences(conversationId, mapOf("isArchived" to archived))
        conversationDao.updateArchived(conversationId, archived, if (archived) System.currentTimeMillis() else null)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setMutedUntil(conversationId: String, mutedUntilMs: Long?): Result<Unit> = runCatching {
        api.updateConversationPreferences(conversationId, mapOf("mutedUntilMs" to (mutedUntilMs ?: 0L)))
        conversationDao.updateMutedUntil(conversationId, mutedUntilMs?.takeIf { it > 0L })
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setCustomSound(
        conversationId: String,
        soundUri: String?,
        soundLabel: String?
    ): Result<Unit> = runCatching {
        api.updateConversationPreferences(
            conversationId,
            mapOf("customSoundUri" to (soundUri ?: ""), "customSoundLabel" to (soundLabel ?: ""))
        )
        conversationDao.updateCustomSound(
            conversationId,
            soundUri?.takeIf { it.isNotBlank() },
            soundLabel?.takeIf { it.isNotBlank() }
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setMarkedUnread(conversationId: String, unread: Boolean): Result<Unit> = runCatching {
        api.updateConversationPreferences(conversationId, mapOf("markedUnread" to unread))
        if (unread) {
            conversationDao.updateMarkedUnread(conversationId, true)
        } else {
            conversationDao.clearUnreadCount(conversationId)
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun clearConversation(conversationId: String): Result<Unit> = runCatching {
        val res = api.clearConversation(conversationId)
        messageDao.clearConversationMessages(conversationId, isPrivate = false)
        conversationDao.clearLastMessageSummary(conversationId, res.clearedAtMs)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun deleteConversation(conversationId: String): Result<Unit> = runCatching {
        try {
            api.deleteConversation(conversationId)
        } catch (httpErr: HttpException) {
            if (httpErr.code() != 404) throw httpErr
        }
        recentlyDeletedConversationIds[conversationId] = System.currentTimeMillis() + 10_000L
        messageDao.clearConversationMessages(conversationId, isPrivate = false)
        conversationDao.deleteById(conversationId)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun moveToPrivateChat(conversationId: String): Result<Unit> = runCatching {
        api.moveConversationToPrivate(conversationId)
        conversationDao.updatePrivateState(conversationId, true)
        conversationDao.updatePinned(conversationId, false, null)
        conversationDao.updateArchived(conversationId, false, null)
        messageDao.updateConversationMessagesPrivateState(conversationId, true)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun getPeerProfile(conversationId: String): Result<ConversationPeerProfile> = runCatching {
        val res = api.getConversationPeerProfile(conversationId)
        ConversationPeerProfile(
            user = PublicUser(
                id = res.user.id,
                displayName = res.user.displayName,
                about = res.user.about,
                avatarMediaId = res.user.avatarMediaId,
                isOnline = res.user.isOnline,
                lastSeenMs = res.user.lastSeenMs
            ),
            isBlockedByMe = res.isBlockedByMe,
            hasBlockedMe = res.hasBlockedMe
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun purgeExpiredLocalData(nowMs: Long) {
        // Automatic 20-day deletion is removed.
    }
}

class MessageRepositoryImpl(
    private val context: Context,
    private val api: CloudflareApiService,
    private val messageDao: MessageDao,
    private val conversationDao: ConversationDao,
    private val tokenStore: EncryptedTokenStore,
    private val errorMapper: ErrorMapper,
    private val privateChatLockManager: PrivateChatLockManager? = null
) : MessageRepository {

    override fun observeMessages(conversationId: String): Flow<List<Message>> =
        messageDao.observeMessages(conversationId).map { list -> list.map { it.toDomain() } }

    override suspend fun loadLatestMessages(conversationId: String): Result<Boolean> = runCatching {
        val page = api.listMessages(conversationId, limit = 40)
        val myId = tokenStore.getSession()?.userId
        if (page.messages.isNotEmpty()) {
            messageDao.upsertAll(page.messages.map { preserveLocalUri(messageDao, it.toEntity(myId)) })
        }
        page.hasMore
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun loadOlderMessages(
        conversationId: String,
        beforeTs: Long,
        beforeId: String
    ): Result<Boolean> = runCatching {
        val page = api.listMessages(conversationId, beforeTs = beforeTs, beforeId = beforeId, limit = 40)
        val myId = tokenStore.getSession()?.userId
        if (page.messages.isNotEmpty()) {
            messageDao.upsertAll(page.messages.map { preserveLocalUri(messageDao, it.toEntity(myId)) })
        }
        page.hasMore
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun sendTextMessage(
        conversationId: String,
        text: String,
        clientMessageId: String?,
        replyToMessageId: String?
    ): Result<Message> {
        val myId = tokenStore.getSession()?.userId ?: return Result.failure(AppException(AppError.SessionRevoked))
        val cid = clientMessageId ?: UUID.randomUUID().toString()
        val existing = messageDao.getByClientId(cid)
        val tempId = existing?.id ?: "pending_$cid"
        val pendingTs = existing?.createdAtMs ?: System.currentTimeMillis()
        val resolvedReplyId = replyToMessageId ?: existing?.replyToMessageId

        val pendingEntity = MessageEntity(
            id = tempId,
            conversationId = conversationId,
            senderId = myId,
            clientMessageId = cid,
            messageType = "text",
            bodyText = text,
            mediaId = null,
            mediaCategory = null,
            mediaFilename = null,
            mediaMimeType = null,
            mediaSizeBytes = null,
            mediaDurationMs = null,
            localStatus = "SENDING",
            localUri = null,
            uploadProgress = null,
            deletedForAllAtMs = null,
            createdAtMs = pendingTs,
            deliveredAtMs = null,
            readAtMs = null,
            replyToMessageId = resolvedReplyId
        )
        messageDao.upsert(pendingEntity)

        return runCatching {
            val resp = api.sendMessage(
                SendMessageRequestDto(
                    conversationId = conversationId,
                    clientMessageId = cid,
                    messageType = "text",
                    bodyText = text,
                    replyToMessageId = resolvedReplyId
                )
            )
            if (tempId != resp.message.id) {
                messageDao.deleteById(tempId)
            }
            val canonical = resp.message.toEntity(myId)
            messageDao.upsert(canonical)
            canonical.toDomain()
        }.recoverCatching { err ->
            val mapped = errorMapper.map(err)
            val nextStatus = if (mapped is AppError.NetworkUnavailable) "SENDING" else "FAILED"
            messageDao.upsert(pendingEntity.copy(localStatus = nextStatus))
            throw AppException(mapped)
        }
    }

    override suspend fun sendMediaMessage(
        conversationId: String,
        uri: Uri,
        messageType: MessageType,
        category: String,
        caption: String?,
        durationMs: Long?,
        existingClientMessageId: String?,
        replyToMessageId: String?,
        onProgress: (Float) -> Unit
    ): Result<Message> {
        val myId = tokenStore.getSession()?.userId ?: return Result.failure(AppException(AppError.SessionRevoked))
        val cid = existingClientMessageId ?: UUID.randomUUID().toString()
        val existing = messageDao.getByClientId(cid)
        val tempId = existing?.id ?: "pending_$cid"
        val pendingTs = existing?.createdAtMs ?: System.currentTimeMillis()
        val resolvedReplyId = replyToMessageId ?: existing?.replyToMessageId

        val pendingEntity = MessageEntity(
            id = tempId,
            conversationId = conversationId,
            senderId = myId,
            clientMessageId = cid,
            messageType = messageType.name.lowercase(),
            bodyText = caption,
            mediaId = null,
            mediaCategory = category,
            mediaFilename = uri.lastPathSegment ?: "media",
            mediaMimeType = null,
            mediaSizeBytes = null,
            mediaDurationMs = durationMs,
            localStatus = "SENDING",
            localUri = uri.toString(),
            uploadProgress = 0.05f,
            deletedForAllAtMs = null,
            createdAtMs = pendingTs,
            deliveredAtMs = null,
            readAtMs = null,
            replyToMessageId = resolvedReplyId
        )
        messageDao.upsert(pendingEntity)

        var tempFileToDelete: File? = null
        var succeeded = false
        return runCatching {
            val prepared = if (messageType == MessageType.IMAGE) {
                MediaUploadHelper.prepareImageForUpload(context, uri)
            } else {
                MediaUploadHelper.copyUriToTempFile(context, uri)
            }
            tempFileToDelete = prepared.file

            val maxAllowedBytes = when (category) {
                "image", "profile" -> 10L * 1024L * 1024L
                "audio" -> 15L * 1024L * 1024L
                "file" -> MediaUploadHelper.MAX_DIRECT_UPLOAD_BYTES
                else -> MediaUploadHelper.MAX_UPLOAD_BYTES
            }
            if (prepared.sizeBytes <= 0L) {
                throw AppException(AppError.EmptyMediaFile)
            }
            if (prepared.sizeBytes > maxAllowedBytes) {
                throw AppException(AppError.MediaTooLarge((maxAllowedBytes / (1024L * 1024L)).toInt()))
            }

            messageDao.upsert(
                pendingEntity.copy(
                    mediaFilename = prepared.filename,
                    mediaMimeType = prepared.mimeType,
                    mediaSizeBytes = prepared.sizeBytes,
                    mediaWidth = prepared.width,
                    mediaHeight = prepared.height
                )
            )

            val uploadResp = uploadPreparedMedia(
                api = api,
                prepared = prepared,
                category = category,
                conversationId = conversationId,
                durationMs = durationMs,
                onProgress = onProgress
            )
            val msgResp = api.sendMessage(
                SendMessageRequestDto(
                    conversationId = conversationId,
                    clientMessageId = cid,
                    messageType = messageType.name.lowercase(),
                    bodyText = caption,
                    mediaId = uploadResp.media.id,
                    replyToMessageId = resolvedReplyId
                )
            )
            if (tempId != msgResp.message.id) {
                messageDao.deleteById(tempId)
            }
            val offlineSavedFile = persistUploadedMediaLocally(
                context = context,
                mediaId = uploadResp.media.id,
                messageType = messageType,
                sourceFile = prepared.file,
                filename = prepared.filename
            )
            val canonical = msgResp.message.toEntity(myId).copy(
                localUri = offlineSavedFile?.let { Uri.fromFile(it).toString() }
            )
            messageDao.upsert(canonical)
            succeeded = true
            canonical.toDomain()
        }.recoverCatching { err ->
            val mapped = errorMapper.map(err)
            val nextStatus = if (mapped is AppError.NetworkUnavailable) "SENDING" else "FAILED"
            messageDao.upsert(pendingEntity.copy(localStatus = nextStatus, uploadProgress = null))
            throw AppException(mapped)
        }.also {
            if (tempFileToDelete?.parentFile?.name == "temp_media") {
                tempFileToDelete.delete()
            }
            if (succeeded && uri.scheme == "file") {
                val orig = uri.path?.let { File(it) }
                if (orig != null && orig.parentFile?.name == "voice" && orig.exists()) {
                    orig.delete()
                }
            }
        }
    }

    override suspend fun retryFailedMessage(message: Message, onProgress: (Float) -> Unit): Result<Message> {
        return if (message.type == MessageType.TEXT) {
            sendTextMessage(
                conversationId = message.conversationId,
                text = message.bodyText.orEmpty(),
                clientMessageId = message.clientMessageId,
                replyToMessageId = message.replyToMessageId
            )
        } else {
            val uriStr = message.localUri ?: return Result.failure(AppException(AppError.StorageFailure))
            val cat = when (message.type) {
                MessageType.IMAGE -> "image"
                MessageType.VIDEO -> "video"
                MessageType.VOICE, MessageType.AUDIO -> "audio"
                else -> "file"
            }
            sendMediaMessage(
                conversationId = message.conversationId,
                uri = Uri.parse(uriStr),
                messageType = message.type,
                category = cat,
                caption = message.bodyText,
                durationMs = message.media?.durationMs,
                existingClientMessageId = message.clientMessageId,
                replyToMessageId = message.replyToMessageId,
                onProgress = onProgress
            )
        }
    }

    override suspend fun retryAllPendingMessages(): Int {
        if (tokenStore.getSession() == null) return 0
        val pending = messageDao.getPendingOrFailedMessages()
        var retriedCount = 0
        for (entity in pending) {
            if (entity.isPrivate && privateChatLockManager?.currentTokenOrNull() == null) {
                continue
            }
            val conv = conversationDao.getById(entity.conversationId)
            if (conv != null && (conv.isBlockedByMe || conv.hasBlockedMe)) {
                continue
            }
            val domain = entity.toDomain()
            if (entity.isPrivate) {
                // Only retry text in background for private chats if unlocked
                if (domain.type == MessageType.TEXT) {
                    val res = runCatching {
                        api.sendPrivateMessage(
                            SendMessageRequestDto(
                                conversationId = entity.conversationId,
                                clientMessageId = entity.clientMessageId,
                                messageType = "text",
                                bodyText = entity.bodyText,
                                replyToMessageId = entity.replyToMessageId
                            )
                        )
                    }
                    if (res.isSuccess) {
                        val msg = res.getOrThrow().message
                        if (entity.id != msg.id) messageDao.deleteById(entity.id)
                        messageDao.upsert(msg.toEntity(entity.senderId, forcePrivate = true))
                        retriedCount++
                    }
                }
            } else {
                val result = retryFailedMessage(domain) {}
                if (result.isSuccess) retriedCount++
            }
        }
        return retriedCount
    }

    override suspend fun markReceipts(conversationId: String, messageIds: List<String>, read: Boolean): Result<Unit> =
        runCatching {
            if (messageIds.isEmpty()) return@runCatching
            api.markReceipts(
                ReceiptsRequestDto(
                    conversationId = conversationId,
                    messageIds = messageIds,
                    type = if (read) "read" else "delivered"
                )
            )
            if (read) {
                conversationDao.clearUnreadCount(conversationId)
            }
        }

    override suspend fun deleteOwnMessage(messageId: String): Result<Unit> = runCatching {
        val existing = messageDao.getById(messageId)
        val now = System.currentTimeMillis()
        if (messageId.startsWith("pending_")) {
            messageDao.deleteById(messageId)
            syncConversationPreviewAfterLocalDelete(conversationDao, messageDao, existing?.conversationId, isPrivate = false)
            return@runCatching
        }
        api.deleteMessage(messageId)
        messageDao.markDeletedForAll(messageId, now)
        cleanupCachedMediaFiles(context, existing?.mediaId)
        if (existing != null) {
            val conv = conversationDao.getById(existing.conversationId)
            if (conv?.lastMessageId == messageId) {
                conversationDao.updateLastMessageSummary(
                    conversationId = existing.conversationId,
                    lastMessageId = messageId,
                    lastMessagePreview = "Message deleted",
                    lastMessageType = existing.messageType,
                    lastMessageSenderId = existing.senderId,
                    lastMessageAtMs = existing.createdAtMs
                )
            }
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun deleteMessageForMe(messageId: String): Result<Unit> = runCatching {
        val existing = messageDao.getById(messageId)
        val now = System.currentTimeMillis()
        if (!messageId.startsWith("pending_")) {
            api.deleteMessageForMe(messageId)
            messageDao.hideMessage(HiddenMessageEntity(messageId = messageId, hiddenAtMs = now))
        }
        messageDao.deleteById(messageId)
        syncConversationPreviewAfterLocalDelete(conversationDao, messageDao, existing?.conversationId, isPrivate = false)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun getSignedMediaUrl(mediaId: String): Result<String> = runCatching {
        api.getSignedMediaUrl(mediaId).downloadUrl
    }.recoverCatching { throw AppException(errorMapper.map(it)) }
}

class SafetyRepositoryImpl(
    private val api: CloudflareApiService,
    private val conversationDao: ConversationDao,
    private val errorMapper: ErrorMapper
) : SafetyRepository {
    override suspend fun getBlockedUsers(): Result<List<BlockedUser>> = runCatching {
        api.getBlockedUsers().blockedUsers.map {
            BlockedUser(it.userId, it.displayName, it.avatarMediaId, it.blockedAtMs)
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun blockUser(targetUserId: String): Result<Unit> = runCatching {
        api.blockUser(BlockUserRequestDto(targetUserId))
        conversationDao.updateBlockedByMe(targetUserId, true)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun unblockUser(targetUserId: String): Result<Unit> = runCatching {
        api.unblockUser(targetUserId)
        conversationDao.updateBlockedByMe(targetUserId, false)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun report(
        targetUserId: String,
        messageId: String?,
        reason: String,
        details: String?
    ): Result<Unit> = runCatching {
        api.submitReport(ReportRequestDto(targetUserId, messageId, reason, details))
    }.recoverCatching { throw AppException(errorMapper.map(it)) }
}

class CallRepositoryImpl(
    private val api: CloudflareApiService,
    private val callHistoryDao: CallHistoryDao,
    private val errorMapper: ErrorMapper
) : CallRepository {

    override fun observeCallHistory(): Flow<List<CallHistoryItem>> =
        callHistoryDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeCallsForPeer(conversationId: String, peerUserId: String): Flow<List<CallHistoryItem>> =
        callHistoryDao.observeCallsForPeer(conversationId, peerUserId).map { list -> list.map { it.toDomain() } }

    override suspend fun refreshCallHistory(filter: CallHistoryFilter): Result<List<CallHistoryItem>> = runCatching {
        val res = api.getCallHistory(filter = filter.apiValue, limit = 80)
        val entities = res.calls.map { it.toEntity() }
        if (filter == CallHistoryFilter.ALL) {
            callHistoryDao.replaceAll(entities)
        }
        entities.map { it.toDomain() }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun deleteCallRecord(callId: String): Result<Unit> = runCatching {
        val cleanId = callId.trim()
        require(cleanId.isNotEmpty())
        api.deleteCallHistoryItem(cleanId)
        callHistoryDao.hideCall(HiddenCallEntity(callId = cleanId, hiddenAtMs = System.currentTimeMillis()))
        callHistoryDao.deleteById(cleanId)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun deleteCallRecords(callIds: List<String>): Result<Unit> = runCatching {
        val cleanIds = callIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return@runCatching
        api.deleteCallHistoryBatch(DeleteCallHistoryBatchRequestDto(callIds = cleanIds))
        val now = System.currentTimeMillis()
        callHistoryDao.hideCalls(cleanIds.map { HiddenCallEntity(callId = it, hiddenAtMs = now) })
        callHistoryDao.deleteByIds(cleanIds)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun clearAllCallHistory(): Result<Unit> = runCatching {
        api.clearAllCallHistory()
        callHistoryDao.clearAll()
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun purgeExpiredLocalCalls(nowMs: Long) {
        // Automatic 20-day deletion is removed.
    }

    override suspend fun fetchIceServers(): Result<Pair<List<IceServerConfig>, Boolean>> = runCatching {
        val resp = api.getIceServers()
        resp.iceServers.map { IceServerConfig(it.urls, it.username, it.credential) } to resp.turnConfigured
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun initiateCall(conversationId: String, calleeId: String, isVideo: Boolean): Result<String> =
        runCatching {
            val resp = api.initiateCall(
                CreateCallRequestDto(
                    conversationId = conversationId,
                    calleeId = calleeId,
                    callType = if (isVideo) "video" else "audio"
                )
            )
            resp.call.callId
        }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun updateCallState(callId: String, action: String): Result<Unit> = runCatching {
        api.updateCallState(callId, UpdateCallStateRequestDto(action))
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun getCallStatus(callId: String): Result<String?> = runCatching {
        api.getCallStatus(callId).status
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun sendCallSignal(
        callId: String,
        type: String,
        conversationId: String,
        targetUserId: String,
        payload: org.json.JSONObject
    ): Result<Unit> = runCatching {
        val bodyObj = org.json.JSONObject().apply {
            put("type", type)
            if (conversationId.isNotBlank()) put("conversationId", conversationId)
            if (targetUserId.isNotBlank()) put("targetUserId", targetUserId)
            put("payload", payload)
        }
        api.sendCallSignal(
            callId = callId,
            body = bodyObj.toString().toRequestBody("application/json".toMediaTypeOrNull())
        )
    }

    override suspend fun pullCallSignals(callId: String, afterMs: Long): Result<List<org.json.JSONObject>> =
        runCatching {
            val raw = api.getCallSignals(callId = callId, afterMs = afterMs).string()
            val root = org.json.JSONObject(raw)
            val arr = root.optJSONArray("signals") ?: return@runCatching emptyList()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(it) }
                }
            }
        }
}

class OwnerRepositoryImpl(
    private val api: CloudflareApiService,
    private val errorMapper: ErrorMapper
) : OwnerRepository {
    override suspend fun fetchOwnerActivity(
        ownerKey: String,
        query: String,
        page: Int,
        limit: Int
    ): Result<OwnerActivitySnapshot> = fetchOwnerActivityFiltered(
        ownerKey = ownerKey,
        query = query,
        status = "all",
        page = page,
        limit = limit
    )

    override suspend fun fetchOwnerActivityFiltered(
        ownerKey: String,
        query: String,
        status: String,
        page: Int,
        limit: Int
    ): Result<OwnerActivitySnapshot> = runCatching {
        val cleanStatus = when (status.trim().lowercase()) {
            "online", "suspended" -> status.trim().lowercase()
            else -> "all"
        }
        val resp = api.getOwnerActivity(
            ownerKey = ownerKey,
            query = query.trim().takeIf { it.isNotEmpty() },
            status = cleanStatus,
            page = page.coerceAtLeast(1),
            limit = limit.coerceIn(1, 50)
        )
        val summary = resp.summary
        val usersList = resp.users.orEmpty()
        OwnerActivitySnapshot(
            summary = OwnerActivitySummary(
                totalRegisteredUsers = summary?.totalRegisteredUsers ?: 0,
                currentlyOnlineUsers = summary?.currentlyOnlineUsers ?: 0,
                activeLast24hUsers = summary?.activeLast24hUsers ?: 0,
                activeSessionsCount = summary?.activeSessionsCount ?: 0,
                generatedAtMs = summary?.generatedAtMs ?: System.currentTimeMillis(),
                suspendedUsersCount = summary?.suspendedUsersCount ?: 0,
                openReportsCount = summary?.openReportsCount ?: 0
            ),
            users = usersList.map { u ->
                OwnerTrackedUser(
                    userId = u.userId,
                    displayName = u.displayName.orEmpty(),
                    countryIso2 = u.countryIso2.orEmpty(),
                    maskedPhone = u.maskedPhone.orEmpty(),
                    isOnline = u.isOnline ?: false,
                    lastSeenMs = u.lastSeenMs,
                    createdAtMs = u.createdAtMs ?: 0L,
                    latestDeviceName = u.latestDeviceName ?: "Android Device",
                    latestPlatform = u.latestPlatform ?: "android",
                    latestAppVersion = u.latestAppVersion ?: "1.0.0",
                    activeSessionCount = u.activeSessionCount ?: 0,
                    accountStatus = u.accountStatus ?: "active",
                    userRole = u.userRole ?: "user",
                    approxCity = u.approxCity,
                    approxCountry = u.approxCountry,
                    approxLocationUpdatedAtMs = u.approxLocationUpdatedAtMs,
                    openReportsCount = u.openReportsCount ?: 0,
                    banReason = u.banReason,
                    bannedAtMs = u.bannedAtMs,
                    isSelf = u.isSelf ?: false
                )
            },
            page = resp.pagination?.page ?: page,
            totalCount = resp.pagination?.totalCount ?: usersList.size,
            hasMore = resp.pagination?.hasMore ?: false
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun fetchOwnerReports(
        ownerKey: String,
        status: String,
        page: Int,
        limit: Int
    ): Result<OwnerReportsSnapshot> = runCatching {
        val resp = api.getOwnerReports(
            ownerKey = ownerKey,
            status = status,
            page = page.coerceAtLeast(1),
            limit = limit.coerceIn(1, 50)
        )
        val reportsList = resp.reports.orEmpty()
        OwnerReportsSnapshot(
            openCount = resp.openCount ?: 0,
            reports = reportsList.map { r ->
                OwnerReportItem(
                    reportId = r.reportId,
                    reporterUserId = r.reporterUserId.orEmpty(),
                    reporterName = r.reporterName.orEmpty(),
                    reporterMaskedPhone = r.reporterMaskedPhone.orEmpty(),
                    targetUserId = r.targetUserId,
                    targetName = r.targetName.orEmpty(),
                    targetMaskedPhone = r.targetMaskedPhone.orEmpty(),
                    targetAccountStatus = r.targetAccountStatus ?: "active",
                    targetCountryIso2 = r.targetCountryIso2,
                    targetApproxCity = r.targetApproxCity,
                    targetApproxCountry = r.targetApproxCountry,
                    messageId = r.messageId,
                    reason = r.reason ?: "other",
                    details = r.details,
                    status = r.status ?: "open",
                    createdAtMs = r.createdAtMs ?: 0L,
                    resolvedAtMs = r.resolvedAtMs,
                    resolutionNote = r.resolutionNote,
                    targetIsOwner = r.targetIsOwner ?: false,
                    targetIsSelf = r.targetIsSelf ?: false
                )
            },
            page = resp.pagination?.page ?: page,
            totalCount = resp.pagination?.totalCount ?: reportsList.size,
            hasMore = resp.pagination?.hasMore ?: false
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun updateOwnerReportStatus(
        ownerKey: String,
        reportId: String,
        status: String,
        note: String?
    ): Result<Unit> = runCatching {
        api.updateOwnerReportStatus(
            ownerKey = ownerKey,
            reportId = reportId,
            body = UpdateReportStatusRequestDto(status = status, note = note?.trim()?.takeIf { it.isNotEmpty() })
        )
        Unit
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun warnUser(
        ownerKey: String,
        targetUserId: String,
        message: String,
        reportId: String?
    ): Result<Unit> = runCatching {
        api.warnOwnerUser(
            ownerKey = ownerKey,
            userId = targetUserId,
            body = WarnUserRequestDto(
                message = message.trim().takeIf { it.isNotEmpty() },
                reportId = reportId?.trim()?.takeIf { it.isNotEmpty() }
            )
        )
        Unit
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun fetchOwnerWarnings(
        ownerKey: String
    ): Result<List<com.mychattingpro.core.network.OwnerWarningItemDto>> = runCatching {
        api.getOwnerWarnings(ownerKey).warnings
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun deleteOwnerWarning(
        ownerKey: String,
        warningId: String
    ): Result<Unit> = runCatching {
        api.deleteOwnerWarning(ownerKey, warningId)
        Unit
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun suspendUser(
        ownerKey: String,
        targetUserId: String,
        reason: String,
        reportId: String?
    ): Result<Unit> = runCatching {
        api.suspendOwnerUser(
            ownerKey = ownerKey,
            userId = targetUserId,
            body = SuspendUserRequestDto(
                reason = reason.trim().takeIf { it.isNotEmpty() },
                reportId = reportId?.trim()?.takeIf { it.isNotEmpty() }
            )
        )
        Unit
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun unsuspendUser(
        ownerKey: String,
        targetUserId: String
    ): Result<Unit> = runCatching {
        api.unsuspendOwnerUser(
            ownerKey = ownerKey,
            userId = targetUserId
        )
        Unit
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun fetchBannedPhones(
        ownerKey: String,
        query: String,
        page: Int,
        limit: Int
    ): Result<OwnerBannedPhonesSnapshot> = runCatching {
        val resp = api.getOwnerBannedPhones(
            ownerKey = ownerKey,
            query = query.trim().takeIf { it.isNotEmpty() },
            page = page.coerceAtLeast(1),
            limit = limit.coerceIn(1, 50)
        )
        val list = resp.bannedPhones.orEmpty()
        OwnerBannedPhonesSnapshot(
            bannedPhones = list.map { b ->
                OwnerBannedPhoneItem(
                    banId = b.banId,
                    userId = b.userId,
                    displayName = b.displayName?.takeIf { it.isNotBlank() } ?: "Blocked Number",
                    countryIso2 = b.countryIso2.orEmpty(),
                    maskedPhone = b.maskedPhone.orEmpty(),
                    accountStatus = b.accountStatus ?: "suspended",
                    reason = b.reason,
                    bannedAtMs = b.bannedAtMs ?: 0L
                )
            },
            page = resp.pagination?.page ?: page,
            totalCount = resp.pagination?.totalCount ?: list.size,
            hasMore = resp.pagination?.hasMore ?: false
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun unbanPhone(
        ownerKey: String,
        banId: String?,
        userId: String?
    ): Result<Unit> = runCatching {
        api.unbanOwnerPhone(
            ownerKey = ownerKey,
            body = UnbanPhoneRequestDto(
                banId = banId?.trim()?.takeIf { it.isNotEmpty() },
                userId = userId?.trim()?.takeIf { it.isNotEmpty() }
            )
        )
        Unit
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun fetchServerStatus(
        ownerKey: String
    ): Result<SystemServerStatus> = runCatching {
        val resp = api.getOwnerServerStatus(ownerKey = ownerKey)
        SystemServerStatus(
            isOnline = resp.isOnline,
            updatedAtMs = resp.updatedAtMs
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setServerStatus(
        ownerKey: String,
        isOnline: Boolean
    ): Result<SystemServerStatus> = runCatching {
        val resp = api.setOwnerServerStatus(
            ownerKey = ownerKey,
            body = SetServerStatusRequestDto(isOnline = isOnline)
        )
        SystemServerStatus(
            isOnline = resp.isOnline,
            updatedAtMs = resp.updatedAtMs
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PrivateChatRepositoryImpl(
    private val context: Context,
    private val api: CloudflareApiService,
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val tokenStore: EncryptedTokenStore,
    private val lockManager: PrivateChatLockManager,
    private val errorMapper: ErrorMapper
) : PrivateChatRepository {

    override val isUnlocked: StateFlow<Boolean> = lockManager.isUnlocked

    override fun lockPrivateChat() {
        lockManager.lock()
    }

    override fun touchActivity() {
        lockManager.touchActivity()
    }

    override suspend fun getPinStatus(): Result<PrivatePinStatus> = runCatching {
        val dto = api.getPrivatePinStatus()
        PrivatePinStatus(
            hasPrivatePin = dto.hasPrivatePin,
            lockedUntilMs = dto.lockedUntilMs,
            retryAfterSeconds = dto.retryAfterSeconds
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setupPrivatePin(pin: String, confirmPin: String): Result<Unit> = runCatching {
        if (pin.length != 5 || !pin.all { it.isDigit() }) {
            throw AppException(AppError.InvalidPin)
        }
        if (pin != confirmPin) {
            throw AppException(AppError.PinMismatch)
        }
        val resp = api.setupPrivatePin(PrivatePinSetupRequestDto(pin = pin, confirmPin = confirmPin))
        lockManager.unlock(resp.privateUnlockToken, resp.expiresInSeconds)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun unlockPrivateChat(pin: String): Result<Unit> = runCatching {
        if (pin.length != 5 || !pin.all { it.isDigit() }) {
            throw AppException(AppError.InvalidPin)
        }
        val resp = api.unlockPrivateChat(PrivatePinUnlockRequestDto(pin = pin))
        lockManager.unlock(resp.privateUnlockToken, resp.expiresInSeconds)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun changePrivatePin(
        oldPin: String,
        newPin: String,
        confirmNewPin: String
    ): Result<Unit> = runCatching {
        if (oldPin.length != 5 || !oldPin.all { it.isDigit() } || newPin.length != 5 || !newPin.all { it.isDigit() }) {
            throw AppException(AppError.InvalidPin)
        }
        if (newPin != confirmNewPin) {
            throw AppException(AppError.PinMismatch)
        }
        val resp = api.changePrivatePin(
            PrivatePinChangeRequestDto(
                oldPin = oldPin,
                newPin = newPin,
                confirmNewPin = confirmNewPin
            )
        )
        if (lockManager.currentTokenOrNull() != null) {
            lockManager.unlock(resp.privateUnlockToken, resp.expiresInSeconds)
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun resetPrivatePinWithAccountAuth(
        loginPin: String,
        newPrivatePin: String,
        confirmNewPrivatePin: String
    ): Result<Unit> = runCatching {
        if (loginPin.length != 5 || !loginPin.all { it.isDigit() } || newPrivatePin.length != 5 || !newPrivatePin.all { it.isDigit() }) {
            throw AppException(AppError.InvalidPin)
        }
        if (newPrivatePin != confirmNewPrivatePin) {
            throw AppException(AppError.PinMismatch)
        }
        val resp = api.resetPrivatePin(
            PrivatePinResetRequestDto(
                loginPin = loginPin,
                newPrivatePin = newPrivatePin,
                confirmNewPrivatePin = confirmNewPrivatePin
            )
        )
        lockManager.unlock(resp.privateUnlockToken, resp.expiresInSeconds)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override fun observePrivateConversations(): Flow<List<Conversation>> =
        lockManager.isUnlocked.flatMapLatest { unlocked ->
            if (!unlocked) flowOf(emptyList())
            else conversationDao.observePrivateConversations().map { list -> list.map { it.toDomain() } }
        }

    override fun observePrivateConversation(conversationId: String): Flow<Conversation?> =
        lockManager.isUnlocked.flatMapLatest { unlocked ->
            if (!unlocked) flowOf(null)
            else conversationDao.observeConversation(conversationId).map { entity ->
                entity?.takeIf { it.isPrivate }?.toDomain()
            }
        }

    override fun observePrivateLastMessageStatuses(): Flow<Map<String, MessageStatus>> =
        lockManager.isUnlocked.flatMapLatest { unlocked ->
            if (!unlocked) flowOf(emptyMap())
            else messageDao.observeConversationStatusHints(isPrivate = true).map { rows ->
                mapConversationStatusHints(rows, tokenStore.currentSessionOrNull()?.userId)
            }
        }

    override suspend fun refreshPrivateConversations(): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        val resp = api.listPrivateConversations()
        val entities = resp.conversations.map { it.toEntity(forcePrivate = true) }
        if (entities.isEmpty()) {
            conversationDao.deleteAllByPrivacy(isPrivate = true)
        } else {
            conversationDao.deleteMissingByPrivacy(isPrivate = true, activeIds = entities.map { it.id })
            conversationDao.upsertAll(entities)
            entities.forEach { conversationDao.deleteRegularCopiesForPeer(it.peerUserId) }
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun searchUserForPrivateChat(phoneE164: String, nameFilter: String?): Result<PublicUser?> =
        runCatching {
            requireUnlocked()
            lockManager.touchActivity()
            val resp = api.searchUsersForPrivateChat(phoneE164, nameFilter?.takeIf { it.isNotBlank() })
            val u = resp.user
            if (!resp.found || u == null) {
                null
            } else {
                PublicUser(
                    id = u.id,
                    displayName = u.displayName,
                    about = u.about,
                    avatarMediaId = u.avatarMediaId,
                    isOnline = u.isOnline,
                    lastSeenMs = u.lastSeenMs
                )
            }
        }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun startPrivateDirectChat(targetUserId: String): Result<Conversation> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        val resp = api.createOrGetPrivateDirectConversation(DirectConversationRequestDto(targetUserId))
        val entity = resp.conversation.toEntity(forcePrivate = true)
        conversationDao.deleteRegularCopiesForPeer(entity.peerUserId)
        conversationDao.upsert(entity)
        messageDao.updateConversationMessagesPrivateState(entity.id, true)
        entity.toDomain()
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setPrivatePinned(conversationId: String, pinned: Boolean): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        api.updatePrivateConversationPreferences(conversationId, mapOf("isPinned" to pinned))
        conversationDao.updatePinned(conversationId, pinned, if (pinned) System.currentTimeMillis() else null)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setPrivateArchived(conversationId: String, archived: Boolean): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        api.updatePrivateConversationPreferences(conversationId, mapOf("isArchived" to archived))
        conversationDao.updateArchived(conversationId, archived, if (archived) System.currentTimeMillis() else null)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setPrivateMutedUntil(conversationId: String, mutedUntilMs: Long?): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        api.updatePrivateConversationPreferences(conversationId, mapOf("mutedUntilMs" to (mutedUntilMs ?: 0L)))
        conversationDao.updateMutedUntil(conversationId, mutedUntilMs?.takeIf { it > 0L })
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setPrivateCustomSound(
        conversationId: String,
        soundUri: String?,
        soundLabel: String?
    ): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        api.updatePrivateConversationPreferences(
            conversationId,
            mapOf("customSoundUri" to (soundUri ?: ""), "customSoundLabel" to (soundLabel ?: ""))
        )
        conversationDao.updateCustomSound(
            conversationId,
            soundUri?.takeIf { it.isNotBlank() },
            soundLabel?.takeIf { it.isNotBlank() }
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun setPrivateMarkedUnread(conversationId: String, unread: Boolean): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        api.updatePrivateConversationPreferences(conversationId, mapOf("markedUnread" to unread))
        if (unread) {
            conversationDao.updateMarkedUnread(conversationId, true)
        } else {
            conversationDao.clearUnreadCount(conversationId)
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun clearPrivateConversation(conversationId: String): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        val res = api.clearPrivateConversation(conversationId)
        messageDao.clearConversationMessages(conversationId, isPrivate = true)
        conversationDao.clearLastMessageSummary(conversationId, res.clearedAtMs)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun deletePrivateConversation(conversationId: String): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        api.deletePrivateConversation(conversationId)
        messageDao.clearConversationMessages(conversationId, isPrivate = true)
        conversationDao.deleteById(conversationId)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun moveToRegularChat(conversationId: String): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        api.movePrivateConversationToRegular(conversationId)
        conversationDao.updatePrivateState(conversationId, false)
        conversationDao.updatePinned(conversationId, false, null)
        conversationDao.updateArchived(conversationId, false, null)
        messageDao.updateConversationMessagesPrivateState(conversationId, false)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun getPrivatePeerProfile(conversationId: String): Result<ConversationPeerProfile> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        val res = api.getPrivateConversationPeerProfile(conversationId)
        ConversationPeerProfile(
            user = PublicUser(
                id = res.user.id,
                displayName = res.user.displayName,
                about = res.user.about,
                avatarMediaId = res.user.avatarMediaId,
                isOnline = res.user.isOnline,
                lastSeenMs = res.user.lastSeenMs
            ),
            isBlockedByMe = res.isBlockedByMe,
            hasBlockedMe = res.hasBlockedMe
        )
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override fun observePrivateMessages(conversationId: String): Flow<List<Message>> =
        lockManager.isUnlocked.flatMapLatest { unlocked ->
            if (!unlocked) flowOf(emptyList())
            else messageDao.observePrivateMessages(conversationId).map { list -> list.map { it.toDomain() } }
        }

    override suspend fun loadLatestPrivateMessages(conversationId: String): Result<Boolean> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        val page = api.listPrivateMessages(conversationId, limit = 40)
        val myId = tokenStore.getSession()?.userId
        if (page.messages.isNotEmpty()) {
            messageDao.upsertAll(page.messages.map { preserveLocalUri(messageDao, it.toEntity(myId, forcePrivate = true)) })
        }
        page.hasMore
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun loadOlderPrivateMessages(
        conversationId: String,
        beforeTs: Long,
        beforeId: String
    ): Result<Boolean> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        val page = api.listPrivateMessages(conversationId, beforeTs = beforeTs, beforeId = beforeId, limit = 40)
        val myId = tokenStore.getSession()?.userId
        if (page.messages.isNotEmpty()) {
            messageDao.upsertAll(page.messages.map { preserveLocalUri(messageDao, it.toEntity(myId, forcePrivate = true)) })
        }
        page.hasMore
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun sendPrivateTextMessage(
        conversationId: String,
        text: String,
        clientMessageId: String?,
        replyToMessageId: String?
    ): Result<Message> {
        if (lockManager.currentTokenOrNull() == null) {
            return Result.failure(AppException(AppError.PrivateChatLocked))
        }
        lockManager.touchActivity()
        val myId = tokenStore.getSession()?.userId ?: return Result.failure(AppException(AppError.SessionRevoked))
        val cid = clientMessageId ?: UUID.randomUUID().toString()
        val existing = messageDao.getByClientId(cid)
        val tempId = existing?.id ?: "pending_$cid"
        val pendingTs = existing?.createdAtMs ?: System.currentTimeMillis()
        val resolvedReplyId = replyToMessageId ?: existing?.replyToMessageId

        val pendingEntity = MessageEntity(
            id = tempId,
            conversationId = conversationId,
            senderId = myId,
            clientMessageId = cid,
            messageType = "text",
            bodyText = text,
            mediaId = null,
            mediaCategory = null,
            mediaFilename = null,
            mediaMimeType = null,
            mediaSizeBytes = null,
            mediaDurationMs = null,
            localStatus = "SENDING",
            localUri = null,
            uploadProgress = null,
            deletedForAllAtMs = null,
            createdAtMs = pendingTs,
            deliveredAtMs = null,
            readAtMs = null,
            isPrivate = true,
            replyToMessageId = resolvedReplyId
        )
        messageDao.upsert(pendingEntity)

        return runCatching {
            val resp = api.sendPrivateMessage(
                SendMessageRequestDto(
                    conversationId = conversationId,
                    clientMessageId = cid,
                    messageType = "text",
                    bodyText = text,
                    replyToMessageId = resolvedReplyId
                )
            )
            if (tempId != resp.message.id) {
                messageDao.deleteById(tempId)
            }
            val canonical = resp.message.toEntity(myId, forcePrivate = true)
            messageDao.upsert(canonical)
            canonical.toDomain()
        }.recoverCatching { err ->
            val mapped = errorMapper.map(err)
            val nextStatus = if (mapped is AppError.NetworkUnavailable) "SENDING" else "FAILED"
            messageDao.upsert(pendingEntity.copy(localStatus = nextStatus))
            throw AppException(mapped)
        }
    }

    override suspend fun sendPrivateMediaMessage(
        conversationId: String,
        uri: Uri,
        messageType: MessageType,
        category: String,
        caption: String?,
        durationMs: Long?,
        existingClientMessageId: String?,
        replyToMessageId: String?,
        onProgress: (Float) -> Unit
    ): Result<Message> {
        if (lockManager.currentTokenOrNull() == null) {
            return Result.failure(AppException(AppError.PrivateChatLocked))
        }
        lockManager.touchActivity()
        val myId = tokenStore.getSession()?.userId ?: return Result.failure(AppException(AppError.SessionRevoked))
        val cid = existingClientMessageId ?: UUID.randomUUID().toString()
        val existing = messageDao.getByClientId(cid)
        val tempId = existing?.id ?: "pending_$cid"
        val pendingTs = existing?.createdAtMs ?: System.currentTimeMillis()
        val resolvedReplyId = replyToMessageId ?: existing?.replyToMessageId

        val pendingEntity = MessageEntity(
            id = tempId,
            conversationId = conversationId,
            senderId = myId,
            clientMessageId = cid,
            messageType = messageType.name.lowercase(),
            bodyText = caption,
            mediaId = null,
            mediaCategory = category,
            mediaFilename = uri.lastPathSegment ?: "media",
            mediaMimeType = null,
            mediaSizeBytes = null,
            mediaDurationMs = durationMs,
            localStatus = "SENDING",
            localUri = uri.toString(),
            uploadProgress = 0.05f,
            deletedForAllAtMs = null,
            createdAtMs = pendingTs,
            deliveredAtMs = null,
            readAtMs = null,
            isPrivate = true,
            replyToMessageId = resolvedReplyId
        )
        messageDao.upsert(pendingEntity)

        var tempFileToDelete: File? = null
        var succeeded = false
        return runCatching {
            val prepared = if (messageType == MessageType.IMAGE) {
                MediaUploadHelper.prepareImageForUpload(context, uri)
            } else {
                MediaUploadHelper.copyUriToTempFile(context, uri)
            }
            tempFileToDelete = prepared.file

            val maxAllowedBytes = when (category) {
                "image", "profile" -> 10L * 1024L * 1024L
                "audio" -> 15L * 1024L * 1024L
                "file" -> MediaUploadHelper.MAX_DIRECT_UPLOAD_BYTES
                else -> MediaUploadHelper.MAX_UPLOAD_BYTES
            }
            if (prepared.sizeBytes <= 0L) {
                throw AppException(AppError.EmptyMediaFile)
            }
            if (prepared.sizeBytes > maxAllowedBytes) {
                throw AppException(AppError.MediaTooLarge((maxAllowedBytes / (1024L * 1024L)).toInt()))
            }

            messageDao.upsert(
                pendingEntity.copy(
                    mediaFilename = prepared.filename,
                    mediaMimeType = prepared.mimeType,
                    mediaSizeBytes = prepared.sizeBytes,
                    mediaWidth = prepared.width,
                    mediaHeight = prepared.height
                )
            )

            val uploadResp = uploadPreparedMedia(
                api = api,
                prepared = prepared,
                category = category,
                conversationId = conversationId,
                durationMs = durationMs,
                onProgress = onProgress
            )
            val msgResp = api.sendPrivateMessage(
                SendMessageRequestDto(
                    conversationId = conversationId,
                    clientMessageId = cid,
                    messageType = messageType.name.lowercase(),
                    bodyText = caption,
                    mediaId = uploadResp.media.id,
                    replyToMessageId = resolvedReplyId
                )
            )
            if (tempId != msgResp.message.id) {
                messageDao.deleteById(tempId)
            }
            val offlineSavedFile = persistUploadedMediaLocally(
                context = context,
                mediaId = uploadResp.media.id,
                messageType = messageType,
                sourceFile = prepared.file,
                filename = prepared.filename
            )
            val canonical = msgResp.message.toEntity(myId, forcePrivate = true).copy(
                localUri = offlineSavedFile?.let { Uri.fromFile(it).toString() }
            )
            messageDao.upsert(canonical)
            succeeded = true
            canonical.toDomain()
        }.recoverCatching { err ->
            val mapped = errorMapper.map(err)
            val nextStatus = if (mapped is AppError.NetworkUnavailable) "SENDING" else "FAILED"
            messageDao.upsert(pendingEntity.copy(localStatus = nextStatus, uploadProgress = null))
            throw AppException(mapped)
        }.also {
            if (tempFileToDelete?.parentFile?.name == "temp_media") {
                tempFileToDelete.delete()
            }
            if (succeeded && uri.scheme == "file") {
                val orig = uri.path?.let { File(it) }
                if (orig != null && orig.parentFile?.name == "voice" && orig.exists()) {
                    orig.delete()
                }
            }
        }
    }

    override suspend fun retryFailedPrivateMessage(
        message: Message,
        onProgress: (Float) -> Unit
    ): Result<Message> {
        return if (message.type == MessageType.TEXT) {
            sendPrivateTextMessage(
                conversationId = message.conversationId,
                text = message.bodyText.orEmpty(),
                clientMessageId = message.clientMessageId,
                replyToMessageId = message.replyToMessageId
            )
        } else {
            val uriStr = message.localUri ?: return Result.failure(AppException(AppError.StorageFailure))
            val cat = when (message.type) {
                MessageType.IMAGE -> "image"
                MessageType.VIDEO -> "video"
                MessageType.VOICE, MessageType.AUDIO -> "audio"
                else -> "file"
            }
            sendPrivateMediaMessage(
                conversationId = message.conversationId,
                uri = Uri.parse(uriStr),
                messageType = message.type,
                category = cat,
                caption = message.bodyText,
                durationMs = message.media?.durationMs,
                existingClientMessageId = message.clientMessageId,
                replyToMessageId = message.replyToMessageId,
                onProgress = onProgress
            )
        }
    }

    override suspend fun markPrivateReceipts(
        conversationId: String,
        messageIds: List<String>,
        read: Boolean
    ): Result<Unit> = runCatching {
        if (messageIds.isEmpty()) return@runCatching
        requireUnlocked()
        lockManager.touchActivity()
        api.markPrivateReceipts(
            ReceiptsRequestDto(
                conversationId = conversationId,
                messageIds = messageIds,
                type = if (read) "read" else "delivered"
            )
        )
        if (read) {
            conversationDao.clearUnreadCount(conversationId)
        }
    }

    override suspend fun deleteOwnPrivateMessage(messageId: String): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        val existing = messageDao.getById(messageId)
        val now = System.currentTimeMillis()
        if (messageId.startsWith("pending_")) {
            messageDao.deleteById(messageId)
            syncConversationPreviewAfterLocalDelete(conversationDao, messageDao, existing?.conversationId, isPrivate = true)
            return@runCatching
        }
        api.deletePrivateMessage(messageId)
        messageDao.markDeletedForAll(messageId, now)
        cleanupCachedMediaFiles(context, existing?.mediaId)
        if (existing != null) {
            val conv = conversationDao.getById(existing.conversationId)
            if (conv?.lastMessageId == messageId) {
                conversationDao.updateLastMessageSummary(
                    conversationId = existing.conversationId,
                    lastMessageId = messageId,
                    lastMessagePreview = "Message deleted",
                    lastMessageType = existing.messageType,
                    lastMessageSenderId = existing.senderId,
                    lastMessageAtMs = existing.createdAtMs
                )
            }
        }
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    override suspend fun deletePrivateMessageForMe(messageId: String): Result<Unit> = runCatching {
        requireUnlocked()
        lockManager.touchActivity()
        val existing = messageDao.getById(messageId)
        val now = System.currentTimeMillis()
        if (!messageId.startsWith("pending_")) {
            api.deletePrivateMessageForMe(messageId)
            messageDao.hideMessage(HiddenMessageEntity(messageId = messageId, hiddenAtMs = now))
        }
        messageDao.deleteById(messageId)
        syncConversationPreviewAfterLocalDelete(conversationDao, messageDao, existing?.conversationId, isPrivate = true)
    }.recoverCatching { throw AppException(errorMapper.map(it)) }

    private fun requireUnlocked() {
        if (lockManager.currentTokenOrNull() == null) {
            throw AppException(AppError.PrivateChatLocked)
        }
    }
}

private suspend fun preserveLocalUri(messageDao: MessageDao, incoming: MessageEntity): MessageEntity {
    if (!incoming.localUri.isNullOrBlank()) return incoming
    val existing = messageDao.getById(incoming.id) ?: messageDao.getByClientId(incoming.clientMessageId)
    val preserved = existing?.localUri?.takeIf { it.isNotBlank() }
    return if (preserved != null) incoming.copy(localUri = preserved) else incoming
}

private fun persistUploadedMediaLocally(
    context: Context,
    mediaId: String,
    messageType: MessageType,
    sourceFile: File,
    filename: String
): File? {
    if (mediaId.isBlank() || !sourceFile.exists() || sourceFile.length() <= 0L) return null
    val target = when (messageType) {
        MessageType.IMAGE -> {
            val ext = filename.substringAfterLast('.', "jpg").lowercase()
            com.mychattingpro.core.common.OfflineMediaCache.sentImageFile(context, mediaId, ext)
        }
        MessageType.VIDEO -> com.mychattingpro.core.common.OfflineMediaCache.videoFile(context, mediaId)
        MessageType.VOICE, MessageType.AUDIO -> com.mychattingpro.core.common.OfflineMediaCache.voiceFile(context, mediaId)
        else -> return null
    }
    return com.mychattingpro.core.common.OfflineMediaCache.saveCopyAtomically(sourceFile, target)
}

private fun cleanupCachedMediaFiles(context: Context, mediaId: String?) {
    if (mediaId.isNullOrBlank()) return
    com.mychattingpro.core.common.OfflineMediaCache.deleteForMediaId(context, mediaId)
    runCatching { File(context.cacheDir, "video_cache/$mediaId.mp4").delete() }
    runCatching { File(context.cacheDir, "voice_cache/$mediaId.audio").delete() }
}

private suspend fun syncConversationPreviewAfterLocalDelete(
    conversationDao: ConversationDao,
    messageDao: MessageDao,
    conversationId: String?,
    isPrivate: Boolean
) {
    if (conversationId.isNullOrBlank()) return
    val latest = messageDao.getLatestVisibleMessage(conversationId, isPrivate = isPrivate)
    if (latest == null) {
        conversationDao.updateLastMessageSummary(
            conversationId = conversationId,
            lastMessageId = null,
            lastMessagePreview = null,
            lastMessageType = null,
            lastMessageSenderId = null,
            lastMessageAtMs = null
        )
    } else {
        val preview = if (latest.deletedForAllAtMs != null) {
            "Message deleted"
        } else {
            when (latest.messageType) {
                "image" -> "Photo"
                "video" -> "Video"
                "voice" -> "Voice message"
                "audio" -> "Audio file"
                "file" -> "Document / File"
                else -> (latest.bodyText ?: "").take(80)
            }
        }
        conversationDao.updateLastMessageSummary(
            conversationId = conversationId,
            lastMessageId = latest.id,
            lastMessagePreview = preview,
            lastMessageType = latest.messageType,
            lastMessageSenderId = latest.senderId,
            lastMessageAtMs = latest.createdAtMs
        )
    }
}

private fun ConversationDto.toEntity(forcePrivate: Boolean = isPrivate): ConversationEntity {
    return ConversationEntity(
        id = id,
        type = type,
        peerUserId = peerUserId,
        peerDisplayName = peerDisplayName,
        peerAvatarMediaId = peerAvatarMediaId,
        peerAbout = peerAbout,
        peerIsOnline = peerIsOnline,
        peerLastSeenMs = peerLastSeenMs,
        isBlockedByMe = isBlockedByMe,
        hasBlockedMe = hasBlockedMe,
        lastMessageId = lastMessageId,
        lastMessagePreview = lastMessagePreview,
        lastMessageType = lastMessageType,
        lastMessageSenderId = lastMessageSenderId,
        lastMessageAtMs = lastMessageAtMs,
        unreadCount = unreadCount,
        updatedAtMs = updatedAtMs,
        isPrivate = forcePrivate || isPrivate,
        isPinned = isPinned,
        pinnedAtMs = pinnedAtMs,
        isArchived = isArchived,
        archivedAtMs = archivedAtMs,
        mutedUntilMs = mutedUntilMs?.takeIf { it > 0L },
        customSoundUri = customSoundUri?.takeIf { it.isNotBlank() },
        customSoundLabel = customSoundLabel?.takeIf { it.isNotBlank() },
        markedUnread = markedUnread
    )
}

private fun ConversationEntity.toDomain() = Conversation(
    id = id,
    type = type,
    peerUserId = peerUserId,
    peerDisplayName = peerDisplayName,
    peerAvatarMediaId = peerAvatarMediaId,
    peerAbout = peerAbout,
    peerIsOnline = peerIsOnline,
    peerLastSeenMs = peerLastSeenMs,
    isBlockedByMe = isBlockedByMe,
    hasBlockedMe = hasBlockedMe,
    lastMessageId = lastMessageId,
    lastMessagePreview = lastMessagePreview,
    lastMessageType = lastMessageType?.let { MessageType.fromApi(it) },
    lastMessageSenderId = lastMessageSenderId,
    lastMessageAtMs = lastMessageAtMs,
    unreadCount = unreadCount,
    updatedAtMs = updatedAtMs,
    isPrivate = isPrivate,
    isPinned = isPinned,
    pinnedAtMs = pinnedAtMs,
    isArchived = isArchived,
    archivedAtMs = archivedAtMs,
    mutedUntilMs = mutedUntilMs?.takeIf { it > 0L },
    customSoundUri = customSoundUri?.takeIf { it.isNotBlank() },
    customSoundLabel = customSoundLabel?.takeIf { it.isNotBlank() },
    markedUnread = markedUnread,
    clearedAtMs = clearedAtMs
)

private fun mapConversationStatusHints(
    rows: List<ConversationLastMessageStatus>,
    myUserId: String?
): Map<String, MessageStatus> {
    if (rows.isEmpty()) return emptyMap()
    val result = LinkedHashMap<String, MessageStatus>(rows.size)
    for (row in rows) {
        if (myUserId != null && row.senderId != myUserId) continue
        if (!result.containsKey(row.conversationId)) {
            result[row.conversationId] = MessageStatus.fromApi(row.localStatus)
        }
    }
    return result
}

private fun MessageDto.toEntity(myUserId: String?, forcePrivate: Boolean = isPrivate): MessageEntity {
    val status = when {
        readAtMs != null -> "READ"
        deliveredAtMs != null -> "DELIVERED"
        else -> "SENT"
    }
    return MessageEntity(
        id = id,
        conversationId = conversationId,
        senderId = senderId,
        clientMessageId = clientMessageId,
        messageType = messageType,
        bodyText = bodyText,
        mediaId = media?.id,
        mediaCategory = media?.category,
        mediaFilename = media?.originalFilename,
        mediaMimeType = media?.mimeType,
        mediaSizeBytes = media?.sizeBytes,
        mediaDurationMs = media?.durationMs,
        mediaWidth = media?.width,
        mediaHeight = media?.height,
        localStatus = if (senderId == myUserId) status else "DELIVERED",
        localUri = null,
        uploadProgress = null,
        deletedForAllAtMs = deletedForAllAtMs,
        createdAtMs = createdAtMs,
        deliveredAtMs = deliveredAtMs,
        readAtMs = readAtMs,
        isPrivate = forcePrivate || isPrivate,
        replyToMessageId = replyToMessageId
    )
}

private fun MessageEntity.toDomain() = Message(
    id = id,
    conversationId = conversationId,
    senderId = senderId,
    clientMessageId = clientMessageId,
    type = MessageType.fromApi(messageType),
    bodyText = bodyText,
    media = if (mediaId != null && mediaFilename != null && mediaMimeType != null) {
        MediaAttachment(
            id = mediaId,
            category = mediaCategory ?: "file",
            originalFilename = mediaFilename,
            mimeType = mediaMimeType,
            sizeBytes = mediaSizeBytes ?: 0L,
            durationMs = mediaDurationMs,
            width = mediaWidth,
            height = mediaHeight
        )
    } else {
        null
    },
    status = MessageStatus.fromApi(localStatus),
    localUri = localUri,
    uploadProgress = uploadProgress,
    deletedForAllAtMs = deletedForAllAtMs,
    createdAtMs = createdAtMs,
    deliveredAtMs = deliveredAtMs,
    readAtMs = readAtMs,
    isPrivate = isPrivate,
    replyToMessageId = replyToMessageId
)

private fun CallHistoryItemDto.toEntity() = CallHistoryEntity(
    callId = callId,
    conversationId = conversationId,
    callerId = callerId,
    peerUserId = peerUserId,
    peerDisplayName = peerDisplayName,
    peerAvatarMediaId = peerAvatarMediaId,
    callType = callType,
    status = status,
    direction = direction,
    startedAtMs = startedAtMs,
    answeredAtMs = answeredAtMs,
    endedAtMs = endedAtMs,
    durationSeconds = durationSeconds
)

private fun CallHistoryEntity.toDomain() = CallHistoryItem(
    callId = callId,
    conversationId = conversationId,
    callerId = callerId,
    peerUserId = peerUserId,
    peerDisplayName = peerDisplayName,
    peerAvatarMediaId = peerAvatarMediaId,
    isVideo = callType == "video",
    status = status,
    direction = direction,
    startedAtMs = startedAtMs,
    answeredAtMs = answeredAtMs,
    endedAtMs = endedAtMs,
    durationSeconds = durationSeconds
)

private fun SecurityAlertEntity.toDomain() = SecurityAlertItem(
    id = id,
    alertType = alertType,
    deviceName = deviceName,
    sessionId = sessionId,
    createdAtMs = createdAtMs,
    isSessionActive = isSessionActive,
    isRead = isRead
)

private val directB2OkHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.MINUTES)
        .retryOnConnectionFailure(true)
        .build()
}

/**
 * Streams large files/APKs straight to Backblaze B2 when configured on the server
 * (up to 500 MB, zero Worker RAM pressure), falling back cleanly to multipart `/v1/media/upload`
 * (50 MB) if B2 direct upload is unavailable or the Worker has not been redeployed yet.
 */
private suspend fun uploadPreparedMedia(
    api: CloudflareApiService,
    prepared: com.mychattingpro.features.media.PreparedMediaFile,
    category: String,
    conversationId: String,
    durationMs: Long?,
    onProgress: (Float) -> Unit
): com.mychattingpro.core.network.MediaUploadResponseDto {
    if (category == "file") {
        val initResp = try {
            api.initDirectMediaUpload(
                DirectUploadInitRequestDto(
                    category = category,
                    conversationId = conversationId,
                    filename = prepared.filename,
                    mimeType = prepared.mimeType,
                    sizeBytes = prepared.sizeBytes,
                    durationMs = durationMs,
                    width = prepared.width,
                    height = prepared.height
                )
            )
        } catch (err: HttpException) {
            if (err.code() == 404 || err.code() == 405 || err.code() == 501) null else throw err
        }

        if (initResp != null &&
            initResp.supported &&
            !initResp.mediaId.isNullOrBlank() &&
            !initResp.uploadUrl.isNullOrBlank() &&
            !initResp.authorizationToken.isNullOrBlank() &&
            !initResp.encodedFileName.isNullOrBlank()
        ) {
            val sha1Hex = MediaUploadHelper.computeSha1Hex(prepared.file)
            val contentType = initResp.mimeType?.takeIf { it.isNotBlank() } ?: prepared.mimeType
            val requestBody = ProgressRequestBody(prepared.file, contentType.toMediaTypeOrNull()) { p ->
                onProgress(p)
            }
            val request = Request.Builder()
                .url(initResp.uploadUrl)
                .header("Authorization", initResp.authorizationToken)
                .header("X-Bz-File-Name", initResp.encodedFileName)
                .header("Content-Type", contentType)
                .header("Content-Length", prepared.sizeBytes.toString())
                .header("X-Bz-Content-Sha1", sha1Hex)
                .post(requestBody)
                .build()

            withContext(Dispatchers.IO) {
                directB2OkHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw AppException(AppError.StorageFailure)
                    }
                }
            }
            return api.completeDirectMediaUpload(DirectUploadCompleteRequestDto(mediaId = initResp.mediaId))
        }
    }

    val multipartLimit = when (category) {
        "image", "profile" -> 10L * 1024L * 1024L
        "audio" -> 15L * 1024L * 1024L
        else -> MediaUploadHelper.MAX_UPLOAD_BYTES
    }
    if (prepared.sizeBytes > multipartLimit) {
        throw AppException(AppError.MediaTooLarge((multipartLimit / (1024L * 1024L)).toInt()))
    }

    val part = MultipartBody.Part.createFormData(
        "file",
        prepared.filename,
        ProgressRequestBody(prepared.file, prepared.mimeType.toMediaTypeOrNull()) { p ->
            onProgress(p)
        }
    )
    val catBody = category.toRequestBody("text/plain".toMediaTypeOrNull())
    val convBody = conversationId.toRequestBody("text/plain".toMediaTypeOrNull())
    val durBody = durationMs?.toString()?.toRequestBody("text/plain".toMediaTypeOrNull())
    val widthBody = prepared.width?.toString()?.toRequestBody("text/plain".toMediaTypeOrNull())
    val heightBody = prepared.height?.toString()?.toRequestBody("text/plain".toMediaTypeOrNull())
    return api.uploadMedia(part, catBody, convBody, durBody, widthBody, heightBody)
}

