package com.mychattingpro

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.PowerManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.example.R
import com.mychattingpro.core.database.MyChattingProDatabase
import com.mychattingpro.core.database.SecurityAlertEntity
import com.mychattingpro.core.datastore.AppPreferencesDataStore
import com.mychattingpro.core.localization.LocaleManager
import com.mychattingpro.core.network.NetworkModule
import com.mychattingpro.core.network.RealtimeEvent
import com.mychattingpro.core.security.AndroidSimVerificationProvider
import com.mychattingpro.core.security.EncryptedTokenStore
import com.mychattingpro.core.security.PrivateChatLockManager
import com.mychattingpro.core.security.SimVerificationProvider
import com.mychattingpro.core.common.AppError
import com.mychattingpro.data.repository.AppException
import com.mychattingpro.data.repository.AuthRepositoryImpl
import com.mychattingpro.data.repository.CallRepositoryImpl
import com.mychattingpro.data.repository.ChatRepositoryImpl
import com.mychattingpro.data.repository.ErrorMapper
import com.mychattingpro.data.repository.MessageRepositoryImpl
import com.mychattingpro.data.repository.OwnerRepositoryImpl
import com.mychattingpro.data.repository.PrivateChatRepositoryImpl
import com.mychattingpro.data.repository.ProfileRepositoryImpl
import com.mychattingpro.data.repository.SafetyRepositoryImpl
import com.mychattingpro.domain.repository.AuthRepository
import com.mychattingpro.domain.repository.CallRepository
import com.mychattingpro.domain.repository.ChatRepository
import com.mychattingpro.domain.repository.MessageRepository
import com.mychattingpro.domain.repository.OwnerRepository
import com.mychattingpro.domain.repository.PrivateChatRepository
import com.mychattingpro.domain.repository.ProfileRepository
import com.mychattingpro.domain.repository.SafetyRepository
import com.mychattingpro.features.calls.IncomingCallRingtoneController
import com.mychattingpro.features.notifications.AppNotificationManager
import com.mychattingpro.features.notifications.BackgroundSyncJobService
import com.mychattingpro.features.notifications.ParsedPushEvent
import com.mychattingpro.features.notifications.PushNotificationPayloadParser
import com.mychattingpro.features.notifications.SecurityAlertFormatter
import com.mychattingpro.features.settings.AppUpdateChecker
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

