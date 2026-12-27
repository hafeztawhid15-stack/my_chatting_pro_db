package com.mychattingpro.features.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.mychattingpro.MyChattingProApp
import com.mychattingpro.core.security.SafeLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives high-priority data-only Firebase Cloud Messaging (FCM) pushes
 * even when the app is completely closed or the device is in Doze mode.
 *
 * Delegates directly to [MyChattingProApp.handleIncomingPushData] so all
 * existing lockscreen privacy rules, Private Chat redaction, per-chat mute,
 * custom ringtones, incoming call ringing, security alerts, and localization
 * stay 100% consistent without duplicating logic.
 */
class AppFcmService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val appCtx = applicationContext
        FcmPushHelper.cacheToken(appCtx, token)
        SafeLogger.d("AppFcmService", "FCM token refreshed")

        val app = application as? MyChattingProApp ?: return
        serviceScope.launch {
            runCatching {
                app.container.authRepository.syncNotificationEndpoint()
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        if (data.isEmpty()) return

        val app = application as? MyChattingProApp ?: return
        runCatching {
            app.container.handleIncomingPushData(data)
        }.onFailure { err ->
            SafeLogger.w("AppFcmService", "Failed to handle push: ${err.javaClass.simpleName}")
        }
    }
}