data class IncomingCallPrompt(
    val callId: String,
    val conversationId: String,
    val callerId: String,
    val callerName: String,
    val callerAvatarMediaId: String?,
    val isVideo: Boolean
)

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val tokenStore = EncryptedTokenStore(appContext)
    val prefsStore = AppPreferencesDataStore(appContext)
    val privateChatLockManager = PrivateChatLockManager()
    val database = MyChattingProDatabase.getInstance(appContext)
    private val _isMaintenanceMode = MutableStateFlow(false)
    val isMaintenanceMode: StateFlow<Boolean> = _isMaintenanceMode.asStateFlow()
    private val _isOwnerSession = MutableStateFlow(false)
    val isOwnerSession: StateFlow<Boolean> = _isOwnerSession.asStateFlow()
    private val _serverStatusUpdatedAtMs = MutableStateFlow(0L)
    val serverStatusUpdatedAtMs: StateFlow<Long> = _serverStatusUpdatedAtMs.asStateFlow()
    val networkModule = NetworkModule(
        context = appContext,
        tokenStore = tokenStore,
        prefsStore = prefsStore,
        privateChatLockManager = privateChatLockManager,
        onMaintenanceMode = { setMaintenanceMode(isOffline = true) }
    )
    val notificationManager = AppNotificationManager(appContext)
    val simVerificationProvider: SimVerificationProvider = AndroidSimVerificationProvider(appContext)
    val ringtoneController = IncomingCallRingtoneController(appContext)
    val errorMapper = ErrorMapper(networkModule.moshi, networkModule.networkMonitor)
    val appUpdateChecker = AppUpdateChecker(networkModule.okHttpClient)

    val authRepository: AuthRepository = AuthRepositoryImpl(
        context = appContext,
        api = networkModule.apiService,
        tokenStore = tokenStore,
        prefsStore = prefsStore,
        conversationDao = database.conversationDao(),
        messageDao = database.messageDao(),
        callHistoryDao = database.callHistoryDao(),
        socketManager = networkModule.realtimeSocketManager,
        errorMapper = errorMapper,
        privateChatLockManager = privateChatLockManager,
        securityAlertDao = database.securityAlertDao()
    )

    val profileRepository: ProfileRepository = ProfileRepositoryImpl(
        context = appContext,
        api = networkModule.apiService,
        tokenStore = tokenStore,
        errorMapper = errorMapper
    )

    val chatRepository: ChatRepository = ChatRepositoryImpl(
        api = networkModule.apiService,
        conversationDao = database.conversationDao(),
        messageDao = database.messageDao(),
        socketManager = networkModule.realtimeSocketManager,
        tokenStore = tokenStore,
        errorMapper = errorMapper,
        privateChatLockManager = privateChatLockManager
    )

    val privateChatRepository: PrivateChatRepository = PrivateChatRepositoryImpl(
        context = appContext,
        api = networkModule.apiService,
        conversationDao = database.conversationDao(),
        messageDao = database.messageDao(),
        tokenStore = tokenStore,
        lockManager = privateChatLockManager,
        errorMapper = errorMapper
    )

    val messageRepository: MessageRepository = MessageRepositoryImpl(
        context = appContext,
        api = networkModule.apiService,
        messageDao = database.messageDao(),
        conversationDao = database.conversationDao(),
        tokenStore = tokenStore,
        errorMapper = errorMapper,
        privateChatLockManager = privateChatLockManager
    )

    val safetyRepository: SafetyRepository = SafetyRepositoryImpl(
        api = networkModule.apiService,
        conversationDao = database.conversationDao(),
        errorMapper = errorMapper
    )

    val callRepository: CallRepository = CallRepositoryImpl(
        api = networkModule.apiService,
        callHistoryDao = database.callHistoryDao(),
        errorMapper = errorMapper
    )

    val ownerRepository: OwnerRepository = OwnerRepositoryImpl(
        api = networkModule.apiService,
        errorMapper = errorMapper
    )

    internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _incomingCall = MutableStateFlow<IncomingCallPrompt?>(null)
    val incomingCall: StateFlow<IncomingCallPrompt?> = _incomingCall.asStateFlow()

    private val _securityAlerts = MutableSharedFlow<RealtimeEvent.SecurityAlert>(extraBufferCapacity = 16)
    val securityAlerts: SharedFlow<RealtimeEvent.SecurityAlert> = _securityAlerts.asSharedFlow()

    private val _externalCallAccept = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val externalCallAccept: SharedFlow<String> = _externalCallAccept.asSharedFlow()

    private val _officialWarningUnreadCount = MutableStateFlow(0)
    val officialWarningUnreadCount: StateFlow<Int> = _officialWarningUnreadCount.asStateFlow()

    private val _officialWarningLatestPreview = MutableStateFlow<String?>(null)
    val officialWarningLatestPreview: StateFlow<String?> = _officialWarningLatestPreview.asStateFlow()

    private val _officialWarningLatestAtMs = MutableStateFlow(0L)
    val officialWarningLatestAtMs: StateFlow<Long> = _officialWarningLatestAtMs.asStateFlow()

    private val _officialWarningEvents = MutableSharedFlow<RealtimeEvent.OfficialWarningReceived>(extraBufferCapacity = 16)
    val officialWarningEvents: SharedFlow<RealtimeEvent.OfficialWarningReceived> = _officialWarningEvents.asSharedFlow()

    fun refreshOfficialWarningsSummary() {
        appScope.launch {
            if (tokenStore.getSession() == null) {
                _officialWarningUnreadCount.value = 0
                _officialWarningLatestPreview.value = null
                _officialWarningLatestAtMs.value = 0L
                return@launch
            }
            runCatching {
                val resp = networkModule.apiService.getOfficialWarnings()
                val cutoffMs = System.currentTimeMillis() - OFFICIAL_WARNING_RETENTION_MS
                val activeWarnings = resp.warnings.filter { warning ->
                    val effectiveTimestampMs = warning.repliedAtMs ?: warning.createdAtMs
                    effectiveTimestampMs > cutoffMs
                }
                _officialWarningUnreadCount.value = activeWarnings.count { it.readAtMs == null }
                val latest = activeWarnings.maxByOrNull { it.repliedAtMs ?: it.createdAtMs }
                _officialWarningLatestPreview.value = latest?.message
                _officialWarningLatestAtMs.value = latest?.createdAtMs ?: 0L
            }
        }
    }

    fun clearOfficialWarningsUnreadLocal() {
        _officialWarningUnreadCount.value = 0
    }

    @Volatile
    var activeConversationId: String? = null

    @Volatile
    var isAppInForeground: Boolean = false

    @Volatile
    var isCallActive: Boolean = false

    @Volatile
    private var lastLocalRetentionPurgeMs: Long = 0L

    private val seenPushEventIds: MutableSet<String> = Collections.synchronizedSet(
        Collections.newSetFromMap(
            object : LinkedHashMap<String, Boolean>(256, 0.75f, false) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
                    size > 200
            }
        )
    )

    private val terminatedCallIds: MutableSet<String> = Collections.synchronizedSet(
        Collections.newSetFromMap(
            object : LinkedHashMap<String, Boolean>(128, 0.75f, false) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
                    size > 100
            }
        )
    )

    private fun markPushEventSeen(eventId: String): Boolean {
        if (eventId.isBlank()) return true
        synchronized(seenPushEventIds) {
            return seenPushEventIds.add(eventId)
        }
    }

    private fun markCallTerminated(callId: String) {
        if (callId.isBlank()) return
        synchronized(terminatedCallIds) {
            terminatedCallIds.add(callId)
        }
    }

    private fun isCallTerminated(callId: String): Boolean {
        if (callId.isBlank()) return false
        synchronized(terminatedCallIds) {
            return callId in terminatedCallIds
        }
    }

    fun acquireCallWakeLock(durationMs: Long = 15_000L) {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        runCatching {
            val partialLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "MyChattingPro::IncomingCallCpu"
            )
            partialLock.setReferenceCounted(false)
            partialLock.acquire(durationMs.coerceIn(3_000L, 25_000L))
        }
        if (!isAppInForeground) {
            runCatching {
                @Suppress("DEPRECATION")
                val screenLock = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                        PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        PowerManager.ON_AFTER_RELEASE,
                    "MyChattingPro::IncomingCallScreen"
                )
                screenLock.setReferenceCounted(false)
                screenLock.acquire(7_000L)
            }
        }
    }

    fun scheduleLocalRetentionPurge(force: Boolean = false) {
        // 20-day automatic deletion has been removed; chats & media persist until deleted by user.
    }

    init {
        appScope.launch {
            checkSystemStatus()
            if (tokenStore.getSession() != null) {
                runCatching { authRepository.syncNotificationEndpoint() }
                refreshSecurityAlertsAndNotify()
            }
            var wasOnline = networkModule.networkMonitor.isOnline.value
            networkModule.networkMonitor.isOnline.collect { online ->
                if (online && !wasOnline) {
                    checkSystemStatus()
                    if (tokenStore.getSession() != null) {
                        runCatching { messageRepository.retryAllPendingMessages() }
                        runCatching { chatRepository.refreshConversations() }
                        runCatching { authRepository.syncNotificationEndpoint() }
                        refreshSecurityAlertsAndNotify()
                    }
                }
                wasOnline = online
            }
        }

        appScope.launch {
            networkModule.realtimeSocketManager.events.collect { event ->
                val prefs = prefsStore.current()
                when (event) {
                    is RealtimeEvent.CallInvite -> {
                        if (isCallTerminated(event.callId)) {
                            return@collect
                        }
                        val conv = database.conversationDao().getById(event.conversationId)
                        if (conv?.isBlockedByMe == true || conv?.hasBlockedMe == true) {
                            return@collect
                        }
                        networkModule.realtimeSocketManager.setCallUrgent(true)
                        acquireCallWakeLock()
                        val prompt = IncomingCallPrompt(
                            callId = event.callId,
                            conversationId = event.conversationId,
                            callerId = event.callerId,
                            callerName = event.callerName,
                            callerAvatarMediaId = event.callerAvatarMediaId,
                            isVideo = event.isVideo
                        )
                        if (prefs.notificationsEnabled && prefs.callNotificationsEnabled) {
                            ringtoneController.startRinging(
                                callId = event.callId,
                                allowVibration = prefs.callVibrationEnabled
                            )
                        }
                        _incomingCall.value = prompt
                        notificationManager.showIncomingCallNotification(
                            callId = event.callId,
                            callerName = event.callerName,
                            isVideo = event.isVideo,
                            prefs = prefs,
                            conversationId = event.conversationId,
                            callerId = event.callerId,
                            callerAvatarMediaId = event.callerAvatarMediaId
                        )
                    }
                    is RealtimeEvent.CallMissed -> {
                        markCallTerminated(event.callId)
                        networkModule.realtimeSocketManager.setCallUrgent(false)
                        stopIncomingCallAlert(event.callId)
                        if (_incomingCall.value?.callId == event.callId) {
                            _incomingCall.value = null
                        }
                        notificationManager.showMissedCallNotification(event.callId, event.peerName, prefs)
                    }
                    is RealtimeEvent.CallSignal -> {
                        if (event.type == "call.end" || event.type == "call.reject" || event.type == "call.accept") {
                            markCallTerminated(event.callId)
                            if (event.type == "call.end" || event.type == "call.reject") {
                                networkModule.realtimeSocketManager.setCallUrgent(false)
                            }
                            stopIncomingCallAlert(event.callId)
                            if (_incomingCall.value?.callId == event.callId) {
                                _incomingCall.value = null
                            }
                        }
                    }
                    is RealtimeEvent.MessageNew -> {
                        val myId = tokenStore.currentSessionOrNull()?.userId ?: tokenStore.getSession()?.userId
                        if (myId != null &&
                            event.message.senderId != myId &&
                            event.message.conversationId != activeConversationId
                        ) {
                            val conv = database.conversationDao().getById(event.message.conversationId)
                            if (conv?.isBlockedByMe == true || conv?.hasBlockedMe == true) {
                                return@collect
                            }
                            val mutedUntil = conv?.mutedUntilMs
                            if (mutedUntil != null && mutedUntil > System.currentTimeMillis()) {
                                return@collect
                            }
                            val effectivePrivate = event.message.isPrivate || (conv?.isPrivate == true)
                            if (effectivePrivate) {
                                notificationManager.showNewPrivateMessageNotification(
                                    prefs = prefs,
                                    mutedUntilMs = conv?.mutedUntilMs,
                                    customSoundUri = conv?.customSoundUri,
                                    eventId = event.message.id,
                                    isAppForeground = isAppInForeground
                                )
                            } else {
                                val lCtx = LocaleManager.localizedContext(appContext, prefs.language)
                                val senderTitle = conv?.peerDisplayName?.ifBlank { lCtx.getString(R.string.app_name) }
                                    ?: lCtx.getString(R.string.app_name)
                                val previewBody = event.message.bodyText?.takeIf { it.isNotBlank() }
                                    ?: when (event.message.messageType.lowercase()) {
                                        "image" -> lCtx.getString(R.string.reply_quoted_photo)
                                        "video" -> lCtx.getString(R.string.reply_quoted_video)
                                        "voice" -> lCtx.getString(R.string.reply_quoted_voice)
                                        "audio" -> lCtx.getString(R.string.reply_quoted_audio)
                                        "file" -> event.message.media?.originalFilename
                                            ?.takeIf { it.isNotBlank() }
                                            ?: lCtx.getString(R.string.reply_quoted_file)
                                        else -> lCtx.getString(R.string.notif_new_message_body)
                                    }
                                notificationManager.showNewMessageNotification(
                                    senderName = senderTitle,
                                    conversationId = event.message.conversationId,
                                    previewText = previewBody,
                                    prefs = prefs,
                                    mutedUntilMs = conv?.mutedUntilMs,
                                    customSoundUri = conv?.customSoundUri,
                                    eventId = event.message.id,
                                    isAppForeground = isAppInForeground
                                )
                            }
                        }
                    }
                    is RealtimeEvent.BlockStatusChanged -> {
                        val currentCall = _incomingCall.value
                        if (currentCall != null &&
                            event.blockedBetween &&
                            (currentCall.callerId == event.actorUserId || currentCall.callerId == event.targetUserId)
                        ) {
                            stopIncomingCallAlert(currentCall.callId)
                            _incomingCall.value = null
                        }
                    }
                    is RealtimeEvent.SecurityAlert -> {
                        val mySessionId = tokenStore.currentSessionIdOrNull() ?: tokenStore.getSessionId()
                        if (event.alertType == "new_login" &&
                            !event.sessionId.isNullOrBlank() &&
                            event.sessionId == mySessionId
                        ) {
                            return@collect
                        }

                        if (event.alertType == "session_revoked" &&
                            !event.revokedSessionId.isNullOrBlank() &&
                            event.revokedSessionId != mySessionId
                        ) {
                            runCatching {
                                database.securityAlertDao().getBySessionId(event.revokedSessionId).forEach {
                                    notificationManager.cancelSecurityAlertNotification(it.id)
                                }
                                database.securityAlertDao().deleteBySessionId(event.revokedSessionId)
                            }
                            return@collect
                        }

                        if (event.alertType == "logout_all_devices" &&
                            event.keepCurrent &&
                            event.keepSessionId == mySessionId
                        ) {
                            runCatching { database.securityAlertDao().clearAll() }
                            notificationManager.cancelAllSecurityNotifications()
                            return@collect
                        }

                        val formatted = SecurityAlertFormatter.formatRaw(
                            context = appContext,
                            alertType = event.alertType,
                            deviceName = event.deviceName,
                            atMs = event.atMs,
                            language = prefs.language
                        )

                        val shouldForceLogout = when (event.alertType) {
                            "account_deleted", "account_suspended" -> true
                            "session_revoked" -> event.revokedSessionId == null ||
                                (mySessionId != null && event.revokedSessionId == mySessionId)
                            "logout_all_devices" -> !event.keepCurrent ||
                                (mySessionId != null && !event.keepSessionId.isNullOrBlank() && event.keepSessionId != mySessionId)
                            else -> false
                        }

                        if (!shouldForceLogout) {
                            runCatching {
                                database.securityAlertDao().upsert(
                                    SecurityAlertEntity(
                                        id = event.eventId,
                                        alertType = event.alertType,
                                        deviceName = event.deviceName,
                                        sessionId = event.sessionId,
                                        createdAtMs = event.atMs,
                                        isSessionActive = event.alertType == "new_login",
                                        isRead = false
                                    )
                                )
                            }

                            // Warnings go strictly to the official "Tawhid Sheikh" chat, never system notifications
                            if (event.alertType == "account_warning") {
                                refreshOfficialWarningsSummary()
                                return@collect
                            }

                            notificationManager.showSecurityAlertNotification(
                                title = formatted.title,
                                body = formatted.body,
                                alertType = event.alertType,
                                prefs = prefs,
                                eventId = event.eventId,
                                isAppForeground = isAppInForeground
                            )
                        } else {
                            _securityAlerts.tryEmit(
                                event.copy(title = formatted.title, body = formatted.body)
                            )
                            runCatching { authRepository.logout() }
                            // Show suspension warning AFTER logout() so cancelAllSecurityNotifications() never wipes it
                            if (event.alertType == "account_suspended") {
                                notificationManager.showSecurityAlertNotification(
                                    title = formatted.title,
                                    body = formatted.body,
                                    alertType = event.alertType,
                                    prefs = prefs,
                                    eventId = event.eventId,
                                    isAppForeground = isAppInForeground
                                )
                            }
                        }
                    }
                    is RealtimeEvent.OwnerReportReceived -> {
                        notificationManager.showOwnerNewReportNotification(
                            reason = event.reason,
                            prefs = prefs,
                            eventId = event.eventId
                        )
                    }
                    is RealtimeEvent.SystemMaintenance -> {
                        setMaintenanceMode(isOffline = !event.isOnline, updatedAtMs = event.updatedAtMs)
                    }
                    is RealtimeEvent.OfficialWarningReceived -> {
                        _officialWarningLatestPreview.value = event.message
                        _officialWarningLatestAtMs.value = event.createdAtMs
                        _officialWarningUnreadCount.value = _officialWarningUnreadCount.value + 1
                        _officialWarningEvents.tryEmit(event)
                        refreshOfficialWarningsSummary()
                    }
                    else -> Unit
                }
            }
        }
    }

    suspend fun refreshSecurityAlertsAndNotify() {
        val prefs = prefsStore.current()
        val result = authRepository.refreshSecurityAlerts()
        val failureError = (result.exceptionOrNull() as? AppException)?.appError
        if (failureError is AppError.AccountSuspended) {
            val nowMs = System.currentTimeMillis()
            val formatted = SecurityAlertFormatter.formatRaw(
                context = appContext,
                alertType = "account_suspended",
                deviceName = null,
                atMs = nowMs,
                language = prefs.language
            )
            _securityAlerts.tryEmit(
                RealtimeEvent.SecurityAlert(
                    alertType = "account_suspended",
                    title = formatted.title,
                    body = formatted.body,
                    eventId = "suspended_$nowMs",
                    deviceName = null,
                    atMs = nowMs
                )
            )
            runCatching { authRepository.logout() }
            notificationManager.showSecurityAlertNotification(
                title = formatted.title,
                body = formatted.body,
                alertType = "account_suspended",
                prefs = prefs,
                eventId = "suspended_$nowMs",
                isAppForeground = isAppInForeground
            )
            return
        }

        val newlyInserted = result.getOrNull().orEmpty()
        val otherUrgentAlerts = newlyInserted.filter {
            it.alertType == "new_login" ||
                it.alertType == "suspicious_login_attempt" ||
                it.alertType == "login_pin_reset"
        }.take(2)

        otherUrgentAlerts.forEach { alert ->
            val formatted = SecurityAlertFormatter.format(appContext, alert, prefs.language)
            notificationManager.showSecurityAlertNotification(
                title = formatted.title,
                body = formatted.body,
                alertType = alert.alertType,
                prefs = prefs,
                eventId = alert.id,
                isAppForeground = isAppInForeground
            )
        }
    }

    fun handleIncomingPushData(data: Map<String, String>) {
        val parsed = PushNotificationPayloadParser.parse(data) ?: return
        if (!markPushEventSeen(parsed.eventId)) return

        appScope.launch {
            val session = tokenStore.currentSessionOrNull() ?: tokenStore.getSession() ?: return@launch
            val prefs = prefsStore.current()

            when (parsed) {
                is ParsedPushEvent.CallInvite -> {
                    val now = System.currentTimeMillis()
                    if (PushNotificationPayloadParser.isStaleCallInvite(parsed.timestampMs, now)) {
                        return@launch
                    }
                    if (isCallTerminated(parsed.callId)) {
                        return@launch
                    }
                    val conv = if (parsed.conversationId.isNotBlank()) {
                        database.conversationDao().getById(parsed.conversationId)
                    } else {
                        null
                    }
                    if (conv?.isBlockedByMe == true || conv?.hasBlockedMe == true) {
                        return@launch
                    }
                    if (!prefs.notificationsEnabled || !prefs.callNotificationsEnabled) {
                        return@launch
                    }
                    acquireCallWakeLock()
                    val prompt = IncomingCallPrompt(
                        callId = parsed.callId,
                        conversationId = parsed.conversationId,
                        callerId = parsed.callerId,
                        callerName = parsed.callerName,
                        callerAvatarMediaId = parsed.callerAvatarMediaId,
                        isVideo = parsed.isVideo
                    )
                    ringtoneController.startRinging(
                        callId = parsed.callId,
                        allowVibration = prefs.callVibrationEnabled
                    )
                    _incomingCall.value = prompt
                    notificationManager.showIncomingCallNotification(
                        callId = parsed.callId,
                        callerName = parsed.callerName,
                        isVideo = parsed.isVideo,
                        prefs = prefs,
                        conversationId = parsed.conversationId,
                        callerId = parsed.callerId,
                        callerAvatarMediaId = parsed.callerAvatarMediaId
                    )
                    networkModule.realtimeSocketManager.setCallUrgent(true)
                    networkModule.realtimeSocketManager.start()
                    BackgroundSyncJobService.scheduleImmediateCheck(appContext)
                }

                is ParsedPushEvent.CallState -> {
                    if (parsed.status == "accepted" || parsed.status == "rejected" || parsed.status == "ended" || parsed.status == "missed") {
                        markCallTerminated(parsed.callId)
                        stopIncomingCallAlert(parsed.callId)
                        if (_incomingCall.value?.callId == parsed.callId) {
                            _incomingCall.value = null
                        }
                    }
                }

                is ParsedPushEvent.CallMissed -> {
                    markCallTerminated(parsed.callId)
                    stopIncomingCallAlert(parsed.callId)
                    if (_incomingCall.value?.callId == parsed.callId) {
                        _incomingCall.value = null
                    }
                    notificationManager.showMissedCallNotification(
                        callId = parsed.callId,
                        callerName = parsed.callerName,
                        prefs = prefs
                    )
                    BackgroundSyncJobService.scheduleImmediateCheck(appContext)
                }

                is ParsedPushEvent.MessageNew -> {
                    if (!prefs.notificationsEnabled) return@launch
                    val convId = parsed.conversationId
                    if (convId != null && convId == activeConversationId && isAppInForeground) {
                        return@launch
                    }
                    val conv = if (convId != null) {
                        database.conversationDao().getById(convId)
                    } else {
                        null
                    }
                    if (conv?.isBlockedByMe == true || conv?.hasBlockedMe == true) {
                        return@launch
                    }
                    val mutedUntil = conv?.mutedUntilMs
                    if (mutedUntil != null && mutedUntil > System.currentTimeMillis()) {
                        return@launch
                    }
                    val effectivePrivate = parsed.isPrivate || (conv?.isPrivate == true)
                    if (effectivePrivate) {
                        notificationManager.showNewPrivateMessageNotification(
                            prefs = prefs,
                            mutedUntilMs = conv?.mutedUntilMs,
                            customSoundUri = conv?.customSoundUri,
                            eventId = parsed.eventId,
                            isAppForeground = isAppInForeground
                        )
                    } else if (convId != null) {
                        val lCtx = LocaleManager.localizedContext(appContext, prefs.language)
                        val senderTitle = parsed.senderName.ifBlank {
                            conv?.peerDisplayName?.ifBlank { lCtx.getString(R.string.app_name) }
                                ?: lCtx.getString(R.string.app_name)
                        }
                        val previewBody = parsed.body.takeIf { it.isNotBlank() }
                            ?: lCtx.getString(R.string.notif_new_message_body)
                        notificationManager.showNewMessageNotification(
                            senderName = senderTitle,
                            conversationId = convId,
                            previewText = previewBody,
                            prefs = prefs,
                            mutedUntilMs = conv?.mutedUntilMs,
                            customSoundUri = conv?.customSoundUri,
                            eventId = parsed.eventId,
                            isAppForeground = isAppInForeground
                        )
                    }
                    if (session.userId.isNotBlank() && !isAppInForeground) {
                        BackgroundSyncJobService.scheduleImmediateCheck(appContext)
                    }
                }

                is ParsedPushEvent.SecurityAlert -> {
                    val atMs = parsed.timestampMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                    if (parsed.alertType == "account_suspended") {
                        val formatted = SecurityAlertFormatter.formatRaw(
                            context = appContext,
                            alertType = parsed.alertType,
                            deviceName = parsed.deviceName,
                            atMs = atMs,
                            language = prefs.language
                        )
                        _securityAlerts.tryEmit(
                            RealtimeEvent.SecurityAlert(
                                alertType = parsed.alertType,
                                title = formatted.title,
                                body = formatted.body,
                                eventId = parsed.eventId,
                                deviceName = parsed.deviceName,
                                atMs = atMs
                            )
                        )
                        runCatching { authRepository.logout() }
                        notificationManager.showSecurityAlertNotification(
                            title = formatted.title,
                            body = formatted.body,
                            alertType = parsed.alertType,
                            prefs = prefs,
                            eventId = parsed.eventId,
                            isAppForeground = isAppInForeground
                        )
                    } else if (parsed.alertType == "account_warning") {
                        // Warnings now belong inside the official "Tawhid Sheikh" chat, not system notifications
                        refreshOfficialWarningsSummary()
                    } else {
                        runCatching { refreshSecurityAlertsAndNotify() }
                    }
                }

                is ParsedPushEvent.OwnerNewReport -> {
                    notificationManager.showOwnerNewReportNotification(
                        reason = parsed.reason,
                        prefs = prefs,
                        eventId = parsed.eventId
                    )
                }
            }
        }
    }

    fun requestExternalCallAccept(callId: String) {
        if (callId.isNotBlank()) {
            _externalCallAccept.tryEmit(callId)
        }
    }

    fun consumeIncomingCallPrompt() {
        _incomingCall.value = null
    }

    fun stopIncomingCallAlert(callId: String? = null) {
        ringtoneController.stopRinging(callId = callId, force = callId.isNullOrBlank())
        if (!callId.isNullOrBlank()) {
            notificationManager.cancelCallNotification(callId)
        }
    }

    fun rejectIncomingCallFromAlert(
        callId: String,
        conversationId: String,
        callerId: String
    ) {
        markCallTerminated(callId)
        stopIncomingCallAlert(callId)
        if (_incomingCall.value?.callId == callId) {
            _incomingCall.value = null
        }
        appScope.launch {
            runCatching { callRepository.updateCallState(callId, "reject") }
            runCatching {
                networkModule.realtimeSocketManager.sendSignaling(
                    "call.reject",
                    JSONObject().apply {
                        put("callId", callId)
                        put("conversationId", conversationId)
                        put("targetUserId", callerId)
                    }
                )
            }
        }
    }

    fun setMaintenanceMode(isOffline: Boolean, updatedAtMs: Long = 0L) {
        _isMaintenanceMode.value = isOffline
        if (updatedAtMs > 0L) {
            _serverStatusUpdatedAtMs.value = updatedAtMs
        }
        if (isOffline) {
            val activeCallId = _incomingCall.value?.callId
            if (!activeCallId.isNullOrBlank()) {
                stopIncomingCallAlert(activeCallId)
                _incomingCall.value = null
            }
        }
    }

    suspend fun checkSystemStatus(): Boolean {
        return runCatching {
            val status = networkModule.apiService.getSystemStatus()
            _isOwnerSession.value = status.isOwner
            setMaintenanceMode(isOffline = !status.isOnline, updatedAtMs = status.updatedAtMs)
            status.isOnline
        }.getOrDefault(!_isMaintenanceMode.value)
    }

    fun clearOwnerSession() {
        _isOwnerSession.value = false
    }

    fun clearIncomingCall() {
        val currentId = _incomingCall.value?.callId
        stopIncomingCallAlert(currentId)
        _incomingCall.value = null
    }
}

class MyChattingProApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun newImageLoader(): ImageLoader = container.networkModule.imageLoader

    private var startedActivityCount = 0

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivityCount++
                val inFg = startedActivityCount > 0
                container.isAppInForeground = inFg
                container.networkModule.realtimeSocketManager.setAppInForeground(inFg)
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
                val inFg = startedActivityCount > 0
                container.isAppInForeground = inFg
                container.networkModule.realtimeSocketManager.setAppInForeground(inFg)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        BackgroundSyncJobService.schedule(this)
        container.appScope.launch {
            val lang = runCatching { container.prefsStore.current().language }.getOrNull() ?: return@launch
            LocaleManager.applyLanguageConfiguration(this@MyChattingProApp, lang)
            container.notificationManager.createChannels(lang)
        }
    }
}

internal const val OFFICIAL_WARNING_RETENTION_MS: Long = 3L * 24L * 60L * 60L * 1000L

